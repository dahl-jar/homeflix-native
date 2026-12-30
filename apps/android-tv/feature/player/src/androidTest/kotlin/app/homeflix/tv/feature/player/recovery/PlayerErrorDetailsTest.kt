package app.homeflix.tv.feature.player.recovery

import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class PlayerErrorDetailsTest {
    private val address = "https://example.test/private"
    private val request =
        DataSpec
            .Builder()
            .setUri(address)
            .setPosition(12)
            .setLength(34)
            .build()

    @Test
    fun shouldReportStatusWithoutAddressOnOpen() {
        val cause = InvalidResponseCodeException(403, address, null, emptyMap(), request, byteArrayOf())

        val fields = sourceErrorDetails(cause)

        assertEquals("http", fields["sourceCause"])
        assertEquals(403, fields["httpStatus"])
        assertEquals("open", fields["ioOperation"])
        assertFalse(fields.toString().contains("example.test"))
    }

    @Test
    fun shouldReportReadRangeWithoutAddress() {
        val cause =
            HttpDataSourceException(
                address,
                request,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSourceException.TYPE_READ,
            )

        val fields = sourceErrorDetails(cause)

        assertEquals("read", fields["ioOperation"])
        assertEquals(12L, fields["requestPosition"])
        assertEquals(34L, fields["requestLength"])
        assertFalse(fields.toString().contains("example.test"))
    }
}
