package app.homeflix.tv.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player

@Composable
internal fun PausePlaybackInBackground(player: Player) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(player, lifecycle) {
        val detach = observePlaybackLifecycle(player, lifecycle)
        onDispose { detach() }
    }
}

internal fun observePlaybackLifecycle(
    player: Player,
    lifecycle: Lifecycle,
): () -> Unit {
    fun pauseIfBackground() {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.pause()
    }
    val observer = LifecycleEventObserver { _, _ -> pauseIfBackground() }
    val listener =
        object : Player.Listener {
            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int,
            ) {
                if (playWhenReady) pauseIfBackground()
            }
        }
    lifecycle.addObserver(observer)
    player.addListener(listener)
    pauseIfBackground()
    return {
        lifecycle.removeObserver(observer)
        player.removeListener(listener)
    }
}
