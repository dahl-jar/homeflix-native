package app.homeflix.tv.feature.player.display

import app.homeflix.tv.feature.player.session.PipelineProgress
import app.homeflix.tv.feature.player.session.StageStatus

private const val PREPARING_MESSAGE = "Preparing playback"
private const val TRYING_NEXT_SOURCE_MESSAGE = "Trying another source"
private const val TERMINAL_FAILURE_MESSAGE = "Playback could not be prepared"

internal fun progressMessage(progress: PipelineProgress): String {
    val activeLabel = progress.stages.firstOrNull { it.status == StageStatus.ACTIVE }?.label
    return when {
        progress.terminal -> TERMINAL_FAILURE_MESSAGE
        activeLabel != null -> activeLabel
        progress.reason != null -> TRYING_NEXT_SOURCE_MESSAGE
        else -> PREPARING_MESSAGE
    }
}

internal fun attemptLabel(progress: PipelineProgress): String {
    val sourceAttempt = progress.sourceAttempt
    if (sourceAttempt != null) {
        val total = progress.sourceCount?.let { " of $it" }.orEmpty()
        return "Source $sourceAttempt$total"
    }
    return if (progress.attempt > 1) "Playback attempt ${progress.attempt}" else ""
}
