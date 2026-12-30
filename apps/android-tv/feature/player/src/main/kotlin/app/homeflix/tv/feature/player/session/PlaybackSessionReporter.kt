package app.homeflix.tv.feature.player.session

import app.homeflix.tv.feature.player.SessionContext
import app.homeflix.tv.feature.player.SessionReportGateway
import app.homeflix.tv.feature.player.SessionSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val DEFAULT_PROGRESS_INTERVAL_MS = 10_000L
private const val STOP_TIMEOUT_MS = 3_000L
private const val OUTSTANDING_TIMEOUT_MS = 1_000L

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
    private var outstanding: Job? = null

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
            started = sendInterruptibly { gateway.reportStart(context, snapshot) }
            started
        } finally {
            starting = false
        }
    }

    private suspend fun reportProgress(snapshot: SessionSnapshot): Boolean {
        forced = false
        val sent = sendInterruptibly { gateway.reportProgress(context, snapshot) }
        if (sent) lastProgressAt = now()
        return sent
    }

    suspend fun stop(snapshot: SessionSnapshot): Boolean {
        if (stopped) return false
        stopped = true
        return withTimeoutOrNull(STOP_TIMEOUT_MS) {
            withTimeoutOrNull(OUTSTANDING_TIMEOUT_MS) { outstanding?.join() }
            outstanding?.cancel()
            reports.withLock { send { gateway.reportStop(context, snapshot) } }
        } ?: false
    }

    private suspend fun sendInterruptibly(report: suspend () -> Unit): Boolean =
        coroutineScope {
            var sent = false
            val sending = launch { sent = send(report) }
            outstanding = sending
            sending.join()
            sent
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
