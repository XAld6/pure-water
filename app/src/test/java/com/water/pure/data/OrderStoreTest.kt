package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderStoreTest {
    private val prefs = TestPreferences()
    private val store = OrderStore(prefs)
    private val scope = "account-a"

    private fun record(id: String, time: Long) = OrderRecord(
        orderNo = id,
        orderId = id,
        goodsName = "饮水机",
        originPrice = "-",
        ticketCost = "-",
        integralCost = "-",
        completedAt = time,
    )

    @Test fun legacyQueueDoesNotOverwriteNewerRows() {
        prefs.edit()
            .putString("orders_$scope", OrderCodec.encode(listOf(record("new", 2L))))
            .putString("queue_$scope", OrderCodec.encode(listOf(record("old", 1L))))
            .commit()

        assertEquals(listOf("new", "old"), store.list(scope).map { it.orderNo })
        val reopened = prefs.reopen()
        assertFalse(reopened.contains("queue_$scope"))
        assertEquals(listOf("new", "old"), OrderStore(reopened).list(scope).map { it.orderNo })
    }

    @Test fun failedAddThenSyncCommitsBothSnapshots() {
        prefs.failCommits = true
        assertFalse(store.add(scope, record("local", 1L)))
        assertTrue(OrderStore(prefs.reopen()).list(scope).isEmpty())
        assertTrue(store.list("account-b").isEmpty())
        prefs.failCommits = false
        assertEquals(1, store.merge(scope, listOf(record("remote", 2L))))
        assertEquals(listOf("remote", "local"), OrderStore(prefs.reopen()).list(scope).map { it.orderNo })
    }

    @Test fun failedMergeReportsFailureAndCanBeRetried() {
        prefs.failCommits = true
        val order = record("remote", 1L)
        assertThrows(AppError.Business::class.java) { store.merge(scope, listOf(order)) }
        assertEquals(listOf(order), store.list(scope))
        assertTrue(OrderStore(prefs.reopen()).list(scope).isEmpty())
        prefs.failCommits = false
        assertEquals(listOf(order), store.list(scope))
        assertEquals(listOf(order), OrderStore(prefs.reopen()).list(scope))
    }

    @Test fun failedClearDoesNotDeleteOnNextRead() {
        val order = record("keep", 1L)
        assertTrue(store.add(scope, order))
        prefs.failCommits = true
        assertThrows(AppError.Business::class.java) { store.clear(scope) }
        prefs.failCommits = false
        assertEquals(listOf(order), store.list(scope))
        assertEquals(listOf(order), OrderStore(prefs.reopen()).list(scope))
        store.clear(scope)
        assertTrue(OrderStore(prefs.reopen()).list(scope).isEmpty())
    }

    @Test fun legacyScopeMatchesTokenStoreConstant() {
        val legacyOrder = record("legacy-1", 10L)
        prefs.edit().putString("orders", OrderCodec.encode(listOf(legacyOrder))).commit()
        assertEquals(listOf("legacy-1"), store.list(TokenStore.LEGACY_SCOPE).map { it.orderNo })
    }
}
