package app.homeflix.tv.feature.player.session

internal class PlaybackStartGate(
    private val allowAutoStart: () -> Boolean,
) {
    var intent = true
        private set

    var isHeld = false
        private set

    fun hold() {
        isHeld = true
    }

    fun requestPlay(): Boolean {
        intent = true
        return !isHeld
    }

    fun requestPause() {
        intent = false
    }

    fun release(): Boolean {
        if (!isHeld) return false
        isHeld = false
        return intent && allowAutoStart()
    }
}
