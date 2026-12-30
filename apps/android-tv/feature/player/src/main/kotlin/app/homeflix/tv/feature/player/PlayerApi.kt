package app.homeflix.tv.feature.player

import app.homeflix.tv.core.network.JsonApiClient
import app.homeflix.tv.feature.player.session.PlaybackRequestPolicy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val NEXT_UP_LIMIT = 1
private const val FOLLOWING_EPISODES_LIMIT = 2

@Suppress("TooManyFunctions")
class PlayerApi(
    private val baseUrl: String,
    private val client: JsonApiClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : PlayerGateway {
    override suspend fun resolveAttempt(request: ResolveRequest): PlaybackInfoResult {
        val body =
            buildJsonObject {
                putPlaybackBase(request.userId, request.startTimeTicks, request.deviceProfile, request.policy)
                put("PlaybackPipelineId", request.pipelineId)
                put("PlaybackAttemptId", request.attemptId)
                put("PlaybackPipelineResolve", true)
                putJsonArray("PlaybackRejectedSourceIds") {
                    request.rejectedSourceIds.sorted().forEach { add(it) }
                }
                request.preferredMediaSourceId?.let { put("PlaybackPreferredMediaSourceId", it) }
                request.trackOverride?.let { override ->
                    put("PlaybackPipelineTrackOverride", true)
                    put("AudioStreamIndex", override.audioStreamIndex)
                    put("SubtitleStreamIndex", override.subtitleStreamIndex)
                }
            }
        return parsePlaybackInfo(client.post("/Items/${request.itemId}/PlaybackInfo", body.toString()))
    }

    override suspend fun releaseSource(request: ReleaseRequest): PlaybackInfoResult {
        val body =
            buildJsonObject {
                putPlaybackBase(request.userId, request.startTimeTicks, request.deviceProfile, request.policy)
                put("MediaSourceId", request.mediaSourceId)
                put("PlaybackPipelineId", request.pipelineId)
                put("PlaybackAttemptId", request.attemptId)
                put("PlaybackPipelineHandle", request.pipelineHandle)
                put("PlaybackPipelineAccepted", true)
                put("PlaybackPipelineDecision", request.pipelineDecision)
                put("AudioStreamIndex", request.audioStreamIndex)
                put("SubtitleStreamIndex", request.subtitleStreamIndex)
            }
        return parsePlaybackInfo(client.post("/Items/${request.itemId}/PlaybackInfo", body.toString()))
    }

    override suspend fun pipelineProgress(
        pipelineId: String,
        attemptId: String,
        afterSequence: Long,
    ): List<PipelineEventDto> {
        val payload =
            client.get(
                path = "/Playback/PipelineProgress",
                query =
                    mapOf(
                        "pipelineId" to pipelineId,
                        "attemptId" to attemptId,
                        "afterSequence" to afterSequence.toString(),
                    ),
            )
        return json.decodeFromString<PipelineProgressResponse>(payload).events.map { event ->
            PipelineEventDto(
                sequence = event.sequence,
                stageId = event.stageId,
                label = event.label,
                order = event.order,
                status = event.status,
                sourceAttempt = event.sourceAttempt,
                sourceCount = event.sourceCount,
                reason = event.reason,
            )
        }
    }

    override suspend fun reportStart(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) {
        client.post("/Sessions/Playing", sessionPayload(context, snapshot).toString())
    }

    override suspend fun reportProgress(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) {
        client.post("/Sessions/Playing/Progress", sessionPayload(context, snapshot).toString())
    }

    override suspend fun reportStop(
        context: SessionContext,
        snapshot: SessionSnapshot,
    ) {
        val payload =
            buildJsonObject {
                sessionPayload(context, snapshot).forEach { (key, value) -> put(key, value) }
                put("Failed", snapshot.failed)
            }
        client.post("/Sessions/Playing/Stopped", payload.toString())
    }

    override suspend fun logPipelineEvent(payload: JsonObject) {
        client.post("/ClientLog/PlaybackPipeline", payload.toString())
    }

    override suspend fun fetchItem(
        userId: String,
        itemId: String,
    ): PlayableItem {
        val payload =
            client.get(
                path = "/Users/$userId/Items/$itemId",
                query =
                    mapOf(
                        "includeMediaSources" to "false",
                        "includeMediaStreams" to "false",
                        "waitForSeriesTree" to "false",
                    ),
            )
        return json.decodeFromString<PlayableItemDto>(payload).toPlayableItem(baseUrl)
    }

    override suspend fun nextUpEpisode(
        userId: String,
        seriesId: String,
    ): PlayableItem? {
        val payload =
            client.get(
                path = "/Shows/NextUp",
                query =
                    mapOf(
                        "userId" to userId,
                        "seriesId" to seriesId,
                        "limit" to NEXT_UP_LIMIT.toString(),
                        "enableResumable" to "true",
                        "enableRewatching" to "true",
                        "enableUserData" to "true",
                        "enableTotalRecordCount" to "false",
                    ),
            )
        return json
            .decodeFromString<PlayableItemsResponse>(payload)
            .items
            .firstOrNull()
            ?.toPlayableItem(baseUrl)
    }

    override suspend fun followingEpisodes(
        userId: String,
        seriesId: String,
        itemId: String,
    ): List<PlayableItem> = fetchEpisodes(userId, seriesId, itemId, limit = FOLLOWING_EPISODES_LIMIT)

    override suspend fun seriesEpisodes(
        userId: String,
        seriesId: String,
        itemId: String,
    ): List<PlayableItem> = fetchEpisodes(userId, seriesId, itemId, limit = null)

    private suspend fun fetchEpisodes(
        userId: String,
        seriesId: String,
        itemId: String,
        limit: Int?,
    ): List<PlayableItem> {
        val query =
            buildMap {
                put("userId", userId)
                put("startItemId", itemId)
                limit?.let { put("limit", it.toString()) }
                put("isMissing", "false")
                put("enableImages", "true")
                put("enableUserData", "true")
                put("enableTotalRecordCount", "false")
                put("fields", "Overview,PrimaryImageAspectRatio")
            }
        val payload = client.get(path = "/Shows/$seriesId/Episodes", query = query)
        return json.decodeFromString<PlayableItemsResponse>(payload).items.map { it.toPlayableItem(baseUrl) }
    }

    override suspend fun mediaSegments(itemId: String): List<SegmentDto> {
        val payload =
            client.get(
                path = "/MediaSegments/$itemId",
                query = mapOf("includeSegmentTypes" to "Intro,Recap,Outro"),
            )
        return json.decodeFromString<MediaSegmentsResponse>(payload).items.map { segment ->
            SegmentDto(
                id = segment.id,
                type = segment.type,
                startTicks = segment.startTicks,
                endTicks = segment.endTicks,
            )
        }
    }

    private fun parsePlaybackInfo(payload: String): PlaybackInfoResult {
        val response = json.decodeFromString<PlaybackInfoResponse>(payload)
        return PlaybackInfoResult(
            playSessionId = response.playSessionId,
            errorCode = response.errorCode,
            mediaSources = response.mediaSources.map(MediaSourceResponse::toMediaSource),
            pipelineHandle = response.pipelineHandle,
            pipelineDecision = response.pipelineDecision,
            pipelineAudioStreamIndex = response.pipelineAudioStreamIndex,
            pipelineSubtitleStreamIndex = response.pipelineSubtitleStreamIndex,
            pipelineSourceCount = response.pipelineSourceCount,
            videoDelivery = response.videoDelivery,
            audioDelivery = response.audioDelivery,
            sourceWidth = response.sourceWidth,
            sourceHeight = response.sourceHeight,
        )
    }
}

private fun kotlinx.serialization.json.JsonObjectBuilder.putPlaybackBase(
    userId: String,
    startTimeTicks: Long,
    deviceProfile: JsonObject,
    policy: PlaybackRequestPolicy,
) {
    put("UserId", userId)
    put("DeviceProfile", deviceProfile)
    put("StartTimeTicks", startTimeTicks)
    put("EnableDirectPlay", policy.enableDirectPlay)
    put("EnableDirectStream", policy.enableDirectStream)
    put("EnableTranscoding", policy.enableTranscoding)
    put("AllowVideoStreamCopy", policy.allowVideoStreamCopy)
    put("AllowAudioStreamCopy", policy.allowAudioStreamCopy)
    put("SupportsNativeAudioTrackSelection", true)
}

private fun sessionPayload(
    context: SessionContext,
    snapshot: SessionSnapshot,
): JsonObject =
    buildJsonObject {
        put("ItemId", context.itemId)
        put("MediaSourceId", context.mediaSourceId)
        put("PlaySessionId", context.playSessionId)
        put("PlaybackPipelineId", context.pipelineId)
        put("PlaybackAttemptId", context.attemptId)
        put("PlayMethod", context.playMethod.wireName)
        put("AudioStreamIndex", snapshot.audioStreamIndex)
        put("SubtitleStreamIndex", snapshot.subtitleStreamIndex)
        put("CanSeek", true)
        put("IsPaused", snapshot.isPaused)
        put("IsMuted", false)
        put("PositionTicks", snapshot.positionTicks)
    }
