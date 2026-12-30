package app.homeflix.tv.feature.player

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
