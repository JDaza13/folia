package app.folia.core.session

import android.os.SystemClock
import app.folia.core.model.BusinessProfile
import app.folia.core.model.Employee
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * The single source of truth for "who is using the device right now".
 *
 * The session lives in memory only. It is never persisted, so a lock, a process death or a
 * restart always lands on the employee picker. Screens read [current]; nothing else decides
 * who the actor is.
 */
class SessionManager(private val scope: CoroutineScope) {

    private val _current = MutableStateFlow<Session?>(null)
    val current: StateFlow<Session?> = _current.asStateFlow()

    val currentEmployee: Employee? get() = _current.value?.employee

    @Volatile private var lastInteraction = SystemClock.elapsedRealtime()
    @Volatile private var timeoutMillis = BusinessProfile.DEFAULT_AUTO_LOCK_MINUTES * 60_000L
    @Volatile private var backgroundLockSuspended = false
    private var watchdog: Job? = null

    /** Called once the picker (and any [app.folia.core.security.EmployeeVerifier]) is done. */
    fun start(employee: Employee) {
        _current.value = Session(employee, startedAtMillis = System.currentTimeMillis())
        touch()
        startWatchdog()
    }

    /** Keeps the employee shown in the session up to date (e.g. after renaming them). */
    fun refreshEmployee(employee: Employee) {
        _current.value?.let { if (it.employee.id == employee.id) _current.value = it.copy(employee = employee) }
    }

    fun lock(reason: LockReason) {
        if (_current.value == null) return
        _current.value = null
        lastLockReason = reason
        watchdog?.cancel()
        watchdog = null
    }

    var lastLockReason: LockReason? = null
        private set

    /** Any user interaction resets the inactivity timer. */
    fun touch() {
        lastInteraction = SystemClock.elapsedRealtime()
    }

    fun setAutoLockMinutes(minutes: Int) {
        timeoutMillis = minutes.coerceAtLeast(1) * 60_000L
    }

    /** The app went to the background (home button, screen off, another app on top). */
    fun onAppBackgrounded() {
        if (!backgroundLockSuspended) lock(LockReason.BACKGROUND)
    }

    /**
     * For flows that briefly leave the app on purpose (e.g. the system photo picker in a later
     * phase). The session survives while [block] runs; inactivity locking still applies.
     */
    suspend fun <T> withoutBackgroundLock(block: suspend () -> T): T {
        backgroundLockSuspended = true
        try {
            return block()
        } finally {
            backgroundLockSuspended = false
        }
    }

    private fun startWatchdog() {
        watchdog?.cancel()
        watchdog = scope.launch {
            while (isActive) {
                delay(WATCHDOG_TICK_MS)
                if (SystemClock.elapsedRealtime() - lastInteraction >= timeoutMillis) {
                    lock(LockReason.INACTIVITY)
                }
            }
        }
    }

    private companion object {
        const val WATCHDOG_TICK_MS = 5_000L
    }
}

data class Session(val employee: Employee, val startedAtMillis: Long)

enum class LockReason { MANUAL, INACTIVITY, BACKGROUND }
