package app.homeflix.tv.feature.player.controls

import app.homeflix.tv.feature.player.PlayableItem

private const val COUNTDOWN_SECONDS = 10

fun selectFollowingEpisode(
    items: List<PlayableItem>,
    currentItemId: String,
): PlayableItem? {
    val currentIndex = items.indexOfFirst { it.id == currentItemId }
    if (currentIndex < 0) return null
    return items
        .drop(currentIndex + 1)
        .firstOrNull { it.type == "Episode" && !it.isMissing }
}

data class NextEpisodeView(
    val active: Boolean,
    val remainingSeconds: Int,
    val nextEpisode: PlayableItem?,
    val totalSeconds: Int = COUNTDOWN_SECONDS,
)

class NextEpisodeCountdown(
    private val itemId: String,
    private val nextEpisode: PlayableItem?,
    private val onAdvance: (PlayableItem) -> Unit,
) {
    private var countdownKey: String? = null
    private var remaining = COUNTDOWN_SECONDS
    private var cancelled = false
    private var advancedKey: String? = null

    fun update(
        activeSegmentOutroId: String?,
        ended: Boolean,
        nearEnd: Boolean,
    ): NextEpisodeView {
        val key =
            when {
                nextEpisode == null -> null
                ended -> "$itemId:ended"
                activeSegmentOutroId != null -> "$itemId:$activeSegmentOutroId"
                nearEnd -> "$itemId:near-end"
                else -> null
            }
        val interruptedKey = runningKeyInterruptedBy(key, ended)
        if (interruptedKey != null) {
            remaining = 0
            advanceOnce(interruptedKey)
            return view()
        }
        if (key != countdownKey) {
            countdownKey = key
            remaining = COUNTDOWN_SECONDS
            cancelled = false
        }
        return view()
    }

    fun tick(): NextEpisodeView {
        val key = countdownKey
        if (key == null || cancelled) return view()
        if (remaining > 0) remaining -= 1
        if (remaining == 0) advanceOnce(key)
        return view()
    }

    fun cancel() {
        if (countdownKey != null) cancelled = true
    }

    fun playNext() {
        advanceOnce(countdownKey ?: itemId)
    }

    private fun runningKeyInterruptedBy(
        key: String?,
        ended: Boolean,
    ): String? {
        val runningKey = countdownKey ?: return null
        val running = !cancelled && key != runningKey
        return if (ended && running) runningKey else null
    }

    private fun advanceOnce(key: String) {
        val episode = nextEpisode ?: return
        if (advancedKey == key) return
        advancedKey = key
        onAdvance(episode)
    }

    private fun view(): NextEpisodeView =
        NextEpisodeView(
            active = countdownKey != null && !cancelled,
            remainingSeconds = remaining,
            nextEpisode = nextEpisode,
        )
}
