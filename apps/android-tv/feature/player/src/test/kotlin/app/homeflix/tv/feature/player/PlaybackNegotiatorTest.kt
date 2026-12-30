package app.homeflix.tv.feature.player

import app.homeflix.tv.core.network.ApiException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class PlaybackNegotiatorTest {
    private val gateway = FakePlaybackInfoGateway()
    private val watcherFactory = RecordingWatcherFactory()

    @Test
    fun `should resolve release and build direct source`() =
        runTest {
            val events = mutableListOf<PipelineEvent>()

            val accepted = negotiator().negotiate(request(), events::add)

            assertEquals("source-1", accepted.released.mediaSourceId)
            assertEquals(PlayMethod.DIRECT_PLAY, accepted.released.playMethod)
            assertEquals("session-1", accepted.released.playSessionId)
            assertTrue(accepted.videoSource.url.contains("/Videos/item-1/stream"))
            assertEquals(2, accepted.sourceCount)
            assertEquals(12.0, accepted.startSeconds)
            assertTrue(events.contains(PipelineEvent.ResolutionStarted))
            assertTrue(events.contains(PipelineEvent.ReleaseCompleted))
            assertTrue(watcherFactory.stopped)
            val release = gateway.releaseRequests.single()
            assertEquals("handle-1", release.pipelineHandle)
            assertEquals("decision-1", release.pipelineDecision)
            assertEquals(1, release.audioStreamIndex)
            assertEquals(-1, release.subtitleStreamIndex)
        }

    @Test
    fun `should pass exclusions and override to resolve`() =
        runTest {
            negotiator().negotiate(
                request(
                    excludedSourceIds = setOf("bad-1", "bad-2"),
                    trackOverride =
                        TrackOverride(mediaSourceId = "source-1", audioStreamIndex = 2, subtitleStreamIndex = 4),
                ),
            ) {}

            val resolve = gateway.resolveRequests.single()
            assertEquals(setOf("bad-1", "bad-2"), resolve.rejectedSourceIds)
            assertEquals("source-1", resolve.preferredMediaSourceId)
            assertEquals(
                TrackOverride(mediaSourceId = "source-1", audioStreamIndex = 2, subtitleStreamIndex = 4),
                resolve.trackOverride,
            )
        }

    @Test
    fun `should enable release direct stream for supported source`() =
        runTest {
            gateway.resolveResult =
                playbackInfo(
                    sources =
                        listOf(
                            mediaSource().copy(
                                supportsDirectPlay = false,
                                supportsDirectStream = true,
                                transcodingUrl = "/Videos/item-1/master.m3u8",
                                transcodingSubProtocol = "hls",
                                isRemote = true,
                            ),
                        ),
                )

            negotiator().negotiate(request()) {}

            val release = gateway.releaseRequests.single()
            assertEquals(false, release.policy.enableDirectPlay)
            assertEquals(true, release.policy.enableDirectStream)
        }

    @Test
    fun `should retain selected source name for later telemetry`() =
        runTest {
            val request = request()

            negotiator().negotiate(request) {}

            val event = request.pipeline.nextEvent("player_failed")
            assertEquals("Remux", event.getValue("sourceName").jsonPrimitive.content)
        }

    @Test
    fun `should identify source rejected by release conflict`() =
        runTest {
            gateway.releaseFailure = ApiException(status = 409, path = "/Items/item-1/PlaybackInfo")
            val events = mutableListOf<PipelineEvent>()

            val failure = runCatching { negotiator().negotiate(request(), events::add) }.exceptionOrNull()

            assertTrue(failure is RejectedPlaybackSourceException)
            assertEquals("source-1", (failure as RejectedPlaybackSourceException).mediaSourceId)
            assertEquals(409, failure.httpStatus)
            assertTrue(
                events.any { event ->
                    event is PipelineEvent.StageProgress &&
                        event.status == StageStatus.FAILED &&
                        event.reason == "delivery_rejected"
                },
            )
        }

    @Test
    fun `should fail without compatible source`() =
        runTest {
            gateway.resolveResult = playbackInfo(sources = emptyList())

            val failure = runCatching { negotiator().negotiate(request()) {} }.exceptionOrNull()

            assertTrue(failure is NoCompatibleSourceException)
        }

    @Test
    fun `should reject incomplete resolution`() =
        runTest {
            gateway.resolveResult = playbackInfo().copy(pipelineHandle = null)

            val failure = runCatching { negotiator().negotiate(request()) {} }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
        }

    @Test
    fun `should stop watcher when resolve throws`() =
        runTest {
            gateway.resolveFailure = IllegalStateException("resolve exploded")

            val failure = runCatching { negotiator().negotiate(request()) {} }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertTrue(watcherFactory.stopped)
        }

    @Test
    fun `should validate compatible audio before releasing conversion source`() =
        runTest {
            gateway.resolveResult = conversionPlaybackInfo()
            gateway.overrideResult =
                gateway.resolveResult.copy(
                    pipelineAudioStreamIndex = 2,
                    pipelineHandle = "audio-copy-handle",
                    audioDelivery = "copy",
                )

            val accepted = negotiator(audioProfile()).negotiate(request()) {}

            assertEquals(2, accepted.released.audioStreamIndex)
            assertEquals("copy", accepted.audioDelivery)
            assertEquals(2, gateway.resolveRequests.size)
            assertEquals(TrackOverride("source-1", 2, -1), gateway.resolveRequests.last().trackOverride)
            assertEquals("audio-copy-handle", gateway.releaseRequests.single().pipelineHandle)
            assertEquals(120_000_000L, gateway.resolveRequests.last().startTimeTicks)
        }

    @Test
    fun `should not watch progress during compatible audio resolution`() =
        runTest {
            gateway.resolveResult = conversionPlaybackInfo()

            negotiator(audioProfile()).negotiate(request()) {}

            assertEquals(2, gateway.resolveRequests.size)
            assertEquals(1, watcherFactory.watchCount)
        }

    @Test
    fun `should retain explicit audio choice even when conversion is needed`() =
        runTest {
            gateway.resolveResult = conversionPlaybackInfo()

            negotiator(audioProfile()).negotiate(request(trackOverride = TrackOverride("source-1", 1, -1))) {}

            assertEquals(1, gateway.resolveRequests.size)
            assertEquals(1, gateway.releaseRequests.single().audioStreamIndex)
        }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "language",
            "unknownLanguage",
            "commentary",
            "audioDescriptive",
            "audioDescriptionDisplayTitle",
            "descriptiveAudio",
            "channels",
            "zeroChannels",
            "unknownChannels",
            "codec",
            "hearing",
        ],
    )
    fun `should not switch to incompatible or different content audio`(constraint: String) =
        runTest {
            val info = conversionPlaybackInfo()
            val source = info.mediaSources.single()
            val alternate = source.mediaStreams.last()
            val track =
                when (constraint) {
                    "language" -> alternate.copy(language = "nor")
                    "unknownLanguage" -> alternate.copy(language = null)
                    "commentary" -> alternate.copy(title = "Director commentary")
                    "audioDescriptive" -> alternate.copy(title = "Original 2.0 (audio descriptive)")
                    "audioDescriptionDisplayTitle" -> alternate.copy(displayTitle = "English Audio Description")
                    "descriptiveAudio" -> alternate.copy(title = "English Descriptive Audio")
                    "channels" -> alternate.copy(channels = 8)
                    "zeroChannels" -> alternate.copy(channels = 0)
                    "unknownChannels" -> alternate.copy(channels = null)
                    "codec" -> alternate.copy(codec = "truehd")
                    else -> alternate.copy(isHearingImpaired = true)
                }
            gateway.resolveResult =
                info.copy(
                    mediaSources =
                        listOf(
                            source.copy(
                                mediaStreams = listOf(source.mediaStreams.first(), track),
                            ),
                        ),
                )

            negotiator(audioProfile()).negotiate(request()) {}

            assertEquals(1, gateway.resolveRequests.size)
        }

    @Test
    fun `should leave copying audio unchanged`() =
        runTest {
            gateway.resolveResult = conversionPlaybackInfo().copy(audioDelivery = "copy")

            negotiator(audioProfile()).negotiate(request()) {}

            assertEquals(1, gateway.resolveRequests.size)
            assertEquals(1, gateway.releaseRequests.single().audioStreamIndex)
        }

    @Test
    fun `should stop after one alternate audio resolution`() =
        runTest {
            gateway.resolveResult = conversionPlaybackInfo()

            val accepted = negotiator(audioProfile()).negotiate(request()) {}

            assertEquals(2, gateway.resolveRequests.size)
            assertEquals("encode", accepted.audioDelivery)
            assertEquals(1, accepted.released.audioStreamIndex)
        }

    @Test
    fun `should reject source change during audio resolution`() =
        runTest {
            gateway.resolveResult = conversionPlaybackInfo()
            gateway.overrideResult = playbackInfo(listOf(mediaSource().copy(id = "other-source")))

            val failure = runCatching { negotiator(audioProfile()).negotiate(request()) {} }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertTrue(gateway.releaseRequests.isEmpty())
        }

    private fun negotiator(profile: JsonObject = buildJsonObject {}): PlaybackNegotiator =
        PlaybackNegotiator(
            gateway = gateway,
            deviceProfile = profile,
            baseUrl = "http://server.test:8096",
            watcherFactory = watcherFactory,
            createPipelineId = { "native-abc" },
        )

    private fun request(
        excludedSourceIds: Set<String> = emptySet(),
        trackOverride: TrackOverride? = null,
    ): NegotiationRequest =
        NegotiationRequest(
            item = item(),
            userId = "user-1",
            startTimeTicks = 120_000_000,
            excludedSourceIds = excludedSourceIds,
            preferredMediaSourceId = null,
            trackOverride = trackOverride,
            pipeline =
                PlaybackPipelineIds(itemId = "item-1", itemName = "Item", pipelineId = "native-abc", now = { 0L }),
        )

    private fun item(): PlayableItem =
        PlayableItem(
            id = "item-1",
            name = "Item",
            type = "Movie",
            seriesId = null,
            seriesName = null,
            indexNumber = null,
            parentIndexNumber = null,
            isMissing = false,
            resumePositionTicks = 0,
            backdropUrl = null,
        )
}

private fun playbackInfo(sources: List<MediaSourceDto> = listOf(mediaSource())): PlaybackInfoResult =
    PlaybackInfoResult(
        playSessionId = "session-1",
        errorCode = null,
        mediaSources = sources,
        pipelineHandle = "handle-1",
        pipelineDecision = "decision-1",
        pipelineAudioStreamIndex = 1,
        pipelineSubtitleStreamIndex = -1,
        pipelineSourceCount = 2,
        videoDelivery = "direct",
        audioDelivery = "direct",
        sourceWidth = 3840,
        sourceHeight = 2160,
    )

private fun mediaSource(): MediaSourceDto =
    MediaSourceDto(
        id = "source-1",
        name = "Remux",
        supportsDirectPlay = true,
        supportsDirectStream = false,
        supportsTranscoding = true,
        transcodingUrl = null,
        transcodingSubProtocol = null,
        mediaStreams = emptyList(),
    )

private class FakePlaybackInfoGateway : PlaybackInfoGateway {
    var resolveResult: PlaybackInfoResult = playbackInfo()
    var overrideResult: PlaybackInfoResult? = null
    var resolveFailure: Exception? = null
    var releaseFailure: Exception? = null
    val resolveRequests = mutableListOf<ResolveRequest>()
    val releaseRequests = mutableListOf<ReleaseRequest>()

    override suspend fun resolveAttempt(request: ResolveRequest): PlaybackInfoResult {
        resolveRequests.add(request)
        resolveFailure?.let { throw it }
        return if (request.trackOverride != null) overrideResult ?: resolveResult else resolveResult
    }

    override suspend fun releaseSource(request: ReleaseRequest): PlaybackInfoResult {
        releaseRequests.add(request)
        releaseFailure?.let { throw it }
        return resolveResult
    }
}

private class RecordingWatcherFactory : ProgressWatcherFactory {
    var stopped = false
    var watchCount = 0

    override fun watch(
        pipelineId: String,
        attemptId: String,
        onEvent: (PipelineEvent) -> Unit,
    ): ProgressWatchHandle {
        watchCount += 1
        return object : ProgressWatchHandle {
            override suspend fun stop() {
                stopped = true
            }
        }
    }
}

private fun audioProfile(): JsonObject =
    Json.parseToJsonElement(
        """{"DirectPlayProfiles":[{"Type":"Video","AudioCodec":"ac3"}],
        "CodecProfiles":[{"Type":"Audio","Codec":"ac3","Conditions":[
        {"Condition":"LessThanEqual","Property":"AudioChannels","Value":"6","IsRequired":true}]}]}""",
    ) as JsonObject

private fun conversionPlaybackInfo(): PlaybackInfoResult {
    val selected =
        MediaStreamDto(
            index = 1,
            type = "Audio",
            language = "eng",
            displayTitle = null,
            title = null,
            channels = 8,
            isForced = false,
            isHearingImpaired = false,
            isExternal = false,
            codec = "truehd",
        )
    return playbackInfo(
        listOf(
            mediaSource().copy(
                mediaStreams =
                    listOf(
                        selected,
                        selected.copy(index = 2, channels = 6, codec = "ac3"),
                    ),
            ),
        ),
    ).copy(audioDelivery = "encode")
}
