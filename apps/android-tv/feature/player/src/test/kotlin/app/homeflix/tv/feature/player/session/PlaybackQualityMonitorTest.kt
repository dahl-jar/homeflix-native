package app.homeflix.tv.feature.player.session

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import app.homeflix.tv.feature.player.controls.Timeline
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlaybackQualityMonitorTest {
    private val eventTime = AnalyticsListener.EventTime(0, Timeline.EMPTY, 0, null, 0, Timeline.EMPTY, 0, null, 0, 0)

    @Test
    fun `should include live decoder totals before batched callbacks arrive`() {
        val monitor = PlaybackQualityMonitor()
        val counters =
            DecoderCounters().apply {
                droppedBufferCount = 1
                renderedOutputBufferCount = 240
                skippedOutputBufferCount = 2
            }

        assertEquals(
            "droppedFrames=0 audioUnderruns=0 internalCorrections=0 processingOffsetUs=0 processingFrames=0 " +
                "decoderDroppedTotal=1 decoderRenderedTotal=240 decoderSkippedTotal=2",
            monitor.takeSample(counters),
        )
    }

    @Test
    fun `should aggregate media callbacks and reset each sample`() {
        val monitor = PlaybackQualityMonitor()
        monitor.onDroppedVideoFrames(eventTime, 2, 100)
        monitor.onDroppedVideoFrames(eventTime, 3, 200)
        monitor.onAudioUnderrun(eventTime, 1024, 30, 40)
        monitor.onVideoFrameProcessingOffset(eventTime, -6000, 3)
        monitor.onVideoFrameProcessingOffset(eventTime, 1000, 2)

        assertEquals(
            "droppedFrames=5 audioUnderruns=1 internalCorrections=0 processingOffsetUs=-5000 processingFrames=5",
            monitor.takeSample(),
        )
        assertEquals(
            "droppedFrames=0 audioUnderruns=0 internalCorrections=0 processingOffsetUs=0 processingFrames=0",
            monitor.takeSample(),
        )
    }

    @Test
    fun `should count internal corrections`() {
        val monitor = PlaybackQualityMonitor()
        val position = Player.PositionInfo(null, 0, null, null, 0, 0, 0, C.INDEX_UNSET, C.INDEX_UNSET)
        monitor.onPositionDiscontinuity(eventTime, position, position, Player.DISCONTINUITY_REASON_INTERNAL)

        assertEquals(
            "droppedFrames=0 audioUnderruns=0 internalCorrections=1 processingOffsetUs=0 processingFrames=0",
            monitor.takeSample(),
        )
    }

    @Test
    fun `should exclude user seeks`() {
        val monitor = PlaybackQualityMonitor()
        val position = Player.PositionInfo(null, 0, null, null, 0, 0, 0, C.INDEX_UNSET, C.INDEX_UNSET)

        monitor.onPositionDiscontinuity(eventTime, position, position, Player.DISCONTINUITY_REASON_SEEK)

        assertEquals(
            "droppedFrames=0 audioUnderruns=0 internalCorrections=0 processingOffsetUs=0 processingFrames=0",
            monitor.takeSample(),
        )
    }
}
