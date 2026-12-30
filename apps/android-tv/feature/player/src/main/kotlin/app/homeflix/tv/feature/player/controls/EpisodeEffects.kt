package app.homeflix.tv.feature.player.controls

import androidx.compose.runtime.*
import app.homeflix.tv.feature.player.PlayableItem
import app.homeflix.tv.feature.player.PlayerGateway
import app.homeflix.tv.feature.player.session.PlaybackRuntime
import app.homeflix.tv.feature.player.session.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val COUNTDOWN_TICK_MS = 1_000L
private const val TICKS_PER_SECOND = 10_000_000L

internal class SkipSegmentsState(
    val activeSegment: SkipSegment?,
    val skip: () -> Unit,
)

@Composable
internal fun rememberSkipSegments(
    gateway: PlayerGateway,
    item: PlayableItem,
    snapshot: PlaybackSnapshot,
    runtime: PlaybackRuntime,
): SkipSegmentsState {
    var segments by remember(item.id) { mutableStateOf<List<SkipSegment>>(emptyList()) }
    var dismissedIds by remember(item.id) { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(item.id) {
        refreshSkipSegments(
            fetch = { gateway.mediaSegments(item.id) },
            onSegments = { segments = it },
        )
    }
    val positionTicks = (snapshot.positionSeconds * TICKS_PER_SECOND).toLong()
    val active = activeSegment(segments, positionTicks, dismissedIds)
    return SkipSegmentsState(
        activeSegment = active,
        skip = {
            if (active != null) {
                runtime.seekTo(active.endTicks.toDouble() / TICKS_PER_SECOND)
                dismissedIds = dismissedIds + active.id
            }
        },
    )
}

internal class NextEpisodeUiState(
    val view: NextEpisodeView,
    val playNext: () -> Unit,
    val cancel: () -> Unit,
)

@Composable
internal fun rememberNextEpisode(
    gateway: PlayerGateway,
    userId: String,
    item: PlayableItem,
    snapshot: PlaybackSnapshot,
    activeSegment: SkipSegment?,
    onAdvance: (PlayableItem) -> Unit,
    onFinished: () -> Unit,
): NextEpisodeUiState {
    var next by remember { mutableStateOf<PlayableItem?>(null) }
    var lookupComplete by remember { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        val seriesId = item.seriesId
        if (item.type == "Episode" && seriesId != null) {
            next =
                try {
                    selectFollowingEpisode(
                        gateway.followingEpisodes(userId, seriesId, item.id),
                        item.id,
                    )
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    null
                }
        }
        lookupComplete = true
    }
    val countdown =
        remember(next) {
            NextEpisodeCountdown(
                itemId = item.id,
                nextEpisode = next,
                onAdvance = onAdvance,
            )
        }
    var view by
        remember(countdown) {
            mutableStateOf(NextEpisodeView(active = false, remainingSeconds = 0, nextEpisode = next))
        }
    val outroId = activeSegment?.takeIf { isFinalOutro(it, snapshot.durationSeconds) }?.id
    val ended = snapshot.status == PlaybackStatus.ENDED
    val nearEnd = isNearEnd(snapshot.positionSeconds, snapshot.durationSeconds)
    LaunchedEffect(countdown, outroId, ended, nearEnd) {
        view = countdown.update(activeSegmentOutroId = outroId, ended = ended, nearEnd = nearEnd)
        while (view.active && view.remainingSeconds > 0) {
            delay(COUNTDOWN_TICK_MS)
            view = countdown.tick()
        }
    }
    LaunchedEffect(ended, lookupComplete, next) {
        if (ended && lookupComplete && next == null) onFinished()
    }
    return NextEpisodeUiState(
        view = view,
        playNext = { countdown.playNext() },
        cancel = {
            countdown.cancel()
            view = countdown.update(activeSegmentOutroId = outroId, ended = ended, nearEnd = nearEnd)
        },
    )
}
