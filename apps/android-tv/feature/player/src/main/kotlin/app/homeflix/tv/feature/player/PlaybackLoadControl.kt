package app.homeflix.tv.feature.player

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import app.homeflix.tv.feature.player.session.PlaybackMemoryBudget

@androidx.annotation.OptIn(UnstableApi::class)
internal fun playbackLoadControl(budget: PlaybackBufferBudget): DefaultLoadControl =
    DefaultLoadControl
        .Builder()
        .setBufferDurationsMs(
            PlaybackMemoryBudget.MINIMUM_BUFFER_MS,
            PlaybackMemoryBudget.MAXIMUM_BUFFER_MS,
            PlaybackMemoryBudget.BUFFER_FOR_PLAYBACK_MS,
            PlaybackMemoryBudget.BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
        ).setTargetBufferBytes(budget.targetBufferBytes)
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()

data class PlaybackBufferBudget(
    val targetBufferBytes: Int,
)

fun playbackBufferBudget(heapMaxBytes: Long): PlaybackBufferBudget {
    val share = heapMaxBytes / PlaybackMemoryBudget.TARGET_BUFFER_HEAP_DIVISOR
    val bounded =
        share.coerceIn(
            PlaybackMemoryBudget.MINIMUM_TARGET_BUFFER_BYTES,
            PlaybackMemoryBudget.MAXIMUM_TARGET_BUFFER_BYTES,
        )
    return PlaybackBufferBudget(targetBufferBytes = bounded.toInt())
}
