package app.homeflix.tv.feature.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource.MediaPeriodId
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import app.homeflix.tv.feature.player.session.timeline
import org.junit.Assert.assertFalse
import org.junit.Test

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackLoadControlTest {
    private val budget = PlaybackBufferBudget(targetBufferBytes = 32 * 1_024 * 1_024)

    @Test
    fun shouldStopLoadingAtByteTargetBelowMinimumBuffer() {
        val belowMinimumUs = 5_000_000L
        withFullByteTarget { control, playerId ->
            assertFalse(control.shouldContinueLoading(parameters(playerId, belowMinimumUs)))
        }
    }

    private fun withFullByteTarget(block: (LoadControl, PlayerId) -> Unit) {
        val control = playbackLoadControl(budget)
        val playerId = PlayerId("buffer-test")
        control.onPrepared(playerId)
        val allocator = control.getAllocator(playerId)
        val allocations =
            buildList {
                while (allocator.totalBytesAllocated < budget.targetBufferBytes) {
                    add(allocator.allocate())
                }
            }
        try {
            block(control, playerId)
        } finally {
            allocations.forEach(allocator::release)
            control.onReleased(playerId)
        }
    }

    private val timeline =
        SinglePeriodTimeline(
            120_000_000L,
            true,
            false,
            false,
            null,
            MediaItem.fromUri("https://server.test/movie.m3u8"),
        )

    private fun parameters(
        playerId: PlayerId,
        bufferedUs: Long,
    ) = LoadControl.Parameters(
        playerId,
        timeline,
        MediaPeriodId(timeline.getUidOfPeriod(0)),
        0,
        bufferedUs,
        1f,
        true,
        true,
        C.TIME_UNSET,
        C.TIME_UNSET,
    )
}
