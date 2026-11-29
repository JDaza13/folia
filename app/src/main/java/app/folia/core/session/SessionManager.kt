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
import java.util.concurrent.atomic.AtomicInteger

/**
 * The single source of truth for "who is using the device right now".
 *
 * The session lives in memory only. It is never persisted, so a lock, a process death or a
 * restart always lands on the employee picker. Screens read [current]; nothing else decides
 * who the actor is.
 *
 * [clock] is a monotonic time source in milliseconds (elapsed realtime on the device); tests
 * pass their virtual clock.
 */
class SessionManager(
    private val scope: CoroutineScope,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {

    private val _current = MutableStateFlow<Session?>(null)
    val current: StateFlow<Session?> = _current.asStateFlow()

    val currentEmployee: Employee? get() = _current.value?.employee

    @Volatile private var lastInteraction = clock()
    @Volatile private var timeoutMillis = BusinessProfile.DEFAULT_AUTO_LOCK_MINUTES * 60_000L
    /** How many [withoutBackgroundLock] blocks are running; they can overlap. */
    private val backgroundLockHolds = AtomicInteger(0)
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
        lastInteraction = clock()
    }

    fun setAutoLockMinutes(minutes: Int) {
        timeoutMillis = minutes.coerceAtLeast(1) * 60_000L
    }

    /** The app went to the background (home button, screen off, another app on top). */
    fun onAppBackgrounded() {
        if (backgroundLockHolds.get() == 0) lock(LockReason.BACKGROUND)
    }

    /**
     * For flows that briefly leave the app on purpose (e.g. the system photo picker). The
     * session survives while [block] runs; inactivity locking still applies. Calls may overlap
     * (a permission prompt, then the picker): backgrounding locks again only once the last
     * one has finished.
     */
    suspend fun <T> withoutBackgroundLock(block: suspend () -> T): T {
        backgroundLockHolds.incrementAndGet()
        try {
            return block()
        } finally {
            backgroundLockHolds.decrementAndGet()
        }
    }

    private fun startWatchdog() {
        watchdog?.cancel()
        watchdog = scope.launch {
            while (isActive) {
                delay(WATCHDOG_TICK_MS)
                if (clock() - lastInteraction >= timeoutMillis) {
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
