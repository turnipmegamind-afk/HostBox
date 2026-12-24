package id.pondok.core

enum class WorkerState { STOPPED, STARTING, RUNNING, STOPPING, BACKOFF, FAILED }

sealed class WorkerEvent {
    object Start : WorkerEvent()
    object Spawned : WorkerEvent()
    object Stop : WorkerEvent()
    data class Exited(val code: Int, val uptimeMs: Long, val offline: Boolean = false) : WorkerEvent()
    object RetryDue : WorkerEvent()
}

data class WorkerStatus(val state: WorkerState = WorkerState.STOPPED, val failures: Int = 0, val retryDelayMs: Long = 0)

/** Pure transition function for worker and service supervision. */
class WorkerStateMachine(
    private val autoRestart: Boolean,
    private val maxFailures: Int = 8,
    private val stableAfterMs: Long = 60_000,
    private val baseDelayMs: Long = 2_000,
    private val maxDelayMs: Long = 300_000,
) {
    fun next(current: WorkerStatus, event: WorkerEvent): WorkerStatus = when (event) {
        WorkerEvent.Start ->
            if (current.state == WorkerState.STOPPED || current.state == WorkerState.FAILED) WorkerStatus(WorkerState.STARTING)
            else current
        WorkerEvent.Spawned ->
            if (current.state == WorkerState.STARTING) current.copy(state = WorkerState.RUNNING) else current
        WorkerEvent.Stop -> when (current.state) {
            WorkerState.STARTING, WorkerState.RUNNING -> current.copy(state = WorkerState.STOPPING)
            else -> WorkerStatus(WorkerState.STOPPED)
        }
        WorkerEvent.RetryDue ->
            if (current.state == WorkerState.BACKOFF) current.copy(state = WorkerState.STARTING, retryDelayMs = 0) else current
        is WorkerEvent.Exited -> exited(current, event)
    }

    private fun exited(current: WorkerStatus, event: WorkerEvent.Exited): WorkerStatus {
        if (current.state == WorkerState.STOPPING || current.state == WorkerState.STOPPED) return WorkerStatus()
        if (!autoRestart) {
            return WorkerStatus(if (event.code == 0) WorkerState.STOPPED else WorkerState.FAILED)
        }
        val failures = when {
            event.uptimeMs >= stableAfterMs -> 1
            event.offline -> current.failures
            else -> current.failures + 1
        }
        if (!event.offline && failures > maxFailures) return WorkerStatus(WorkerState.FAILED, failures)
        val delay = if (event.offline && event.uptimeMs < stableAfterMs) 60_000L
            else minOf(maxDelayMs, baseDelayMs shl minOf(failures - 1, 16))
        return WorkerStatus(WorkerState.BACKOFF, failures, delay)
    }
}

enum class Health { STOPPED, STARTING, HEALTHY, UNRESPONSIVE, DEAD }

/** Detects services that exited or stopped listening. */
object HealthCheck {
    fun evaluate(expected: Boolean, processAlive: Boolean, portOpen: Boolean, uptimeMs: Long, graceMs: Long = 30_000): Health = when {
        !expected -> Health.STOPPED
        !processAlive -> Health.DEAD
        portOpen -> Health.HEALTHY
        uptimeMs < graceMs -> Health.STARTING
        else -> Health.UNRESPONSIVE
    }
}

/** Daily active window in minutes after midnight. It may wrap past midnight. */
data class ActiveWindow(val wakeMinute: Int, val sleepMinute: Int) {
    init { require(wakeMinute in 0..1439 && sleepMinute in 0..1439) }
    fun isActive(minute: Int): Boolean = when {
        wakeMinute == sleepMinute -> true
        wakeMinute < sleepMinute -> minute >= wakeMinute && minute < sleepMinute
        else -> minute >= wakeMinute || minute < sleepMinute
    }
}
