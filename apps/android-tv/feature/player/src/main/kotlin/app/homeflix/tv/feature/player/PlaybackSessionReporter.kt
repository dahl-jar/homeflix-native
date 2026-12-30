package app.homeflix.tv.feature.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DEFAULT_PROGRESS_INTERVAL_MS = 10_000L

class PlaybackSessionReporter(
    private val gateway: SessionReportGateway,
    private val context: SessionContext,
    private val now: () -> Long = System::currentTimeMillis,
    private val intervalMs: Long = DEFAULT_PROGRESS_INTERVAL_MS,
) {
    private val reports = Mutex()
    private var requested = false
    private var starting = false
    private var started = false
    private var stopped = false
    private var lastProgressAt = 0L
    private var pending: SessionSnapshot? = null
    private var forced = false

    suspend fun start(snapshot: SessionSnapshot): Boolean =
        reports.withLock {
            if (requested || stopped) return false
            requested = true
            lastProgressAt = now()
            val sent = reportStart(snapshot)
            if (sent && pending != null) flushProgress()
            sent
        }

    suspend fun progress(
        snapshot: SessionSnapshot,
        force: Boolean = false,
    ): Boolean {
        if (!requested || stopped) return false
        pending = snapshot
        forced = forced || force
        return !starting && reports.withLock { flushProgress() }
    }

    private fun due(): Boolean = forced || now() - lastProgressAt >= intervalMs

    private suspend fun flushProgress(): Boolean {
        if (stopped || !due()) return false
        val ready = started || reportStart(checkNotNull(pending))
        return ready && !stopped && reportProgress(checkNotNull(pending))
    }

    private suspend fun reportStart(snapshot: SessionSnapshot): Boolean {
        starting = true
        return try {
            started = send { gateway.reportStart(context, snapshot) }
            started
        } finally {
            starting = false
        }
    }

    private suspend fun reportProgress(snapshot: SessionSnapshot): Boolean {
        forced = false
        val sent = send { gateway.reportProgress(context, snapshot) }
        if (sent) lastProgressAt = now()
        return sent
    }

    suspend fun stop(snapshot: SessionSnapshot): Boolean {
        if (stopped) return false
        stopped = true
        return reports.withLock { send { gateway.reportStop(context, snapshot) } }
    }

    private suspend fun send(report: suspend () -> Unit): Boolean =
        try {
            report()
            true
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            false
        }
}
