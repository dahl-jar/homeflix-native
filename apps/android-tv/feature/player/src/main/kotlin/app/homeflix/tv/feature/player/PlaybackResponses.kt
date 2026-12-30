package app.homeflix.tv.feature.player

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class PlaybackInfoResponse(
    @SerialName("PlaySessionId") val playSessionId: String? = null,
    @SerialName("ErrorCode") val errorCode: String? = null,
    @SerialName("MediaSources") val mediaSources: List<MediaSourceResponse> = emptyList(),
    @SerialName("PlaybackPipelineHandle") val pipelineHandle: String? = null,
    @SerialName("PlaybackPipelineDecision") val pipelineDecision: String? = null,
    @SerialName("PlaybackPipelineAudioStreamIndex") val pipelineAudioStreamIndex: Int? = null,
    @SerialName("PlaybackPipelineSubtitleStreamIndex") val pipelineSubtitleStreamIndex: Int? = null,
    @SerialName("PlaybackPipelineSourceCount") val pipelineSourceCount: Int? = null,
    @SerialName("PlaybackPipelineVideoDelivery") val videoDelivery: String? = null,
    @SerialName("PlaybackPipelineAudioDelivery") val audioDelivery: String? = null,
    @SerialName("PlaybackPipelineSourceWidth") val sourceWidth: Int? = null,
    @SerialName("PlaybackPipelineSourceHeight") val sourceHeight: Int? = null,
)

@Serializable
internal data class MediaSourceResponse(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean = false,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("TranscodingSubProtocol") val transcodingSubProtocol: String? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStreamResponse> = emptyList(),
    @SerialName("IsRemote") val isRemote: Boolean? = null,
    @SerialName("Container") val container: String? = null,
) {
    fun toMediaSource(): MediaSourceDto =
        MediaSourceDto(
            id = id,
            name = name,
            supportsDirectPlay = supportsDirectPlay,
            supportsDirectStream = supportsDirectStream,
            supportsTranscoding = supportsTranscoding,
            transcodingUrl = transcodingUrl,
            transcodingSubProtocol = transcodingSubProtocol,
            isRemote = isRemote,
            container = container,
            mediaStreams =
                mediaStreams.map { stream ->
                    MediaStreamDto(
                        index = stream.index,
                        type = stream.type,
                        language = stream.language,
                        displayTitle = stream.displayTitle,
                        title = stream.title,
                        channels = stream.channels,
                        isForced = stream.isForced,
                        isHearingImpaired = stream.isHearingImpaired,
                        isExternal = stream.isExternal,
                        codec = stream.codec,
                    )
                },
        )
}

@Serializable
internal data class MediaStreamResponse(
    @SerialName("Index") val index: Int = -1,
    @SerialName("Type") val type: String = "",
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("IsForced") val isForced: Boolean = false,
    @SerialName("IsHearingImpaired") val isHearingImpaired: Boolean = false,
    @SerialName("IsExternal") val isExternal: Boolean? = null,
    @SerialName("Codec") val codec: String? = null,
)

@Serializable
internal data class PipelineProgressResponse(
    @SerialName("Events") val events: List<PipelineProgressEventResponse> = emptyList(),
)

@Serializable
internal data class PipelineProgressEventResponse(
    @SerialName("Sequence") val sequence: Long = 0,
    @SerialName("StageId") val stageId: String? = null,
    @SerialName("Label") val label: String? = null,
    @SerialName("Order") val order: Int? = null,
    @SerialName("Status") val status: String? = null,
    @SerialName("SourceAttempt") val sourceAttempt: Int? = null,
    @SerialName("SourceCount") val sourceCount: Int? = null,
    @SerialName("Reason") val reason: String? = null,
)

@Serializable
internal data class MediaSegmentsResponse(
    @SerialName("Items") val items: List<MediaSegmentResponse> = emptyList(),
)

@Serializable
internal data class MediaSegmentResponse(
    @SerialName("Id") val id: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("StartTicks") val startTicks: Long? = null,
    @SerialName("EndTicks") val endTicks: Long? = null,
)
