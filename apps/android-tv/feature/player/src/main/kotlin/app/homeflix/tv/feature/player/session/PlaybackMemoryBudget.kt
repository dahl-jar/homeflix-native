package app.homeflix.tv.feature.player.session

object PlaybackMemoryBudget {
    const val TARGET_BUFFER_HEAP_DIVISOR = 6L
    const val MINIMUM_TARGET_BUFFER_BYTES = 16L * 1_024 * 1_024
    const val MAXIMUM_TARGET_BUFFER_BYTES = 128L * 1_024 * 1_024
    const val MINIMUM_BUFFER_MS = 15_000
    const val MAXIMUM_BUFFER_MS = 30_000
    const val BUFFER_FOR_PLAYBACK_MS = 1_500
    const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 3_000
}
