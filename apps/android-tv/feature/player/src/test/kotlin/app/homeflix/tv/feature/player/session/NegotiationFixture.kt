package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.PlaybackInfoGateway
import app.homeflix.tv.feature.player.PlaybackInfoResult
import app.homeflix.tv.feature.player.ReleaseRequest
import app.homeflix.tv.feature.player.ResolveRequest

internal class FakePlaybackInfoGateway : PlaybackInfoGateway {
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

internal class RecordingWatcherFactory : ProgressWatcherFactory {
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
