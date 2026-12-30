package app.homeflix.tv.feature.player

import kotlinx.coroutines.awaitCancellation
import kotlinx.serialization.json.JsonObject

internal class StageEmittingGateway(
    private val events: List<PipelineEventDto>,
) : PlayerGateway {
    override suspend fun resolveAttempt(request: ResolveRequest): PlaybackInfoResult = awaitCancellation()

    override suspend fun releaseSource(request: ReleaseRequest): PlaybackInfoResult = awaitCancellation()

    override suspend fun pipelineProgress(
        pipelineId: String,
        attemptId: String,
        afterSequence: Long,
    ): List<PipelineEventDto> = events.filter { it.sequence > afterSequence }

    override suspend fun reportStart(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) = Unit

    override suspend fun reportProgress(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) = Unit

    override suspend fun reportStop(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) = Unit

    override suspend fun logPipelineEvent(payload: JsonObject) = Unit

    override suspend fun fetchItem(
        userId: String,
        itemId: String,
    ): PlayableItem =
        PlayableItem(
            id = itemId,
            name = "Movie Title",
            type = "Movie",
            seriesId = null,
            seriesName = null,
            indexNumber = null,
            parentIndexNumber = null,
            isMissing = false,
            resumePositionTicks = 0,
            backdropUrl = null,
        )

    override suspend fun nextUpEpisode(
        userId: String,
        seriesId: String,
    ): PlayableItem? = null

    override suspend fun followingEpisodes(
        userId: String,
        seriesId: String,
        itemId: String,
    ): List<PlayableItem> = emptyList()

    override suspend fun seriesEpisodes(
        userId: String,
        seriesId: String,
        itemId: String,
    ): List<PlayableItem> = emptyList()

    override suspend fun mediaSegments(itemId: String): List<SegmentDto> = emptyList()
}
