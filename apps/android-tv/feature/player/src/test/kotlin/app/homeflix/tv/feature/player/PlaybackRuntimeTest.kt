package app.homeflix.tv.feature.player

import androidx.media3.common.text.Cue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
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
            fixture.runtime.start()
            val callbacks = fixture.bindings.single().callbacks
            callbacks.onPlaybackStateChange(PlaybackEngineState.READY, playWhenReady = true)
            callbacks.onPlayingChange(true)

            callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
            callbacks.onPlayingChange(false)
            runCurrent()

            assertTrue(fixture.runtime.snapshot.value.playWhenReady)
            assertFalse(fixture.runtime.snapshot.value.status == PlaybackStatus.PAUSED)
            assertFalse(fixture.telemetryEvents.any { it["event"]?.jsonPrimitive?.content == "playback_paused" })
        }

    @Test
    fun `should retain user pause when buffering finishes`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val callbacks = fixture.bindings.single().callbacks
            callbacks.onPlaybackStateChange(PlaybackEngineState.READY, playWhenReady = true)
            callbacks.onPlayingChange(true)
            callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
            callbacks.onPlayingChange(false)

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
    fun `should emit source parity events after negotiation`() =
        runTest {
            val fixture = RuntimeFixture(this)

            fixture.runtime.start()
            runCurrent()

            val events =
                fixture.telemetryEvents.map { event ->
                    event.getValue("event").jsonPrimitive.content
                }
            val parityEvents = listOf("sources_loaded", "source_selected", "tracks_resolved", "source_accepted")
            assertTrue(events.containsAll(parityEvents))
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

    @Test
    fun `should recover on player error excluding failed source`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()

            fixture.bindings
                .single()
                .callbacks
                .onError(
                    PlayerErrorDetails(
                        reason = "ERROR_CODE_DECODING_FAILED",
                        telemetry =
                            mapOf(
                                "errorType" to "MediaCodecVideoDecoderException",
                                "errorCode" to 4_003,
                                "errorName" to "ERROR_CODE_DECODING_FAILED",
                                "errorMessage" to
                                    "renderer=MediaCodecVideoRenderer; decoder=c2.android.hevc.decoder; " +
                                    "diagnostic=android.media.MediaCodec.error_neg_2147483648",
                            ),
                    ),
                )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(setOf("source-1"), fixture.negotiations[1].excludedSourceIds)
            assertTrue(fixture.bindings.first().disposed)
            assertEquals(2, fixture.bindings.size)
            assertEquals(2, fixture.runtime.snapshot.value.pipeline.attempt)
            val failureEvent =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "player_failed"
                }
            assertEquals("MediaCodecVideoDecoderException", failureEvent.getValue("errorType").jsonPrimitive.content)
            assertEquals(4_003, failureEvent.getValue("errorCode").jsonPrimitive.int)
            assertEquals("ERROR_CODE_DECODING_FAILED", failureEvent.getValue("errorName").jsonPrimitive.content)
            assertTrue(
                failureEvent
                    .getValue("errorMessage")
                    .jsonPrimitive.content
                    .contains("c2.android.hevc.decoder"),
            )
            assertEquals(0, failureEvent.getValue("elapsedMs").jsonPrimitive.int)
        }

    @Test
    fun `should recover from backward reset using last confirmed position`() =
        runTest {
            val fixture = RuntimeFixture(this)
            val binding =
                fixture.startPlayingAt(
                    positionSeconds = 600.0,
                    durationSeconds = 1_000.0,
                    bufferedSeconds = 650.0,
                )
            binding.callbacks.onTimeUpdate(
                positionSeconds = 0.0,
                durationSeconds = 0.0,
                bufferedSeconds = 0.0,
                playbackAdvanced = false,
            )
            runCurrent()

            fixture.assertRecoveredAt(startTimeTicks = 6_000_000_000L)
        }

    @Test
    fun `should recover when startup remains buffering`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()
            binding.callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
            fixture.nowMs = 30_000
            binding.callbacks.onTimeUpdate(
                positionSeconds = 12.0,
                durationSeconds = 1_000.0,
                bufferedSeconds = 12.0,
                playbackAdvanced = false,
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(setOf("source-1"), fixture.negotiations.last().excludedSourceIds)
        }

    @Test
    fun `should recover when source ends before expected runtime`() =
        runTest {
            val fixture = RuntimeFixture(this, runTimeTicks = 10_000_000_000L)
            val binding =
                fixture.startPlayingAt(
                    positionSeconds = 600.0,
                    durationSeconds = 1_000.0,
                    bufferedSeconds = 600.0,
                )
            binding.callbacks.onEnded()
            runCurrent()

            fixture.assertRecoveredAt(startTimeTicks = 6_000_000_000L)
        }

    @Test
    fun `should fail when recovery has no source left`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()
            fixture.failNextNegotiation = true

            fixture.bindings
                .single()
                .callbacks
                .onError(PlayerErrorDetails(reason = "decoder failed"))
            runCurrent()

            val snapshot = fixture.runtime.snapshot.value
            assertEquals(PlaybackStatus.FAILED, snapshot.status)
            assertEquals("Playback could not be prepared", snapshot.reason)
        }

    @Test
    fun `should continue startup after selected source is rejected`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.rejectNextNegotiation = true

            fixture.runtime.start()
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(setOf("source-3"), fixture.negotiations.last().excludedSourceIds)
            assertEquals(PlaybackStatus.LOADING, fixture.runtime.snapshot.value.status)
            assertNull(fixture.runtime.snapshot.value.reason)
            assertEquals(1, fixture.bindings.size)
            val rejection =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "source_release_rejected"
                }
            assertEquals(409, rejection.getValue("httpStatus").jsonPrimitive.int)
            assertEquals("delivery_rejected", rejection.getValue("failureReason").jsonPrimitive.content)
        }

    @Test
    fun `should keep terminal startup details out of user state`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.failNextNegotiation = true

            fixture.runtime.start()
            runCurrent()

            assertEquals(PlaybackStatus.FAILED, fixture.runtime.snapshot.value.status)
            assertEquals("Playback could not be prepared", fixture.runtime.snapshot.value.reason)
            val failure =
                fixture.telemetryEvents.single { event ->
                    event["event"]?.jsonPrimitive?.content == "playback_failed"
                }
            assertEquals("NoCompatibleSourceException", failure.getValue("errorType").jsonPrimitive.content)
            assertEquals("no compatible playback source", failure.getValue("errorMessage").jsonPrimitive.content)
        }

    @Test
    fun `should exclude arbitrary exception text from terminal telemetry`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.negotiationFailure = IllegalStateException("https://server/stream?api_key=fake-secret")

            fixture.runtime.start()
            runCurrent()

            val failure = fixture.telemetryEvents.single { it["event"]?.jsonPrimitive?.content == "playback_failed" }
            assertEquals("IllegalStateException", failure.getValue("errorType").jsonPrimitive.content)
            assertFalse(failure.toString().contains("fake-secret"))
        }

    @Test
    fun `should select negotiated audio before loading a full file`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.audioStreamIndex = 2

            fixture.runtime.start()

            val calls = fixture.bindings.single().calls
            assertTrue(calls.indexOf("audio:1") in 0 until calls.indexOf("load"))
        }

    @Test
    fun `should select the sole delivered audio track for transformed output`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.audioStreamIndex = 2

            fixture.runtime.start()

            val calls = fixture.bindings.single().calls
            assertTrue(calls.indexOf("audio:0") in 0 until calls.indexOf("load"))
        }

    @Test
    fun `should switch audio natively during direct play`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val binding = fixture.bindings.single()

            fixture.runtime.selectAudioTrack(
                fixture.runtime.snapshot.value.tracks.audioTracks
                    .last(),
            )

            assertEquals(1, fixture.negotiations.size)
            assertEquals(listOf(0, 1), binding.nativeAudioSelections)
            assertEquals(
                2,
                fixture.runtime.snapshot.value.tracks.selectedAudioTrack
                    ?.streamIndex,
            )
        }

    @Test
    fun `should switch back to the original native audio track`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            val tracks = fixture.runtime.snapshot.value.tracks.audioTracks
            fixture.runtime.selectAudioTrack(tracks.last())

            fixture.runtime.selectAudioTrack(tracks.first())

            assertEquals(
                listOf(tracks.first().typeOrdinal, tracks.last().typeOrdinal, tracks.first().typeOrdinal),
                fixture.bindings.single().nativeAudioSelections,
            )
            assertEquals(tracks.first(), fixture.runtime.snapshot.value.tracks.selectedAudioTrack)
            assertEquals(1, fixture.negotiations.size)
        }

    @Test
    fun `should renegotiate subtitle override when transcoding`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            runCurrent()

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            val override = fixture.negotiations[1].trackOverride
            assertEquals(3, override?.subtitleStreamIndex)
            assertEquals(1, override?.audioStreamIndex)
        }

    @Test
    fun `should switch embedded subtitle natively during static direct stream`() =
        runTest {
            val fixture =
                RuntimeFixture(
                    scope = this,
                    playMethodOverride = PlayMethod.DIRECT_STREAM,
                    staticDirectStream = true,
                )
            fixture.runtime.start()
            val binding = fixture.bindings.single()

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            runCurrent()

            assertEquals(1, fixture.negotiations.size)
            assertEquals(listOf(null, 0), binding.nativeSubtitleSelections)
        }

    @Test
    fun `should keep native subtitles off and clear displayed cues`() =
        runTest {
            val fixture =
                RuntimeFixture(
                    scope = this,
                    playMethodOverride = PlayMethod.DIRECT_STREAM,
                    staticDirectStream = true,
                )
            fixture.runtime.start()
            val binding = fixture.bindings.single()

            assertEquals(listOf<Int?>(null), binding.nativeSubtitleSelections)

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            binding.callbacks.onSubtitleCues(listOf(Cue.Builder().setText("Visible").build()))
            fixture.runtime.selectSubtitleTrack(null)

            assertEquals(listOf(null, 0, null), binding.nativeSubtitleSelections)
            assertEquals(emptyList<Cue>(), fixture.runtime.snapshot.value.subtitleCues)
        }

    @Test
    fun `should renegotiate embedded subtitle during HLS direct stream`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.DIRECT_STREAM)
            fixture.runtime.start()

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertEquals(listOf<Int?>(null), fixture.bindings.first().nativeSubtitleSelections)
        }

    @Test
    fun `should keep pipeline hidden during track renegotiation`() =
        runTest {
            val fixture = RuntimeFixture(this, playMethodOverride = PlayMethod.TRANSCODE)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()

            fixture.runtime.selectSubtitleTrack(
                fixture.runtime.snapshot.value.tracks.subtitleTracks
                    .single(),
            )
            runCurrent()

            assertEquals(2, fixture.negotiations.size)
            assertFalse(fixture.runtime.snapshot.value.pipeline.visible)
        }

    @Test
    fun `should stop and dispose once`() =
        runTest {
            val fixture = RuntimeFixture(this)
            fixture.runtime.start()
            fixture.bindings
                .single()
                .callbacks
                .onPlayingChange(true)
            runCurrent()

            fixture.runtime.stop()
            fixture.runtime.stop()
            runCurrent()

            assertEquals(PlaybackStatus.ENDED, fixture.runtime.snapshot.value.status)
            assertTrue(fixture.bindings.single().disposed)
            assertEquals(listOf("start", "stop"), fixture.sessionGateway.calls)
            assertNull(fixture.runtime.snapshot.value.reason)
        }
}
