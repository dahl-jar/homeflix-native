package app.homeflix.tv.feature.player.recovery

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.mediacodec.MediaCodecDecoderException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerErrorAdapterTest {
    @Test
    fun `should map generic playback failure`() {
        val error = PlaybackException("private", null, PlaybackException.ERROR_CODE_UNSPECIFIED)

        val details = playerErrorDetails(error)

        assertEquals("playback", details.telemetry["errorType"])
        assertEquals("ERROR_CODE_UNSPECIFIED", details.reason)
        assertFalse(details.telemetry.toString().contains("private"))
        assertFalse(details.telemetry.containsKey("videoWidth"))
    }

    @Test
    fun `should map source failure`() {
        val error =
            ExoPlaybackException.createForSource(IOException("private"), PlaybackException.ERROR_CODE_IO_UNSPECIFIED)

        val details = playerErrorDetails(error)

        assertEquals("source", details.telemetry["errorType"])
        assertEquals("io", details.telemetry["sourceCause"])
        assertEquals(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, details.telemetry["errorCode"])
        assertFalse(details.telemetry.toString().contains("private"))
    }

    @Test
    fun `should map renderer format`() {
        val format =
            Format
                .Builder()
                .setSampleMimeType("video/hevc")
                .setWidth(1920)
                .setHeight(1080)
                .setFrameRate(24f)
                .build()
        val error = rendererFailure(IllegalStateException("private"), format)

        val details = playerErrorDetails(error)

        assertEquals("renderer", details.telemetry["errorType"])
        assertEquals(1920, details.telemetry["videoWidth"])
        assertEquals(1080, details.telemetry["videoHeight"])
        val message = details.telemetry.getValue("errorMessage").toString()
        assertTrue(message.contains("frameRate=24.0"))
        assertFalse(details.telemetry.toString().contains("private"))
    }

    @Test
    fun `should omit unknown dimensions`() {
        val error = rendererFailure(IllegalStateException("private"), Format.Builder().build())

        val details = playerErrorDetails(error)

        assertFalse(details.telemetry.containsKey("videoWidth"))
        assertFalse(details.telemetry.containsKey("videoHeight"))
        val message = details.telemetry.getValue("errorMessage").toString()
        assertFalse(message.contains("frameRate="))
    }

    @Test
    fun `should classify decoder failure`() {
        val cause = MediaCodecDecoderException(IllegalStateException("private"), null)
        val error = rendererFailure(cause, null)

        val details = playerErrorDetails(error)

        assertEquals("media_codec_decoder", details.telemetry["errorType"])
        assertFalse(details.telemetry.toString().contains("private"))
        val message = details.telemetry.getValue("errorMessage").toString()
        assertFalse(message.contains("codecError="))
    }

    private fun rendererFailure(
        cause: Exception,
        format: Format?,
    ): ExoPlaybackException =
        ExoPlaybackException.createForRenderer(
            cause,
            "video",
            1,
            format,
            C.FORMAT_HANDLED,
            null,
            false,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
        )
}
