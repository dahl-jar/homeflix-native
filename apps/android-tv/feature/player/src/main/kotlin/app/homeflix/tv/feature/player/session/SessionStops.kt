package app.homeflix.tv.feature.player.session

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

internal class SessionStops(
    private val scope: CoroutineScope,
) {
    private val reports = mutableListOf<Job>()

    fun send(report: suspend () -> Unit): Job {
        reports.removeAll(Job::isCompleted)
        val earlier = pending()
        val sending =
            scope.launch {
                earlier.joinAll()
                report()
            }
        reports.add(sending)
        return sending
    }

    fun pending(): List<Job> = reports.toList()

    fun cancel() = reports.forEach(Job::cancel)
}
