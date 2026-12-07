package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualHydrationStoreTest {

    @Test fun entriesAreScopedPerAccountAndSurviveReopen() {
        val prefs = TestPreferences()
        val store = ManualHydrationStore(prefs)
        assertNotNull(store.add("account-a", 250, at = 1_700_000_000_000L))
        assertNotNull(store.add("account-b", 500, at = 1_700_000_001_000L))

        val reopened = ManualHydrationStore(prefs.reopen())
        assertEquals(listOf(250), reopened.list("account-a").map { it.milliliters })
        assertEquals(listOf(500), reopened.list("account-b").map { it.milliliters })
        assertTrue(reopened.list(TokenStore.LEGACY_SCOPE).isEmpty())
    }

    @Test fun rejectsOutOfRangeVolumeAndNeverPretendsSuccess() {
        val prefs = TestPreferences()
        val store = ManualHydrationStore(prefs)
        assertNull(store.add("account-a", 0, at = 1L))
        assertNull(store.add("account-a", ManualHydrationStore.MAX_ML + 1, at = 1L))
        assertNull(store.add("account-a", 250, at = 0L))
        assertTrue(store.list("account-a").isEmpty())

        prefs.failCommits = true
        assertNull(store.add("account-a", 250, at = 1_700_000_000_000L))
        assertTrue(store.list("account-a").isEmpty())
    }

    @Test fun sameMillisecondEntriesGetUniqueIdsAndRemoveWorks() {
        val prefs = TestPreferences()
        val store = ManualHydrationStore(prefs)
        val first = store.add("account-a", 250, at = 1_700_000_000_000L)!!
        val second = store.add("account-a", 350, at = 1_700_000_000_000L)!!
        assertTrue(second.id > first.id)
        assertEquals(2, store.list("account-a").size)

        assertTrue(store.remove("account-a", first.id))
        assertFalse(store.remove("account-a", first.id))
        assertEquals(listOf(second), store.list("account-a"))
    }

    @Test fun onlyNewestEntriesAreKept() {
        val prefs = TestPreferences()
        val store = ManualHydrationStore(prefs)
        val total = ManualHydrationStore.MAX_ENTRIES + 5
        val base = 1_700_000_000_000L
        for (i in 0 until total) {
            store.add("account-a", 100, at = base + i * 1000L)
        }
        val kept = store.list("account-a")
        assertEquals(ManualHydrationStore.MAX_ENTRIES, kept.size)
        assertEquals(base + 5 * 1000L, kept.first().id)
        assertEquals(base + (total - 1) * 1000L, kept.last().id)
    }

    @Test fun codecSkipsCorruptLinesInsteadOfDroppingHistory() {
        val raw = "1700000000000:250;garbage;1700000001000:abc;-5:250;1700000002000:350;1700000000000:999"
        val decoded = ManualHydrationCodec.decode(raw)
        assertEquals(
            listOf(
                ManualHydrationEntry(1_700_000_000_000L, 250),
                ManualHydrationEntry(1_700_000_002_000L, 350),
            ),
            decoded,
        )
        assertTrue(ManualHydrationCodec.decode(null).isEmpty())
        assertTrue(ManualHydrationCodec.decode("   ").isEmpty())
        assertEquals(
            "1:250;2:350",
            ManualHydrationCodec.encode(
                decoded.map { it.copy(id = if (it.milliliters == 250) 1L else 2L) },
            ),
        )
    }
}
