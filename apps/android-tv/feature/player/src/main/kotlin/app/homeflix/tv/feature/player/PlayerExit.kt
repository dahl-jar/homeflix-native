package app.homeflix.tv.feature.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class PlayerExit(
    private val scope: CoroutineScope,
    private val stop: suspend () -> Unit,
) {
    private var leaving = false

    fun leave(navigate: () -> Unit) {
        if (leaving) return
        leaving = true
        scope.launch {
            stop()
            navigate()
        }
    }
}
