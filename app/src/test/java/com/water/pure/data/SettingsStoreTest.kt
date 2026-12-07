package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {
    @Test fun legacyGlobalConsentIsNotAppliedToAnyAccount() {
        val prefs = TestPreferences()
        prefs.edit().putBoolean(SettingsStore.KEY_AFTER_PAY_CONSENT, true).commit()
        val settings = SettingsStore(prefs) { "account-a" }
        settings.migrateLegacy("account-a")
        assertFalse(settings.afterPayConsented)
        assertFalse(SettingsStore(prefs) { TokenStore.LEGACY_SCOPE }.afterPayConsented)
    }

    @Test fun optingInAndOutOnlyChangesCurrentAccount() {
        val prefs = TestPreferences()
        var scope = "account-a"
        val settings = SettingsStore(prefs) { scope }
        settings.afterPayConsented = true
        assertTrue(settings.afterPayConsented)
        scope = "account-b"
        assertFalse(settings.afterPayConsented)
        settings.afterPayConsented = false
        scope = "account-a"
        assertTrue(settings.afterPayConsented)
        settings.afterPayConsented = false
        assertFalse(SettingsStore(prefs.reopen()) { "account-a" }.afterPayConsented)
    }

    @Test fun canPersistAfterPayConsentRequiresAccountScope() {
        val prefs = TestPreferences()
        assertFalse(SettingsStore(prefs) { TokenStore.LEGACY_SCOPE }.canPersistAfterPayConsent)
        assertFalse(SettingsStore(prefs) { "" }.canPersistAfterPayConsent)
        assertTrue(SettingsStore(prefs) { "account-a" }.canPersistAfterPayConsent)
    }

    @Test fun pricesPreserveDoublePrecisionAndMigrateLegacyFloat() {
        val prefs = TestPreferences()
        prefs.edit()
            .putFloat(SettingsStore.KEY_NORMAL_PRICE, 0.2f)
            .putFloat(SettingsStore.KEY_HOT_PRICE, 0.3f)
            .commit()
        val settings = SettingsStore(prefs) { "account-a" }
        assertEquals(0.2, settings.normalPricePerLiter, 0.0)
        assertEquals(0.3, settings.hotPricePerLiter, 0.0)

        settings.normalPricePerLiter = 0.25
        settings.hotPricePerLiter = -1.0 // 非法值应被忽略
        val reopened = SettingsStore(prefs.reopen()) { "account-a" }
        assertEquals(0.25, reopened.normalPricePerLiter, 0.0)
        assertEquals(0.3, reopened.hotPricePerLiter, 0.0)
    }

    @Test fun hydrationGoalAndLowBalanceThresholdClampAndPersist() {
        val prefs = TestPreferences()
        val settings = SettingsStore(prefs) { "account-a" }
        assertEquals(SettingsStore.DEFAULT_DAILY_GOAL_ML, settings.dailyGoalMl)
        assertEquals(SettingsStore.DEFAULT_LOW_BALANCE_THRESHOLD, settings.lowBalanceThresholdYuan, 1e-9)

        settings.dailyGoalMl = 99999
        settings.lowBalanceThresholdYuan = 5.0
        val reopened = SettingsStore(prefs.reopen()) { "account-a" }
        assertEquals(SettingsStore.MAX_DAILY_GOAL_ML, reopened.dailyGoalMl)
        assertEquals(5.0, reopened.lowBalanceThresholdYuan, 1e-9)

        settings.lowBalanceThresholdYuan = 0.0 // 允许关闭低余额提醒
        assertEquals(0.0, SettingsStore(prefs.reopen()) { "account-a" }.lowBalanceThresholdYuan, 1e-9)
    }

    @Test fun updatePreferencesPersistAndCanBeCleared() {
        val prefs = TestPreferences()
        val settings = SettingsStore(prefs) { "account-a" }
        assertTrue(settings.autoCheckUpdate)
        assertEquals(null, settings.ignoredUpdateTag)
        assertEquals(0L, settings.lastUpdateCheckAt)

        settings.autoCheckUpdate = false
        settings.ignoredUpdateTag = "v2.3.0"
        settings.lastUpdateCheckAt = 1_700_000_000_000L

        val reopenedPrefs = prefs.reopen()
        val reopened = SettingsStore(reopenedPrefs) { "account-a" }
        assertFalse(reopened.autoCheckUpdate)
        assertEquals("v2.3.0", reopened.ignoredUpdateTag)
        assertEquals(1_700_000_000_000L, reopened.lastUpdateCheckAt)

        reopened.ignoredUpdateTag = null
        assertEquals(null, SettingsStore(reopenedPrefs.reopen()) { "account-a" }.ignoredUpdateTag)
    }
}
