package com.water.pure.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SettlementGateTest {
    private val prefs = TestPreferences()
    private val store = PourSessionStore(prefs)
    private val scope = "account-a"

    private fun stoppedSession(): PourSession {
        val attempt = store.begin(scope, "device", "饮水机")
        store.attachOrder(scope, attempt.localId, "order-1", "sku")
        return store.markStopped(scope, attempt.localId, 24L)
    }

    @Test fun lostResponseIsNotResubmittedAfterRestart() {
        val stopped = stoppedSession()
        assertThrows(IOException::class.java) {
            runBlocking { SettlementGate(store).bill(scope, stopped.localId) { throw IOException("offline") } }
        }
        val reopened = PourSessionStore(prefs.reopen())
        assertTrue(reopened.sessions(scope).single().settlementUncertain)
        assertThrows(AppError.Business::class.java) {
            runBlocking { SettlementGate(reopened).bill(scope, stopped.localId) { error("must not submit twice") } }
        }
    }

    @Test fun knownBillIdCanBeReadAfterInterruptedDetailFetch() {
        val stopped = stoppedSession()
        val (_, firstId) = runBlocking {
            SettlementGate(store).bill(scope, stopped.localId) { orderNo ->
                assertEquals("order-1", orderNo)
                val persisted = PourSessionStore(prefs.reopen()).sessions(scope).single()
                assertTrue(persisted.settlementUncertain)
                "bill-1"
            }
        }
        val reopened = PourSessionStore(prefs.reopen())
        val (session, reusedId) = runBlocking {
            SettlementGate(reopened).bill(scope, stopped.localId) { error("must only read the bill") }
        }
        assertEquals("bill-1", firstId)
        assertEquals(firstId, reusedId)
        assertEquals(24L, session.durationSeconds)
    }

    @Test fun concurrentAttemptDoesNotSubmitWhileFirstRequestIsPending() = runBlocking {
        val stopped = stoppedSession()
        val submitted = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val first = async {
            SettlementGate(store).bill(scope, stopped.localId) {
                submitted.complete(Unit)
                finish.await()
                "bill-1"
            }
        }
        submitted.await()
        try {
            val failure = runCatching {
                SettlementGate(store).bill(scope, stopped.localId) { error("must not submit twice") }
            }.exceptionOrNull()
            assertTrue(failure is AppError.Business)
        } finally {
            finish.complete(Unit)
        }
        assertEquals("bill-1", first.await().second)
    }

    @Test fun failedMarkerWritePreventsSubmission() {
        val stopped = stoppedSession()
        prefs.failCommits = true
        assertThrows(AppError.Business::class.java) {
            runBlocking { SettlementGate(store).bill(scope, stopped.localId) { error("must persist first") } }
        }
        assertFalse(store.sessions(scope).single().settlementStarted)
    }

    @Test fun failedBillIdWriteDoesNotPermitAnotherSubmission() {
        val stopped = stoppedSession()
        assertThrows(AppError.Business::class.java) {
            runBlocking {
                SettlementGate(store).bill(scope, stopped.localId) {
                    prefs.failCommits = true
                    "bill-1"
                }
            }
        }
        val reopened = PourSessionStore(prefs.reopen())
        assertTrue(reopened.sessions(scope).single().settlementUncertain)
        assertThrows(AppError.Business::class.java) {
            runBlocking { SettlementGate(reopened).bill(scope, stopped.localId) { error("must not submit twice") } }
        }
    }
}
