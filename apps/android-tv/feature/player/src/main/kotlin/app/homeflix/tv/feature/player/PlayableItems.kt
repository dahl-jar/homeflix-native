package app.homeflix.tv.feature.player

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

private const val BACKDROP_MAX_WIDTH = 1280
private const val EPISODE_STILL_MAX_WIDTH = 400
private const val IMAGE_QUALITY = 90

@Serializable
internal data class PlayableItemsResponse(
    @SerialName("Items") val items: List<PlayableItemDto> = emptyList(),
)

@Serializable
internal data class PlayableItemDto(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IsMissing") val isMissing: Boolean = false,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("UserData") val userData: PlayableUserDataDto? = null,
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropImageTags: List<String> = emptyList(),
) {
    fun toPlayableItem(baseUrl: String): PlayableItem =
        PlayableItem(
            id = id,
            name = name,
            type = type,
            seriesId = seriesId,
            seriesName = seriesName,
            indexNumber = indexNumber,
            parentIndexNumber = parentIndexNumber,
            isMissing = isMissing,
            resumePositionTicks = userData?.playbackPositionTicks ?: 0,
            backdropUrl = backdropUrl(baseUrl),
            overview = overview,
            runTimeTicks = runTimeTicks,
            primaryImageUrl = primaryImageUrl(baseUrl),
        )

    private fun primaryImageUrl(baseUrl: String): String? {
        val tag = imageTags["Primary"] ?: return null
        val normalizedBaseUrl = baseUrl.trimEnd('/')
        return "$normalizedBaseUrl/Items/$id/Images/Primary?tag=$tag" +
            "&maxWidth=$EPISODE_STILL_MAX_WIDTH&quality=$IMAGE_QUALITY"
    }

    private fun backdropUrl(baseUrl: String): String? {
        val normalizedBaseUrl = baseUrl.trimEnd('/')
        val ownBackdrop = backdropImageTags.firstOrNull()
        val parentTag = parentBackdropImageTags.firstOrNull()
        val parentId = parentBackdropItemId
        return when {
            ownBackdrop != null -> backdropImageUrl(normalizedBaseUrl, id, ownBackdrop)
            parentTag != null && parentId != null -> backdropImageUrl(normalizedBaseUrl, parentId, parentTag)
            else -> null
        }
    }
}

@Serializable
internal data class PlayableUserDataDto(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long = 0,
)

private fun backdropImageUrl(
    baseUrl: String,
    itemId: String,
    tag: String,
): String = "$baseUrl/Items/$itemId/Images/Backdrop/0?tag=$tag&maxWidth=$BACKDROP_MAX_WIDTH&quality=$IMAGE_QUALITY"
