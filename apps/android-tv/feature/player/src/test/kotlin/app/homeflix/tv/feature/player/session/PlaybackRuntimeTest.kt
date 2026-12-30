package app.homeflix.tv.feature.player.session

import androidx.media3.common.text.Cue
import app.homeflix.tv.feature.player.controls.PlaybackStatus
import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackRuntimeTest {
    @Test
    fun `should report quality without changing playback state`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val before = fixture.runtime.snapshot.value

            val callbacks = fixture.bindings.single().callbacks
            callbacks.onPlaybackQuality("droppedFrames=2 audioUnderruns=0")
            runCurrent()

            val event =
                fixture.telemetryEvents.single { it["event"]?.jsonPrimitive?.content == "playback_quality_sample" }
            assertEquals("droppedFrames=2 audioUnderruns=0", event["reasoning"]?.jsonPrimitive?.content)
            assertEquals("native-abc", event["pipelineId"]?.jsonPrimitive?.content)
            assertEquals(before.positionSeconds.toString(), event["videoCurrentTime"]?.jsonPrimitive?.content)
            assertEquals(before, fixture.runtime.snapshot.value)
        }

    @Test
    fun `should retain pause action while buffering`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.beginBuffering()
            runCurrent()

            assertTrue(fixture.runtime.snapshot.value.playWhenReady)
            assertFalse(fixture.runtime.snapshot.value.status == PlaybackStatus.PAUSED)
            assertFalse(fixture.telemetryEvents.any { it["event"]?.jsonPrimitive?.content == "playback_paused" })
        }

    @Test
    fun `should retain user pause when buffering finishes`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val callbacks = fixture.beginBuffering()

            callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = false)
            callbacks.onPlaybackStateChange(PlaybackEngineState.READY, playWhenReady = false)
            callbacks.onReady(100.0)
            runCurrent()

            assertFalse(fixture.runtime.snapshot.value.playWhenReady)
            assertEquals(PlaybackStatus.PAUSED, fixture.runtime.snapshot.value.status)
            assertEquals(1, fixture.telemetryEvents.count { it["event"]?.jsonPrimitive?.content == "playback_paused" })
        }

    @Test
    fun `should load negotiated source and expose track catalog`() =
        runTest {
            val fixture = RuntimeFixture(this)

            fixture.runtime.start()

            val snapshot = fixture.runtime.snapshot.value
            assertEquals(PlaybackStatus.LOADING, snapshot.status)
            assertEquals(
                listOf("English · 5.1", "Norwegian · Stereo"),
                snapshot.tracks.audioTracks.map(PlaybackTrack::label),
            )
            assertEquals(1, snapshot.tracks.selectedAudioTrack?.streamIndex)
            assertEquals(
                "player",
                snapshot.pipeline.stages
                    .single()
                    .id,
            )
            assertEquals(1, fixture.bindings.size)
            assertEquals(12.0, fixture.bindings.single().loadedStartSeconds)
            runCurrent()
            val events =
                fixture.telemetryEvents.map { event ->
                    event.getValue("event").jsonPrimitive.content
                }
            val parityEvents = listOf("sources_loaded", "source_selected", "tracks_resolved", "source_accepted")
            assertTrue(events.containsAll(parityEvents))
        }

    @Test
    fun `should start playback once and report start`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()

            binding.callbacks.onPlayingChange(true)
            binding.callbacks.onPlayingChange(true)
            runCurrent()

            val snapshot = fixture.runtime.snapshot.value
            assertEquals(PlaybackStatus.PLAYING, snapshot.status)
            assertFalse(snapshot.pipeline.visible)
            assertEquals(listOf("start"), fixture.sessionGateway.calls.map(String::toString))
        }

    @Test
    fun `should expose subtitle cues and report the first active cue`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val cues = listOf(Cue.Builder().setText("First line").build())

            fixture.bindings
                .single()
                .callbacks
                .onSubtitleCues(cues)
            fixture.bindings
                .single()
                .callbacks
                .onSubtitleCues(cues)
            runCurrent()

            assertSame(cues, fixture.runtime.snapshot.value.subtitleCues)
            val events =
                fixture.telemetryEvents.filter { event ->
                    event["event"]?.jsonPrimitive?.content == "subtitle_cues_observed"
                }
            assertEquals(1, events.size)
            assertEquals(
                1,
                events
                    .single()
                    .getValue("subtitleCueCount")
                    .jsonPrimitive
                    .int,
            )
        }

    @Test
    fun `should report failed pipeline node with reason and source position`() =
        runTest {
            val fixture =
                RuntimeFixture(
                    scope = this,
                    negotiationEvents =
                        listOf(
                            PipelineEvent.ResolutionStarted,
                            PipelineEvent.StageProgress(
                                stageId = "audio",
                                label = "Checking audio",
                                order = 20,
                                status = StageStatus.FAILED,
                                sourceAttempt = 3,
                                sourceCount = 38,
                                reason = "DetectionIncomplete",
                            ),
                            PipelineEvent.ReleaseCompleted,
                        ),
                )

            fixture.runtime.start()
            runCurrent()

            val failure =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "source_failed"
                }
            assertEquals("audio", failure.getValue("stage").jsonPrimitive.content)
            assertEquals("Source 3: DetectionIncomplete", failure.getValue("reason").jsonPrimitive.content)
            assertEquals("DetectionIncomplete", failure.getValue("failureReason").jsonPrimitive.content)
            assertEquals(38, failure.getValue("sourceCount").jsonPrimitive.int)
        }

    @Test
    fun `should report pause time in seconds`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlayingChange(true)
            binding.callbacks.onTimeUpdate(
                positionSeconds = 25.0,
                durationSeconds = 100.0,
                bufferedSeconds = 30.0,
                playbackAdvanced = true,
            )
            binding.callbacks.onPlaybackStateChange(PlaybackEngineState.READY, playWhenReady = false)
            binding.callbacks.onPlayingChange(false)
            runCurrent()

            val pause =
                fixture.telemetryEvents.single {
                    it["event"]?.jsonPrimitive?.content == "playback_paused"
                }
            val positionSeconds =
                pause
                    .getValue("videoCurrentTime")
                    .jsonPrimitive.content
                    .toDouble()
            assertEquals(25.0, positionSeconds)
        }

    @Test
    fun `should report buffering duration`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val callbacks = fixture.bindings.single().callbacks
            fixture.nowMs = 1_000
            callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
            fixture.nowMs = 6_000
            callbacks.onPlaybackStateChange(PlaybackEngineState.READY, playWhenReady = true)
            runCurrent()

            val started =
                fixture.telemetryEvents.single {
                    it["event"]?.jsonPrimitive?.content == "buffering_started"
                }
            val recovered =
                fixture.telemetryEvents.single {
                    it["event"]?.jsonPrimitive?.content == "buffering_recovered"
                }
            val positionSeconds =
                started
                    .getValue("videoCurrentTime")
                    .jsonPrimitive.content
                    .toDouble()
            val bufferingDurationMs = recovered.getValue("bufferingDurationMs").jsonPrimitive.int
            assertEquals(12.0, positionSeconds)
            assertEquals(5_000, bufferingDurationMs)
        }

    @Test
    fun `should sample memory once per bounded interval`() =
        runTest {
            val fixture =
                RuntimeFixture(
                    scope = this,
                    memoryUsage = {
                        PlaybackMemoryUsage(
                            heapUsedBytes = 90,
                            heapMaxBytes = 192,
                            nativeHeapAllocatedBytes = 20,
                            totalPssKb = 140,
                        )
                    },
                )
            fixture.runtime.start()

            advanceTimeBy(10_000)
            runCurrent()

            val snapshots =
                fixture.telemetryEvents.filter {
                    it["event"]?.jsonPrimitive?.content == "memory_snapshot"
                }
            assertEquals(1, snapshots.size)
            val heapUsedBytes =
                snapshots
                    .single()
                    .getValue("heapUsedBytes")
                    .jsonPrimitive.int
            assertEquals(90, heapUsedBytes)
            fixture.runtime.stop()
        }
}
