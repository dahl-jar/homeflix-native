package app.homeflix.tv.feature.player

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackLifecycleTest {
    @Test
    fun shouldPauseOnLeavingForegroundAndRequireExplicitResume() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val owner = PlayerLifecycleOwner()
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            val player = ExoPlayer.Builder(instrumentation.targetContext).build()
            val detach = observePlaybackLifecycle(player, owner.lifecycle)
            try {
                player.play()
                assertTrue(player.playWhenReady)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                assertFalse(player.playWhenReady)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                assertFalse(player.playWhenReady)
                player.play()
                assertTrue(player.playWhenReady)
            } finally {
                detach()
                player.release()
            }
        }
    }

    @Test
    fun shouldBlockLateBackgroundAutoplayUntilGuardIsDetached() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val owner = PlayerLifecycleOwner()
            owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            val player = ExoPlayer.Builder(instrumentation.targetContext).build()
            val detach = observePlaybackLifecycle(player, owner.lifecycle)
            try {
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                player.play()
                assertFalse(player.playWhenReady)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                assertFalse(player.playWhenReady)
                owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                detach()
                player.play()
                assertTrue(player.playWhenReady)
            } finally {
                detach()
                player.release()
            }
        }
    }
}

private class PlayerLifecycleOwner : LifecycleOwner {
    override val lifecycle = LifecycleRegistry(this)
}
