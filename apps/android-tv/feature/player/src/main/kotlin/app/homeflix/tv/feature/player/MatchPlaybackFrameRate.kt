package app.homeflix.tv.feature.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener

@Composable
@androidx.annotation.OptIn(UnstableApi::class)
internal fun MatchPlaybackFrameRate(player: ExoPlayer) {
    val view = LocalView.current
    DisposableEffect(player, view) {
        val activity = view.context.playbackActivity()
        val display = view.display
        val window = activity?.window
        if (window == null || display == null || !allowsDisplayModeSwitch(view.context)) {
            return@DisposableEffect onDispose {}
        }
        val controller =
            PlaybackDisplayModeController(
                window.attributes.preferredDisplayModeId,
                display.mode.toOption(),
                display.supportedModes.map { it.toOption() },
            ) { modeId ->
                window.attributes = window.attributes.apply { preferredDisplayModeId = modeId }
            }
        val listener =
            object : AnalyticsListener {
                override fun onVideoInputFormatChanged(
                    eventTime: AnalyticsListener.EventTime,
                    format: Format,
                    decoderReuseEvaluation: DecoderReuseEvaluation?,
                ) {
                    controller.match(format.frameRate)
                }

                override fun onPlaybackStateChanged(
                    eventTime: AnalyticsListener.EventTime,
                    state: Int,
                ) {
                    if (state == Player.STATE_ENDED) controller.restore()
                }
            }
        player.addAnalyticsListener(listener)
        player.videoFormat?.let { controller.match(it.frameRate) }
        onDispose {
            player.removeAnalyticsListener(listener)
            controller.restore()
        }
    }
}

private fun allowsDisplayModeSwitch(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        context.getSystemService(DisplayManager::class.java)?.matchContentFrameRateUserPreference ==
        DisplayManager.MATCH_CONTENT_FRAMERATE_ALWAYS

private fun Context.playbackActivity(): Activity? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

private fun Display.Mode.toOption(): DisplayModeOption =
    DisplayModeOption(
        modeId,
        physicalWidth,
        physicalHeight,
        refreshRate,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) alternativeRefreshRates.toList() else emptyList(),
    )
