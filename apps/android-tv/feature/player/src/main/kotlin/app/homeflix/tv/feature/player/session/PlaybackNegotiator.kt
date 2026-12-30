package app.homeflix.tv.feature.player.session

import app.homeflix.tv.core.network.ApiException
import app.homeflix.tv.feature.player.MediaSourceDto
import app.homeflix.tv.feature.player.PlayableItem
import app.homeflix.tv.feature.player.PlaybackInfoGateway
import app.homeflix.tv.feature.player.PlaybackInfoResult
import app.homeflix.tv.feature.player.ReleaseRequest
import app.homeflix.tv.feature.player.ResolveRequest
import app.homeflix.tv.feature.player.TrackOverride
import app.homeflix.tv.feature.player.tracks.compatibleAudioOverride
import kotlinx.serialization.json.JsonObject

private const val TICKS_PER_SECOND = 10_000_000L
private const val HTTP_CONFLICT = 409
private const val DELIVERY_REJECTED_REASON = "delivery_rejected"

class NoCompatibleSourceException : Exception("no compatible playback source")

class RejectedPlaybackSourceException(
    val mediaSourceId: String,
    val httpStatus: Int,
    cause: Throwable? = null,
) : Exception("playback source delivery rejected", cause)

data class NegotiationRequest(
    val item: PlayableItem,
    val userId: String,
    val startTimeTicks: Long,
    val excludedSourceIds: Set<String>,
    val preferredMediaSourceId: String?,
    val trackOverride: TrackOverride?,
    val pipeline: PlaybackPipelineIds,
)

data class PlaybackResolution(
    val mediaSource: MediaSourceDto,
    val pipelineHandle: String,
    val pipelineDecision: String,
    val audioStreamIndex: Int,
    val subtitleStreamIndex: Int,
    val sourceCount: Int,
    val videoDelivery: String?,
    val audioDelivery: String?,
    val sourceWidth: Int?,
    val sourceHeight: Int?,
)

data class AcceptedPlayback(
    val released: ReleasedPlayback,
    val mediaSource: MediaSourceDto,
    val videoSource: PlayerMediaSource,
    val sourceCount: Int,
    val startSeconds: Double,
    val videoDelivery: String?,
    val audioDelivery: String?,
    val sourceWidth: Int?,
    val sourceHeight: Int?,
)

class PlaybackNegotiator(
    private val gateway: PlaybackInfoGateway,
    private val deviceProfile: JsonObject,
    private val baseUrl: String,
    private val watcherFactory: ProgressWatcherFactory,
    private val createPipelineId: () -> String = ::defaultPipelineId,
) {
    fun createPipeline(item: PlayableItem): PlaybackPipelineIds =
        PlaybackPipelineIds(
            itemId = item.id,
            itemName = item.name,
            pipelineId = createPipelineId(),
            now = System::currentTimeMillis,
        )

    suspend fun negotiate(
        request: NegotiationRequest,
        onEvent: (PipelineEvent) -> Unit,
    ): AcceptedPlayback {
        val attempt = request.pipeline.startAttempt()
        onEvent(PipelineEvent.ResolutionStarted)
        val initialResolution = resolveWithProgress(request, attempt, onEvent)
        val audioOverride =
            if (request.trackOverride == null) compatibleAudioOverride(initialResolution, deviceProfile) else null
        val resolution =
            if (audioOverride == null) {
                initialResolution
            } else {
                resolveAttempt(request.copy(trackOverride = audioOverride), attempt).also {
                    check(
                        it.mediaSource.id == initialResolution.mediaSource.id,
                    ) { "audio override changed playback source" }
                }
            }
        val selected =
            request.pipeline.selectAttemptSource(
                mediaSourceId = resolution.mediaSource.id,
                sourceName = resolution.mediaSource.name,
            )
        onEvent(PipelineEvent.ResolutionCompleted(sourceCount = resolution.sourceCount))

        onEvent(streamStage(StageStatus.ACTIVE))
        val released =
            try {
                release(request, selected, resolution)
            } catch (failure: RejectedPlaybackSourceException) {
                onEvent(streamStage(StageStatus.FAILED, reason = DELIVERY_REJECTED_REASON))
                throw failure
            }
        onEvent(streamStage(StageStatus.COMPLETE))
        onEvent(PipelineEvent.ReleaseCompleted)

        return AcceptedPlayback(
            released = released,
            mediaSource = resolution.mediaSource,
            videoSource = videoSource(baseUrl, released),
            sourceCount = resolution.sourceCount,
            startSeconds = request.startTimeTicks.toDouble() / TICKS_PER_SECOND,
            videoDelivery = resolution.videoDelivery,
            audioDelivery = resolution.audioDelivery,
            sourceWidth = resolution.sourceWidth,
            sourceHeight = resolution.sourceHeight,
        )
    }

    private suspend fun resolveWithProgress(
        request: NegotiationRequest,
        attempt: PlaybackAttempt,
        onEvent: (PipelineEvent) -> Unit,
    ): PlaybackResolution {
        val watcher =
            watcherFactory.watch(
                pipelineId = request.pipeline.pipelineId,
                attemptId = attempt.attemptId,
                onEvent = onEvent,
            )
        return try {
            resolveAttempt(request, attempt)
        } finally {
            watcher.stop()
        }
    }

    private suspend fun resolveAttempt(
        request: NegotiationRequest,
        attempt: PlaybackAttempt,
    ): PlaybackResolution {
        val playbackInfo =
            gateway.resolveAttempt(
                ResolveRequest(
                    itemId = request.item.id,
                    userId = request.userId,
                    startTimeTicks = request.startTimeTicks,
                    deviceProfile = deviceProfile,
                    pipelineId = request.pipeline.pipelineId,
                    attemptId = attempt.attemptId,
                    rejectedSourceIds = request.excludedSourceIds,
                    preferredMediaSourceId = request.trackOverride?.mediaSourceId ?: request.preferredMediaSourceId,
                    trackOverride = request.trackOverride,
                    policy = androidTvPlaybackPolicy(),
                ),
            )
        if (playbackInfo.errorCode != null || playbackInfo.mediaSources.isEmpty()) {
            throw NoCompatibleSourceException()
        }
        val resolved = resolvedAttempt(playbackInfo)
        if (resolved.mediaSource.id in request.excludedSourceIds) throw NoCompatibleSourceException()
        return resolved
    }

    private fun resolvedAttempt(playbackInfo: PlaybackInfoResult): PlaybackResolution {
        val mediaSource = playbackInfo.mediaSources.singleOrNull()
        val pipelineHandle = playbackInfo.pipelineHandle?.takeIf(String::isNotEmpty)
        val pipelineDecision = playbackInfo.pipelineDecision?.takeIf(String::isNotEmpty)
        val audioStreamIndex = playbackInfo.pipelineAudioStreamIndex
        val subtitleStreamIndex = playbackInfo.pipelineSubtitleStreamIndex
        checkNotNull(mediaSource) { "incomplete playback resolution" }
        checkNotNull(pipelineHandle) { "incomplete playback resolution" }
        checkNotNull(pipelineDecision) { "incomplete playback resolution" }
        checkNotNull(audioStreamIndex) { "incomplete playback resolution" }
        checkNotNull(subtitleStreamIndex) { "incomplete playback resolution" }
        return PlaybackResolution(
            mediaSource = mediaSource,
            pipelineHandle = pipelineHandle,
            pipelineDecision = pipelineDecision,
            audioStreamIndex = audioStreamIndex,
            subtitleStreamIndex = subtitleStreamIndex,
            sourceCount = playbackInfo.pipelineSourceCount ?: 1,
            videoDelivery = playbackInfo.videoDelivery,
            audioDelivery = playbackInfo.audioDelivery,
            sourceWidth = playbackInfo.sourceWidth,
            sourceHeight = playbackInfo.sourceHeight,
        )
    }

    private suspend fun release(
        request: NegotiationRequest,
        attempt: PlaybackAttempt,
        resolution: PlaybackResolution,
    ): ReleasedPlayback {
        val playbackInfo =
            try {
                gateway.releaseSource(
                    ReleaseRequest(
                        itemId = request.item.id,
                        userId = request.userId,
                        startTimeTicks = request.startTimeTicks,
                        deviceProfile = deviceProfile,
                        pipelineId = request.pipeline.pipelineId,
                        attemptId = attempt.attemptId,
                        mediaSourceId = resolution.mediaSource.id,
                        pipelineHandle = resolution.pipelineHandle,
                        pipelineDecision = resolution.pipelineDecision,
                        audioStreamIndex = resolution.audioStreamIndex,
                        subtitleStreamIndex = resolution.subtitleStreamIndex,
                        policy = androidTvPlaybackPolicy(resolution.mediaSource),
                    ),
                )
            } catch (failure: ApiException) {
                if (failure.status != HTTP_CONFLICT) throw failure
                throw RejectedPlaybackSourceException(
                    mediaSourceId = resolution.mediaSource.id,
                    httpStatus = failure.status,
                    cause = failure,
                )
            }
        val mediaSource =
            playbackInfo.mediaSources.find { it.id == resolution.mediaSource.id }
                ?: resolution.mediaSource
        val playSessionId =
            checkNotNull(playbackInfo.playSessionId) { "release did not return a play session" }
        val playMethod =
            checkNotNull(playbackMethod(mediaSource) ?: playbackMethod(resolution.mediaSource)) {
                "released source has no playback method"
            }
        return ReleasedPlayback(
            itemId = request.item.id,
            mediaSourceId = mediaSource.id,
            playSessionId = playSessionId,
            playMethod = playMethod,
            audioStreamIndex = resolution.audioStreamIndex,
            subtitleStreamIndex = resolution.subtitleStreamIndex,
            pipelineId = request.pipeline.pipelineId,
            attemptId = attempt.attemptId,
            transcodingUrl = mediaSource.transcodingUrl,
            transcodingSubProtocol = mediaSource.transcodingSubProtocol,
        )
    }

    private fun streamStage(
        status: StageStatus,
        reason: String? = null,
    ): PipelineEvent.StageProgress =
        PipelineEvent.StageProgress(
            stageId = STREAM_STAGE_ID,
            label = STREAM_STAGE_LABEL,
            order = STREAM_STAGE_ORDER,
            status = status,
            reason = reason,
        )

    private companion object {
        const val STREAM_STAGE_ID = "stream"
        const val STREAM_STAGE_LABEL = "Preparing stream"
        const val STREAM_STAGE_ORDER = 900
    }
}
