package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsLogTest {

    @Test fun recordsArePersistedNewestLastAndCapped() {
        val prefs = TestPreferences()
        val log = DiagnosticsLog(prefs)
        val total = DiagnosticsLog.MAX_ENTRIES + 3
        for (i in 0 until total) {
            log.record("Business", code = i, message = "第 $i 次失败", at = 1_700_000_000_000L + i)
        }

        val reopenedPrefs = prefs.reopen()
        val reopened = DiagnosticsLog(reopenedPrefs)
        val entries = reopened.entries()
        assertEquals(DiagnosticsLog.MAX_ENTRIES, entries.size)
        assertEquals(3, entries.first().code)
        assertEquals(total - 1, entries.last().code)
        assertEquals("第 ${total - 1} 次失败", entries.last().message)

        reopened.clear()
        assertTrue(DiagnosticsLog(reopenedPrefs.reopen()).entries().isEmpty())
    }

    @Test fun entriesWithoutCodeSurviveRoundTrip() {
        val prefs = TestPreferences()
        val log = DiagnosticsLog(prefs)
        log.record("Network", code = null, message = "网络不可用", at = 1_700_000_000_000L)
        val entry = DiagnosticsLog(prefs.reopen()).entries().single()
        assertNull(entry.code)
        assertEquals("Network", entry.kind)
    }

    @Test fun redactorMasksPhoneAndTokenLikeStrings() {
        val scrubbed = DiagnosticsRedactor.scrub("手机号 13800138000 token abcdefghijklmnopqrstuvwxyz123456")
        assertTrue(scrubbed.contains("1**********"))
        assertTrue(scrubbed.contains("***"))
        assertTrue(!scrubbed.contains("13800138000"))
        assertTrue(!scrubbed.contains("abcdefghijklmnopqrstuvwxyz123456"))
    }

    @Test fun redactorFlattensNewlinesAndTruncates() {
        val scrubbed = DiagnosticsRedactor.scrub("第一行\n第二行\r第三行")
        assertEquals("第一行 第二行 第三行", scrubbed)
        // 长串字母数字会被当成 token 掩码，所以截断用例用非字母数字
        assertEquals(200 + 1, DiagnosticsRedactor.scrub("啊".repeat(500)).length)
    }

    @Test fun scopeIsMaskedForDisplay() {
        assertEquals("legacy（旧版无账号标识）", DiagnosticsRedactor.maskScope(TokenStore.LEGACY_SCOPE))
        assertEquals("(空)", DiagnosticsRedactor.maskScope(""))
        assertEquals("***", DiagnosticsRedactor.maskScope("abc123"))
        val masked = DiagnosticsRedactor.maskScope("0123456789abcdef0123456789abcdef")
        assertEquals("012345…cdef", masked)
    }

    @Test fun shareTextContainsKeyFactsAndNoSecrets() {
        val report = DiagnosticsReport(
            appVersion = "2.3.0",
            versionCode = 13,
            buildType = "debug",
            protocolVersion = "1.59.3",
            apiHost = "userapi.qiekj.com",
            loggedIn = true,
            accountScopeMasked = "012345…cdef",
            afterPayConsented = true,
            usePoints = false,
            orderCount = 12,
            manualEntryCount = 3,
            sessions = listOf("一号机 · STOPPED_UNSETTLED · 订单号有 · 已提交结算否 · 账单编号无"),
            notificationsAllowed = true,
            notifyDailyReminder = true,
            notifyLowBalance = false,
            notifyPourAlerts = true,
            recentErrors = listOf(DiagnosticsEntry(1_700_000_000_000L, "Business", 500, "服务异常")),
        )
        val text = report.toShareText()
        assertTrue(text.contains("协议版本：1.59.3"))
        assertTrue(text.contains("userapi.qiekj.com"))
        assertTrue(text.contains("code=500"))
        assertTrue(text.contains("未结算会话：1 个"))
        assertTrue(!text.contains("token"))
    }
}
