package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.MediaSourceDto
import app.homeflix.tv.feature.player.MediaStreamDto
import app.homeflix.tv.feature.player.PlayMethod
import app.homeflix.tv.feature.player.PlayableItem
import app.homeflix.tv.feature.player.SessionContext
import app.homeflix.tv.feature.player.SessionReportGateway
import app.homeflix.tv.feature.player.SessionSnapshot
import app.homeflix.tv.feature.player.TelemetryGateway
import app.homeflix.tv.feature.player.recovery.PlaybackEngineState
import org.junit.jupiter.api.Assertions.assertEquals

internal class RuntimeFixture(
    scope: kotlinx.coroutines.CoroutineScope,
    playMethodOverride: PlayMethod = PlayMethod.DIRECT_PLAY,
    runTimeTicks: Long? = null,
    memoryUsage: (() -> PlaybackMemoryUsage)? = null,
    private val staticDirectStream: Boolean = false,
    private val negotiationEvents: List<PipelineEvent> =
        listOf(PipelineEvent.ResolutionStarted, PipelineEvent.ReleaseCompleted),
) {
    val negotiations = mutableListOf<NegotiationRequest>()
    val bindings = mutableListOf<FakeBinding>()
    val sessionGateway = CallRecordingSessionGateway()
    val telemetryEvents = mutableListOf<kotlinx.serialization.json.JsonObject>()
    var negotiationFailure: Exception? = null
    var initialSubtitleStreamIndex = -1
    var nextBindingFailure: Exception? = null
    var progressive = false
    var returnedSource: String? = null
    var audioStreamIndex = 1
    var extraStreams = emptyList<MediaStreamDto>()
    var beforeNegotiation: suspend () -> Unit = {}
    var failNextNegotiation = false
    var availableSources = emptySet<String>()
    var rejectNextNegotiation = false
    var holdAudioStart = false
    var nowMs = 0L

    private val telemetryGateway =
        object : TelemetryGateway {
            override suspend fun logPipelineEvent(payload: kotlinx.serialization.json.JsonObject) {
                telemetryEvents.add(payload)
            }
        }

    private val pipeline =
        PlaybackPipelineIds(
            itemId = "item-1",
            itemName = "Item",
            pipelineId = "native-abc",
            now = { 0L },
        )

    val runtime =
        PlaybackRuntime(
            scope = scope,
            dependencies =
                PlaybackRuntimeDependencies(
                    negotiate = { request, onEvent ->
                        negotiations.add(request)
                        beforeNegotiation()
                        negotiationFailure?.let { throw it }
                        val exhausted =
                            availableSources.isNotEmpty() && (availableSources - request.excludedSourceIds).isEmpty()
                        if (failNextNegotiation || exhausted) throw NoCompatibleSourceException()
                        if (rejectNextNegotiation) {
                            rejectNextNegotiation = false
                            onEvent(
                                PipelineEvent.StageProgress(
                                    stageId = "stream",
                                    label = "Preparing stream",
                                    order = 900,
                                    status = StageStatus.FAILED,
                                    sourceAttempt = 3,
                                    sourceCount = 104,
                                    reason = "delivery_rejected",
                                ),
                            )
                            throw RejectedPlaybackSourceException(
                                mediaSourceId = "source-3",
                                httpStatus = 409,
                            )
                        }
                        negotiationEvents.forEach(onEvent)
                        accepted(request, playMethodOverride)
                    },
                    bindPlayer = { callbacks ->
                        FakeBinding(callbacks).also {
                            it.loadFailure = nextBindingFailure
                            it.silent = holdAudioStart
                            nextBindingFailure = null
                            bindings.add(it)
                        }
                    },
                    createReporter = { context ->
                        PlaybackSessionReporter(gateway = sessionGateway, context = context, now = { 0L })
                    },
                    telemetry =
                        PlaybackTelemetry(
                            gateway = telemetryGateway,
                            pipeline = pipeline,
                            scope = scope,
                        ),
                    pipeline = pipeline,
                    monitoring =
                        PlaybackRuntimeMonitoring(
                            nowMs = { nowMs },
                            memoryUsage = memoryUsage,
                        ),
                ),
            request =
                PlaybackStartRequest(
                    item =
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
                            runTimeTicks = runTimeTicks,
                        ),
                    userId = "user-1",
                    startTimeTicks = 120_000_000,
                ),
        )

    suspend fun beginBuffering(): PlayerCallbacks {
        runtime.start()
        val callbacks = bindings.single().callbacks
        callbacks.onPlaybackStateChange(PlaybackEngineState.READY, playWhenReady = true)
        callbacks.onPlayingChange(true)
        callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, playWhenReady = true)
        callbacks.onPlayingChange(false)
        return callbacks
    }

    suspend fun startPlayingAt(
        positionSeconds: Double,
        durationSeconds: Double,
        bufferedSeconds: Double,
    ): FakeBinding {
        runtime.start()
        val binding = bindings.single()
        binding.callbacks.onPlayingChange(true)
        binding.callbacks.onFirstFrame()
        binding.callbacks.onTimeUpdate(
            positionSeconds = positionSeconds,
            durationSeconds = durationSeconds,
            bufferedSeconds = bufferedSeconds,
            playbackAdvanced = true,
        )
        return binding
    }

    fun assertRecoveredAt(startTimeTicks: Long) {
        assertEquals(2, negotiations.size)
        assertEquals(startTimeTicks, negotiations.last().startTimeTicks)
        assertEquals(setOf("source-1"), negotiations.last().excludedSourceIds)
    }

    private fun accepted(
        request: NegotiationRequest,
        playMethod: PlayMethod,
    ): AcceptedPlayback {
        val mediaSource =
            MediaSourceDto(
                id = returnedSource ?: request.preferredMediaSourceId ?: "source-${negotiations.size}",
                name = "Source",
                supportsDirectPlay = playMethod == PlayMethod.DIRECT_PLAY,
                supportsDirectStream = playMethod == PlayMethod.DIRECT_STREAM,
                supportsTranscoding = true,
                transcodingUrl =
                    if (staticDirectStream) {
                        "/Videos/item-1/stream?Static=true"
                    } else {
                        "/videos/item-1/main.m3u8"
                    },
                transcodingSubProtocol = if (staticDirectStream) null else "hls",
                mediaStreams = fixtureStreams() + extraStreams,
            )
        val released =
            ReleasedPlayback(
                itemId = "item-1",
                mediaSourceId = mediaSource.id,
                playSessionId = "session-1",
                playMethod = playMethod,
                audioStreamIndex = audioStreamIndex,
                subtitleStreamIndex = request.trackOverride?.subtitleStreamIndex ?: initialSubtitleStreamIndex,
                pipelineId = "native-abc",
                attemptId = "native-abc-a${negotiations.size}",
                transcodingUrl = mediaSource.transcodingUrl,
                transcodingSubProtocol = mediaSource.transcodingSubProtocol,
            )
        return AcceptedPlayback(
            released = released,
            mediaSource = mediaSource,
            videoSource =
                if (progressive) {
                    PlayerMediaSource("http://server/remux", false, TimelineMode.SERVER_PRESEEKED)
                } else {
                    videoSource("http://server", released)
                },
            sourceCount = 3,
            startSeconds = request.startTimeTicks.toDouble() / 10_000_000L,
            videoDelivery = null,
            audioDelivery = null,
            sourceWidth = null,
            sourceHeight = null,
        )
    }
}

private fun fixtureStreams(): List<MediaStreamDto> =
    listOf(
        fixtureStream(index = 1, type = "Audio", language = "eng", channels = 6),
        fixtureStream(index = 2, type = "Audio", language = "nor", channels = 2),
        fixtureStream(index = 3, type = "Subtitle", language = "eng", isExternal = false),
    )

internal fun fixtureStream(
    index: Int,
    type: String,
    language: String,
    channels: Int? = null,
    isExternal: Boolean? = null,
): MediaStreamDto =
    MediaStreamDto(
        index = index,
        type = type,
        language = language,
        displayTitle = null,
        title = null,
        channels = channels,
        isForced = false,
        isHearingImpaired = false,
        isExternal = isExternal,
    )

internal class FakeBinding(
    val callbacks: PlayerCallbacks,
) : PlayerBinding {
    var loadedStartSeconds: Double? = null
    var disposed = false
    var loadFailure: Exception? = null
    var positionSeconds = 30.0
    var isPaused = false
    var silent = false
    var subtitleSelectionFailure: Exception? = null
    val nativeAudioSelections = mutableListOf<Int>()
    val nativeSubtitleSelections = mutableListOf<Int?>()
    val calls = mutableListOf<String>()

    override suspend fun load(
        source: PlayerMediaSource,
        startSeconds: Double,
    ) {
        calls.add("load")
        loadFailure?.let { throw it }
        loadedStartSeconds = startSeconds
        if (silent) callbacks.onPlaybackStateChange(PlaybackEngineState.BUFFERING, true)
    }

    override fun play() {
        isPaused = false
        callbacks.onPlaybackStateChange(PlaybackEngineState.READY, true)
        callbacks.onPlayingChange(true)
    }

    override fun pause() {
        isPaused = true
        if (silent) return
        callbacks.onPlaybackStateChange(PlaybackEngineState.READY, false)
        callbacks.onPlayingChange(false)
    }

    override fun seekTo(seconds: Double) {
        positionSeconds = seconds
    }

    override fun selectNativeAudioTrack(typeOrdinal: Int) {
        calls.add("audio:$typeOrdinal")
        nativeAudioSelections.add(typeOrdinal)
    }

    override fun selectNativeSubtitleTrack(typeOrdinal: Int?) {
        if (typeOrdinal != null) subtitleSelectionFailure?.let { throw it }
        calls.add("subtitle:$typeOrdinal")
        nativeSubtitleSelections.add(typeOrdinal)
    }

    override fun snapshot(): PlayerSnapshot =
        PlayerSnapshot(positionSeconds = positionSeconds, durationSeconds = 100.0, isPaused = isPaused)

    override fun dispose() {
        disposed = true
    }
}

internal class CallRecordingSessionGateway : SessionReportGateway {
    val calls = mutableListOf<String>()
    var beforeStop: suspend () -> Unit = {}
    val started = mutableListOf<SessionSnapshot>()
    val stopped = mutableListOf<SessionSnapshot>()
    val progress = mutableListOf<SessionSnapshot>()

    override suspend fun reportStart(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) {
        calls.add("start")
        started.add(snapshot)
    }

    override suspend fun reportProgress(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) {
        calls.add("progress")
        progress.add(snapshot)
    }

    override suspend fun reportStop(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) {
        calls.add("stop")
        beforeStop()
        stopped.add(snapshot)
    }
}
