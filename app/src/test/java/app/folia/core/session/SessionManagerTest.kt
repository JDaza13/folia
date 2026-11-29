package app.folia.core.session

import app.folia.core.model.Employee
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The lock rules, on virtual time: the watchdog's delays and the clock move together. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerTest {

    private val ana = Employee(id = 1, name = "Ana", role = "Staff", colorIndex = 0, active = true)
    private val luis = Employee(id = 2, name = "Luis", role = "Staff", colorIndex = 1, active = true)

    private fun TestScope.newManager(autoLockMinutes: Int = 1) =
        SessionManager(backgroundScope, clock = { testScheduler.currentTime }).apply { setAutoLockMinutes(autoLockMinutes) }

    @Test
    fun startOpensASessionForTheEmployee() = runTest {
        val session = newManager()
        assertNull(session.current.value)

        session.start(ana)

        assertEquals(ana, session.currentEmployee)
    }

    @Test
    fun locksAfterTheInactivityTimeout() = runTest {
        val session = newManager(autoLockMinutes = 1)
        session.start(ana)

        advanceTimeBy(59_000); runCurrent()
        assertNotNull("still within the minute", session.current.value)

        advanceTimeBy(1_000); runCurrent()
        assertNull(session.current.value)
        assertEquals(LockReason.INACTIVITY, session.lastLockReason)
    }

    @Test
    fun interactionPushesTheTimeoutBack() = runTest {
        val session = newManager(autoLockMinutes = 1)
        session.start(ana)

        advanceTimeBy(40_000); runCurrent()
        session.touch()
        advanceTimeBy(40_000); runCurrent()
        assertNotNull("80 s since start, but only 40 s since the last touch", session.current.value)

        advanceTimeBy(20_000); runCurrent()
        assertNull(session.current.value)
        assertEquals(LockReason.INACTIVITY, session.lastLockReason)
    }

    @Test
    fun autoLockIsAtLeastOneMinute() = runTest {
        val session = newManager(autoLockMinutes = 0)
        session.start(ana)

        advanceTimeBy(55_000); runCurrent()
        assertNotNull(session.current.value)
        advanceTimeBy(5_000); runCurrent()
        assertNull(session.current.value)
    }

    @Test
    fun aLongerTimeoutIsRespected() = runTest {
        val session = newManager(autoLockMinutes = 5)
        session.start(ana)

        advanceTimeBy(4 * 60_000 + 55_000); runCurrent()
        assertNotNull(session.current.value)
        advanceTimeBy(5_000); runCurrent()
        assertNull(session.current.value)
    }

    @Test
    fun goingToTheBackgroundLocks() = runTest {
        val session = newManager()
        session.start(ana)

        session.onAppBackgrounded()

        assertNull(session.current.value)
        assertEquals(LockReason.BACKGROUND, session.lastLockReason)
    }

    @Test
    fun manualLockEndsTheSessionAndStopsTheWatchdog() = runTest {
        val session = newManager()
        session.start(ana)

        session.lock(LockReason.MANUAL)
        assertNull(session.current.value)
        assertEquals(LockReason.MANUAL, session.lastLockReason)

        // A lock with nobody signed in changes nothing, including the recorded reason.
        advanceTimeBy(10 * 60_000); runCurrent()
        session.onAppBackgrounded()
        assertEquals(LockReason.MANUAL, session.lastLockReason)
    }

    @Test
    fun aNewSessionStartsWithAFreshTimer() = runTest {
        val session = newManager(autoLockMinutes = 1)
        session.start(ana)
        advanceTimeBy(50_000); runCurrent()
        session.lock(LockReason.MANUAL)

        advanceTimeBy(30_000); runCurrent()
        session.start(luis)
        advanceTimeBy(55_000); runCurrent()

        assertEquals(luis, session.currentEmployee)
    }

    @Test
    fun refreshEmployeeOnlyUpdatesTheSignedInEmployee() = runTest {
        val session = newManager()
        session.start(ana)

        session.refreshEmployee(luis.copy(name = "Luis R."))
        assertEquals(ana, session.currentEmployee)

        session.refreshEmployee(ana.copy(name = "Ana María"))
        assertEquals("Ana María", session.currentEmployee?.name)
    }

    @Test
    fun withoutBackgroundLockKeepsTheSessionWhileTheBlockRuns() = runTest {
        val session = newManager()
        session.start(ana)

        val result = session.withoutBackgroundLock {
            session.onAppBackgrounded()
            "picked"
        }

        assertEquals("picked", result)
        assertEquals(ana, session.currentEmployee)
        session.onAppBackgrounded()
        assertNull("the background lock is back once the block ends", session.current.value)
    }

    @Test
    fun withoutBackgroundLockRestoresTheLockWhenTheBlockFails() = runTest {
        val session = newManager()
        session.start(ana)

        runCatching { session.withoutBackgroundLock { error("picker crashed") } }

        session.onAppBackgrounded()
        assertNull(session.current.value)
    }

    /** F-19: a permission prompt, then the photo picker. The first one ending must not re-arm the lock. */
    @Test
    fun overlappingWithoutBackgroundLockCallsAllKeepTheSession() = runTest {
        val session = newManager()
        session.start(ana)
        val permissionAnswered = CompletableDeferred<Unit>()
        val photoPicked = CompletableDeferred<Unit>()

        launch { session.withoutBackgroundLock { permissionAnswered.await() } }
        launch { session.withoutBackgroundLock { photoPicked.await() } }
        runCurrent()

        permissionAnswered.complete(Unit); runCurrent()
        session.onAppBackgrounded()
        assertEquals("the picker is still open", ana, session.currentEmployee)

        photoPicked.complete(Unit); runCurrent()
        session.onAppBackgrounded()
        assertNull(session.current.value)
        assertEquals(LockReason.BACKGROUND, session.lastLockReason)
    }

    @Test
    fun inactivityStillLocksDuringWithoutBackgroundLock() = runTest {
        val session = newManager(autoLockMinutes = 1)
        session.start(ana)
        val pickerClosed = CompletableDeferred<Unit>()

        launch { session.withoutBackgroundLock { pickerClosed.await() } }
        advanceTimeBy(60_000); runCurrent()

        assertNull(session.current.value)
        assertEquals(LockReason.INACTIVITY, session.lastLockReason)
        pickerClosed.complete(Unit)
    }
}
