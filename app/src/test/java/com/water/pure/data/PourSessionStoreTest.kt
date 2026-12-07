package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PourSessionStoreTest {
    private val prefs = TestPreferences()
    private val store = PourSessionStore(prefs)
    private val scope = "account-a"

    @Test fun failedWriteCannotStartAnAttempt() {
        prefs.failCommits = true
        assertThrows(AppError.Business::class.java) { store.begin(scope, "device", "饮水机") }
        assertNull(store.active(scope))
        assertTrue(PourSessionStore(prefs.reopen()).sessions(scope).isEmpty())
    }

    @Test fun missingUnlockResponseIsNotProofOfStop() {
        val attempt = store.begin(scope, "first", "一号机")
        val resumed = PourSessionStore(prefs.reopen())
        val active = resumed.active(scope)
        assertEquals(attempt.localId, active?.localId)
        assertEquals(PourSession.Phase.STARTING, active?.phase)
        assertThrows(AppError.Business::class.java) { resumed.begin(scope, "second", "二号机") }
        assertThrows(AppError.Business::class.java) { resumed.startSettlement(scope, attempt.localId) }
    }

    @Test fun resolvingOldNoOrderReminderDoesNotRemoveNewAttempt() {
        prefs.edit().putString(
            "sessions_$scope",
            """[{"deviceKey":"old","startedAt":1,"phase":"STARTING"}]""",
        ).commit()
        val old = store.sessions(scope).single()
        val newest = store.begin(scope, "new", "新设备")
        store.resolve(scope, old.localId)
        assertEquals(newest, store.active(scope))
        assertEquals(listOf(newest), PourSessionStore(prefs.reopen()).sessions(scope))
    }

    @Test fun expiredRunningRecordIsStillNotStopped() {
        prefs.edit().putString(
            "sessions_$scope",
            """[{"deviceKey":"old","startedAt":1,"phase":"RUNNING","orderNo":"old-order"}]""",
        ).commit()
        val old = store.sessions(scope).single()
        val newest = store.begin(scope, "new", "新设备")
        val oldAfterBegin = store.find(scope, old.localId)!!
        assertEquals(PourSession.Phase.RUNNING, oldAfterBegin.phase)
        assertFalse(oldAfterBegin.canContinueSettlement)
        assertThrows(AppError.Business::class.java) { store.startSettlement(scope, old.localId) }
        assertEquals(newest, store.active(scope))
    }

    @Test fun olderStoppedSessionWithoutSubmissionMarkerRequiresVerification() {
        prefs.edit().putString(
            "sessions_$scope",
            """[{"deviceKey":"old","startedAt":1,"phase":"STOPPED_UNSETTLED","orderNo":"old-order"}]""",
        ).commit()
        val old = store.sessions(scope).single()
        assertTrue(old.settlementUncertain)
        assertFalse(old.canContinueSettlement)
        assertThrows(AppError.Business::class.java) { store.startSettlement(scope, old.localId) }
    }

    @Test fun damagedRowsDoNotHideOtherSessions() {
        prefs.edit().putString(
            "sessions_$scope",
            """[null, [], {}, {"orderNo":"test-order","deviceKey":null,"phase":"invalid"},
                {"deviceKey":"device","startedAt":1700000000000,"phase":"RUNNING"}]""",
        ).commit()
        val rows = store.sessions(scope)
        assertEquals(listOf("device", ""), rows.map { it.deviceKey })
        assertEquals(PourSession.Phase.STARTING, rows[1].phase)
        assertFalse(rows[1].canContinueSettlement)
    }

    @Test fun failedResolvePreservesReminderForRetry() {
        val attempt = store.begin(scope, "device", "饮水机")
        prefs.failCommits = true
        assertThrows(AppError.Business::class.java) { store.resolve(scope, attempt.localId) }
        assertEquals(attempt, store.active(scope))
    }
}
