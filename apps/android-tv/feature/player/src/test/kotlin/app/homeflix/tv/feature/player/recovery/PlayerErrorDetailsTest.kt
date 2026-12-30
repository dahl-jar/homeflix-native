package app.homeflix.tv.feature.player.recovery

import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import java.io.EOFException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class PlayerErrorDetailsTest {
    @ParameterizedTest
    @CsvSource(
        "Connection reset,connection_reset",
        "Broken pipe,broken_pipe",
        "Connection refused,connection_refused",
        "Network is unreachable,network_unreachable",
    )
    fun `should log safe socket diagnostics`(
        message: String,
        reason: String,
    ) {
        val cause = IOException("https://private.test?token=secret", SocketException(message))
        val details =
            playerErrorDetails(
                PlayerErrorSnapshot(
                    reason = "ERROR_CODE_IO_UNSPECIFIED",
                    errorType = "source",
                    errorCode = 2000,
                    sourceError = sourceErrorDetails(cause),
                ),
            )
        val logged = details.telemetry.getValue("errorMessage").toString()

        assertTrue(logged.contains("sourceCause=socket"))
        assertTrue(logged.contains("ioReason=$reason"))
        assertTrue(logged.contains("causeTypes=IOException>SocketException"))
        assertFalse(logged.contains("private.test"))
        assertFalse(logged.contains("secret"))
        assertFalse(logged.contains(message))
        assertEquals("socket", details.telemetry["sourceCause"])
        assertEquals(reason, details.telemetry["ioReason"])
    }

    @Test
    fun `should bound cyclic cause chains`() {
        val first = IOException("private one")
        val second = IOException("private two", first)
        first.initCause(second)

        val fields = sourceErrorDetails(first)
        val types = fields.getValue("causeTypes").toString().split('>')
        assertEquals(8, types.size)
        assertFalse(fields.toString().contains("private"))
    }

    @Test
    fun `should truncate oversized diagnostics`() {
        val snapshot =
            PlayerErrorSnapshot("IO", "source", 2000, decoderDiagnostic = "x".repeat(600))

        val details = playerErrorDetails(snapshot)

        assertEquals("diagnostic=" + "x".repeat(501), details.telemetry["errorMessage"])
    }

    @Test
    fun `should identify nested end of input`() {
        val cause = IOException("https://server.test/private?token=secret", EOFException("private source"))

        val details = sourceErrorDetails(cause)

        assertEquals("end_of_input", details["sourceCause"])
        assertEquals("IOException>EOFException", details["causeTypes"])
        assertFalse(details.toString().contains("secret"))
        assertFalse(details.toString().contains("private"))
    }

    @ParameterizedTest
    @MethodSource("sourceFailures")
    fun `should classify source failure`(
        cause: Throwable,
        category: String,
        causeType: String,
    ) {
        val details = sourceErrorDetails(cause)

        assertEquals(category, details["sourceCause"])
        assertEquals(causeType, details["causeTypes"])
        assertFalse(details.toString().contains("private source"))
    }

    @Test
    fun `should omit cause chain when absent`() {
        val details = sourceErrorDetails(null)

        assertEquals(mapOf("sourceCause" to "unknown"), details)
    }

    @Test
    fun `should expose renderer diagnostics`() {
        val details =
            playerErrorDetails(
                PlayerErrorSnapshot(
                    reason = "ERROR_CODE_DECODING_FAILED",
                    errorType = "MediaCodecDecoderException",
                    errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
                    rendererName = "MediaCodecVideoRenderer",
                    rendererIndex = 0,
                    formatSupport = 3,
                    mimeType = "video/hevc",
                    codecs = "hvc1.2.4.L153.B0",
                    width = 1920,
                    height = 1080,
                    decoderName = "c2.android.hevc.decoder",
                    decoderDiagnostic = "android.media.MediaCodec.error_neg_2147483648",
                    decoderErrorCode = -2_147_483_648,
                ),
            )

        assertEquals("ERROR_CODE_DECODING_FAILED", details.reason)
        assertEquals("MediaCodecDecoderException", details.telemetry["errorType"])
        assertEquals(PlaybackException.ERROR_CODE_DECODING_FAILED, details.telemetry["errorCode"])
        assertEquals("ERROR_CODE_DECODING_FAILED", details.telemetry["errorName"])
        assertEquals(1920, details.telemetry["videoWidth"])
        assertEquals(1080, details.telemetry["videoHeight"])
        val message = details.telemetry.getValue("errorMessage").toString()
        assertTrue(message.contains("renderer=MediaCodecVideoRenderer"))
        assertTrue(message.contains("rendererIndex=0"))
        assertTrue(message.contains("formatSupport=3"))
        assertTrue(message.contains("mime=video/hevc"))
        assertTrue(message.contains("codecs=hvc1.2.4.L153.B0"))
        assertTrue(message.contains("size=1920x1080"))
        assertTrue(message.contains("decoder=c2.android.hevc.decoder"))
        assertTrue(message.contains("diagnostic=android.media.MediaCodec.error_neg_2147483648"))
        assertTrue(message.contains("codecError=-2147483648"))
    }

    companion object {
        @JvmStatic
        fun sourceFailures(): List<Arguments> =
            listOf(
                Arguments.of(
                    ParserException.createForMalformedContainer("https://example.test/private source", null),
                    "parser",
                    "ParserException",
                ),
                Arguments.of(IOException("private source"), "io", "IOException"),
                Arguments.of(SocketTimeoutException("private source"), "network_timeout", "SocketTimeoutException"),
                Arguments.of(UnknownHostException("private source"), "dns", "UnknownHostException"),
                Arguments.of(SSLException("private source"), "tls", "SSLException"),
                Arguments.of(IllegalStateException("private source"), "unknown", "IllegalStateException"),
            )
    }
}
