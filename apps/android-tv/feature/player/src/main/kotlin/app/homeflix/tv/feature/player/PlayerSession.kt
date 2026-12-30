package app.homeflix.tv.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.homeflix.tv.feature.player.display.probeTvMediaCapabilities
import app.homeflix.tv.feature.player.display.tvDeviceProfile
import app.homeflix.tv.feature.player.session.PipelineProgressWatcher
import app.homeflix.tv.feature.player.session.PlaybackNegotiator
import app.homeflix.tv.feature.player.session.PlaybackRuntime
import app.homeflix.tv.feature.player.session.PlaybackRuntimeDependencies
import app.homeflix.tv.feature.player.session.PlaybackRuntimeMonitoring
import app.homeflix.tv.feature.player.session.PlaybackSessionReporter
import app.homeflix.tv.feature.player.session.PlaybackStartRequest
import app.homeflix.tv.feature.player.session.PlaybackTelemetry
import app.homeflix.tv.feature.player.session.capturePlaybackMemoryUsage
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext

internal class PlayerSession(
    val player: ExoPlayer,
    val runtime: PlaybackRuntime,
) {
    suspend fun play() {
        try {
            runtime.start()
            awaitCancellation()
        } finally {
            withContext(NonCancellable) {
                try {
                    runtime.stop()
                } finally {
                    player.release()
                }
            }
        }
    }
}

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun rememberPlayerSession(
    gateway: PlayerGateway,
    baseUrl: String,
    mediaRequestHeaders: Map<String, String>,
    userId: String,
    item: PlayableItem,
): PlayerSession {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val session =
        remember {
            val dataSourceFactory =
                MediaHeaders(baseUrl, mediaRequestHeaders).factory()
            val loadControl = playbackLoadControl(playbackBufferBudget(Runtime.getRuntime().maxMemory()))
            val player =
                ExoPlayer
                    .Builder(context)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                    .setLoadControl(loadControl)
                    .build()

            val deviceProfile = tvDeviceProfile(probeTvMediaCapabilities(context))
            val negotiator =
                PlaybackNegotiator(
                    gateway = gateway,
                    deviceProfile = deviceProfile,
                    baseUrl = baseUrl,
                    watcherFactory = PipelineProgressWatcher(gateway, scope),
                )
            val pipeline = negotiator.createPipeline(item)
            val runtime =
                PlaybackRuntime(
                    scope = scope,
                    dependencies =
                        PlaybackRuntimeDependencies(
                            negotiate = negotiator::negotiate,
                            bindPlayer =
                                ExoPlayerAdapter(player, scope) {
                                    lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                                }::bind,
                            createReporter = { reporterContext -> PlaybackSessionReporter(gateway, reporterContext) },
                            telemetry = PlaybackTelemetry(gateway = gateway, pipeline = pipeline, scope = scope),
                            pipeline = pipeline,
                            monitoring = PlaybackRuntimeMonitoring(memoryUsage = ::capturePlaybackMemoryUsage),
                        ),
                    request =
                        PlaybackStartRequest(
                            item = item,
                            userId = userId,
                            startTimeTicks = item.resumePositionTicks,
                        ),
                )
            PlayerSession(player, runtime)
        }
    LaunchedEffect(session) { session.play() }
    return session
}
