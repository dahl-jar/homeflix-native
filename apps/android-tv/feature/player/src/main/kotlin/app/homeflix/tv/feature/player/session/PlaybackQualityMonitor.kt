package app.homeflix.tv.feature.player.session

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.analytics.AnalyticsListener

@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackQualityMonitor : AnalyticsListener {
    private var droppedFrames = 0L
    private var audioUnderruns = 0L
    private var internalCorrections = 0L
    private var processingOffsetUs = 0L
    private var processingFrames = 0L

    override fun onDroppedVideoFrames(
        eventTime: AnalyticsListener.EventTime,
        droppedFrames: Int,
        elapsedMs: Long,
    ) {
        this.droppedFrames += droppedFrames
    }

    override fun onAudioUnderrun(
        eventTime: AnalyticsListener.EventTime,
        bufferSize: Int,
        bufferSizeMs: Long,
        elapsedSinceLastFeedMs: Long,
    ) {
        audioUnderruns += 1
    }

    override fun onVideoFrameProcessingOffset(
        eventTime: AnalyticsListener.EventTime,
        totalProcessingOffsetUs: Long,
        frameCount: Int,
    ) {
        processingOffsetUs += totalProcessingOffsetUs
        processingFrames += frameCount
    }

    override fun onPositionDiscontinuity(
        eventTime: AnalyticsListener.EventTime,
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_INTERNAL) internalCorrections += 1
    }

    fun takeSample(counters: DecoderCounters? = null): String {
        val summary =
            "droppedFrames=$droppedFrames audioUnderruns=$audioUnderruns internalCorrections=$internalCorrections " +
                "processingOffsetUs=$processingOffsetUs processingFrames=$processingFrames"
        droppedFrames = 0
        audioUnderruns = 0
        internalCorrections = 0
        processingOffsetUs = 0
        processingFrames = 0
        if (counters == null) return summary
        counters.ensureUpdated()
        return summary +
            " decoderDroppedTotal=${counters.droppedBufferCount}" +
            " decoderRenderedTotal=${counters.renderedOutputBufferCount}" +
            " decoderSkippedTotal=${counters.skippedOutputBufferCount}"
    }
}
