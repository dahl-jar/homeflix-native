package app.homeflix.tv.feature.player.controls

import app.homeflix.tv.feature.player.SegmentDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal const val SEGMENT_REFRESH_ATTEMPTS = 6
internal const val SEGMENT_REFRESH_DELAY_MS = 5_000L
private const val SEGMENT_TICKS_PER_SECOND = 10_000_000.0

internal suspend fun refreshSkipSegments(
    fetch: suspend () -> List<SegmentDto>,
    onSegments: (List<SkipSegment>) -> Unit,
) {
    repeat(SEGMENT_REFRESH_ATTEMPTS) { attempt ->
        val segments =
            try {
                normalizeSegments(fetch())
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        if (segments.isNotEmpty()) onSegments(segments)
        if (segments.any { it.type == SegmentType.OUTRO }) return
        if (attempt < SEGMENT_REFRESH_ATTEMPTS - 1) delay(SEGMENT_REFRESH_DELAY_MS)
    }
}

internal fun isFinalOutro(
    segment: SkipSegment?,
    durationSeconds: Double,
): Boolean =
    segment?.type == SegmentType.OUTRO &&
        durationSeconds.isFinite() &&
        durationSeconds > 0 &&
        segment.startTicks / SEGMENT_TICKS_PER_SECOND < durationSeconds &&
        segment.endTicks / SEGMENT_TICKS_PER_SECOND >= durationSeconds
