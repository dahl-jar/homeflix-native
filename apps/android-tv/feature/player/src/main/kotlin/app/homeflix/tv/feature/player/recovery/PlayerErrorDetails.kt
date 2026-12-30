package app.homeflix.tv.feature.player.recovery

import androidx.media3.common.Format
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val ERROR_MESSAGE_LIMIT = 512
private const val MAX_CAUSE_DEPTH = 8
private const val MAX_CAUSE_NAME_LENGTH = 48
private val IO_REASONS =
    mapOf(
        "connection reset" to "connection_reset",
        "broken pipe" to "broken_pipe",
        "connection refused" to "connection_refused",
        "network is unreachable" to "network_unreachable",
        "connection abort" to "connection_aborted",
        "unexpected end of stream" to "unexpected_end_of_stream",
        "socket closed" to "socket_closed",
        "timed out" to "timed_out",
    )

data class PlayerErrorDetails(
    val reason: String,
    val telemetry: Map<String, Any?> = emptyMap(),
)

internal data class PlayerErrorSnapshot(
    val reason: String,
    val errorType: String,
    val errorCode: Int,
    val rendererName: String? = null,
    val rendererIndex: Int? = null,
    val formatSupport: Int? = null,
    val mimeType: String? = null,
    val codecs: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val frameRate: Float? = null,
    val color: String? = null,
    val decoderName: String? = null,
    val decoderDiagnostic: String? = null,
    val decoderErrorCode: Int? = null,
    val sourceError: Map<String, Any> = emptyMap(),
)

@androidx.annotation.OptIn(UnstableApi::class)
fun playerErrorDetails(error: PlaybackException): PlayerErrorDetails {
    val exoError = error as? ExoPlaybackException
    val decoderError = exoError?.rendererFailure() as? MediaCodecDecoderException
    val format = exoError?.rendererFormat
    return playerErrorDetails(
        PlayerErrorSnapshot(
            reason = error.errorCodeName,
            errorType =
                when {
                    decoderError != null -> "media_codec_decoder"
                    exoError?.type == ExoPlaybackException.TYPE_SOURCE -> "source"
                    exoError?.type == ExoPlaybackException.TYPE_RENDERER -> "renderer"
                    else -> "playback"
                },
            errorCode = error.errorCode,
            sourceError = sourceErrorDetails(error.cause),
            rendererName = exoError?.rendererName,
            rendererIndex = exoError?.rendererIndex,
            formatSupport = exoError?.rendererFormatSupport,
            mimeType = format?.sampleMimeType,
            codecs = format?.codecs,
            width = format?.width?.takeIf { it != Format.NO_VALUE },
            height = format?.height?.takeIf { it != Format.NO_VALUE },
            frameRate = format?.frameRate?.takeIf { it != Format.NO_VALUE.toFloat() },
            color = format?.colorInfo?.toLogString(),
            decoderName = decoderError?.codecInfo?.name,
            decoderDiagnostic = decoderError?.diagnosticInfo,
            decoderErrorCode = decoderError?.errorCode?.takeIf { it != 0 },
        ),
    )
}

internal fun playerErrorDetails(snapshot: PlayerErrorSnapshot): PlayerErrorDetails {
    val message = diagnosticMessage(snapshot)
    return PlayerErrorDetails(
        reason = snapshot.reason,
        telemetry =
            buildMap {
                put("errorType", snapshot.errorType)
                put("errorCode", snapshot.errorCode)
                put("errorName", snapshot.reason)
                put("errorMessage", message)
                putAll(snapshot.sourceError)
                snapshot.width?.let { put("videoWidth", it) }
                snapshot.height?.let { put("videoHeight", it) }
            },
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun ExoPlaybackException.rendererFailure(): Exception? =
    if (type == ExoPlaybackException.TYPE_RENDERER) rendererException else null

private fun diagnosticMessage(snapshot: PlayerErrorSnapshot): String =
    buildList {
        snapshot.sourceError.forEach { (key, value) -> add("$key=$value") }
        snapshot.rendererName?.let { add("renderer=$it") }
        snapshot.rendererIndex?.let { add("rendererIndex=$it") }
        snapshot.formatSupport?.let { add("formatSupport=$it") }
        snapshot.mimeType?.let { add("mime=$it") }
        snapshot.codecs?.let { add("codecs=$it") }
        addFormatDimensions(snapshot.width, snapshot.height)
        snapshot.frameRate?.let { add("frameRate=$it") }
        snapshot.color?.let { add("color=$it") }
        snapshot.decoderName?.let { add("decoder=$it") }
        snapshot.decoderDiagnostic?.let { add("diagnostic=$it") }
        snapshot.decoderErrorCode?.let { add("codecError=$it") }
    }.joinToString(separator = "; ").take(ERROR_MESSAGE_LIMIT)

private fun MutableList<String>.addFormatDimensions(
    width: Int?,
    height: Int?,
) {
    if (width != null || height != null) add("size=${width ?: "?"}x${height ?: "?"}")
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun sourceErrorDetails(cause: Throwable?): Map<String, Any> {
    val causes = generateSequence(cause) { it.cause }.take(MAX_CAUSE_DEPTH).toList()
    val http = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    return buildMap {
        put("sourceCause", sourceCategory(causes))
        if (http != null) put("httpStatus", http.responseCode)
        val transport = causes.filterIsInstance<HttpDataSource.HttpDataSourceException>().firstOrNull()
        if (transport != null) {
            put("ioOperation", httpOperation(transport.type))
            put("requestPosition", transport.dataSpec.position)
            put("requestLength", transport.dataSpec.length)
        }
        safeIoReason(causes)?.let { put("ioReason", it) }
        if (causes.isNotEmpty()) put("causeTypes", causes.joinToString(">", transform = ::sourceCauseName))
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun sourceCategory(causes: List<Throwable>): String =
    when {
        causes.any { it is HttpDataSource.InvalidResponseCodeException } -> "http"
        causes.any { it is EOFException } -> "end_of_input"
        causes.any { it is ParserException } -> "parser"
        causes.any { it is SocketTimeoutException } -> "network_timeout"
        causes.any { it is UnknownHostException } -> "dns"
        causes.any { it is SSLException } -> "tls"
        causes.any { it is SocketException } -> "socket"
        causes.any { it is IOException } -> "io"
        else -> "unknown"
    }

private fun safeIoReason(causes: List<Throwable>): String? {
    for (cause in causes) {
        if (cause !is IOException) continue
        val message = cause.message.orEmpty()
        val reason = IO_REASONS.entries.firstOrNull { message.contains(it.key, ignoreCase = true) }
        if (reason != null) return reason.value
    }
    return null
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun sourceCauseName(cause: Throwable): String =
    when (cause) {
        is HttpDataSource.InvalidResponseCodeException -> "InvalidResponseCodeException"
        is HttpDataSource.HttpDataSourceException -> "HttpDataSourceException"
        else -> cause.javaClass.simpleName.take(MAX_CAUSE_NAME_LENGTH)
    }

@androidx.annotation.OptIn(UnstableApi::class)
private fun httpOperation(type: Int): String =
    when (type) {
        HttpDataSource.HttpDataSourceException.TYPE_OPEN -> "open"
        HttpDataSource.HttpDataSourceException.TYPE_READ -> "read"
        HttpDataSource.HttpDataSourceException.TYPE_CLOSE -> "close"
        else -> "unknown"
    }
