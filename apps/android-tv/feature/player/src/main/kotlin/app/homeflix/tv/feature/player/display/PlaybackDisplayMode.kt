package app.homeflix.tv.feature.player.display

import androidx.media3.common.Player
import kotlin.math.abs
import kotlin.math.round

private const val REFRESH_RATE_TOLERANCE = 0.01f

internal data class DisplayModeOption(
    val id: Int,
    val width: Int,
    val height: Int,
    val refreshRate: Float,
    val seamlessRefreshRates: List<Float> = emptyList(),
)

internal fun matchingDisplayMode(
    frameRate: Float,
    current: DisplayModeOption,
    modes: List<DisplayModeOption>,
): DisplayModeOption? {
    if (!frameRate.isFinite() || frameRate <= 0) return null
    val compatible =
        modes.filter {
            it.width == current.width && it.height == current.height && matchesFrameRate(it.refreshRate, frameRate)
        }
    return compatible.find { it.id == current.id } ?: compatible.minWithOrNull(
        compareBy<DisplayModeOption> { candidate ->
            !current.seamlessRefreshRates.any { abs(it - candidate.refreshRate) < REFRESH_RATE_TOLERANCE }
        }.thenBy { it.refreshRate },
    )
}

private fun matchesFrameRate(
    refreshRate: Float,
    frameRate: Float,
): Boolean {
    val multiple = round(refreshRate / frameRate)
    return multiple >= 1 && abs(refreshRate - frameRate * multiple) < REFRESH_RATE_TOLERANCE
}

internal class PlaybackDisplayModeController(
    private val originalPreference: Int,
    private val originalMode: DisplayModeOption,
    private val modes: List<DisplayModeOption>,
    private val requestMode: (Int) -> Unit,
) {
    private var requestedMode = originalPreference

    fun match(frameRate: Float) {
        val mode = matchingDisplayMode(frameRate, originalMode, modes)
        val preference = if (mode == null || mode.id == originalMode.id) originalPreference else mode.id
        request(preference)
    }

    fun playbackState(state: Int) {
        if (state == Player.STATE_ENDED) close()
    }

    fun close() = request(originalPreference)

    private fun request(modeId: Int) {
        if (requestedMode == modeId) return
        requestMode(modeId)
        requestedMode = modeId
    }
}
