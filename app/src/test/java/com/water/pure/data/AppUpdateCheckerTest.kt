package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test fun appVersionParsesAndComparesSemantically() {
        assertTrue(AppVersion.isNewer("v2.3.0", "2.2.0"))
        assertTrue(AppVersion.isNewer("v2.10.0", "2.2.0"))
        assertTrue(AppVersion.isNewer("v2.2.1", "2.2.0-debug"))
        assertTrue(AppVersion.isNewer("3.0", "2.9.9"))

        assertFalse(AppVersion.isNewer("v2.2.0", "2.2.0"))
        assertFalse(AppVersion.isNewer("v2.2.0", "2.2.0-debug"))
        assertFalse(AppVersion.isNewer("v2.1.9", "2.2.0"))
        assertFalse(AppVersion.isNewer("invalid", "2.2.0"))
        assertFalse(AppVersion.isNewer(null, "2.2.0"))
    }

    @Test fun parseLatestReleaseExtractsNewerApkAndNotes() {
        val json = """
            {
              "tag_name": "v2.3.0",
              "name": "纯净饮水 v2.3.0",
              "body": "### 新功能\n- **版本更新检测**：自动提示新版本\n- 修复若干体验问题",
              "prerelease": false,
              "created_at": "2026-12-08T09:30:00+08:00",
              "assets": [
                {
                  "name": "v2.3.0.zip",
                  "browser_download_url": "https://gitee.com/niub66666/pure-water/archive/refs/tags/v2.3.0.zip"
                },
                {
                  "name": "pure-water-v2.3.0-release.apk",
                  "browser_download_url": "https://gitee.com/niub66666/pure-water/releases/download/v2.3.0/pure-water-v2.3.0-release.apk"
                }
              ]
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseLatestRelease(json, "2.2.0")
        assertTrue(result is UpdateCheckResult.Available)
        val update = (result as UpdateCheckResult.Available).update
        assertEquals("v2.3.0", update.tagName)
        assertEquals("2.3.0", update.versionName)
        assertEquals("纯净饮水 v2.3.0", update.title)
        assertEquals("2026-12-08", update.publishedDate)
        assertEquals("pure-water-v2.3.0-release.apk", update.apkFileName)
        assertEquals(
            "https://gitee.com/niub66666/pure-water/releases/download/v2.3.0/pure-water-v2.3.0-release.apk",
            update.apkDownloadUrl,
        )
        assertEquals(update.apkDownloadUrl, update.preferredDownloadUrl)
        assertTrue(update.notes.contains("• 版本更新检测"))
        assertFalse(update.notes.contains("**"))
    }

    @Test fun parseLatestReleaseIgnoresPrereleaseAndSameVersion() {
        val preJson = """{"tag_name":"v2.4.0","prerelease":true,"assets":[]}"""
        assertTrue(AppUpdateChecker.parseLatestRelease(preJson, "2.2.0") is UpdateCheckResult.UpToDate)

        val sameJson = """{"tag_name":"v2.2.0","prerelease":false,"assets":[]}"""
        assertTrue(AppUpdateChecker.parseLatestRelease(sameJson, "2.2.0-debug") is UpdateCheckResult.UpToDate)
    }

    @Test fun parseLatestReleaseRejectsUntrustedApkHostAndFallsBackToReleasePage() {
        val json = """
            {
              "tag_name": "v2.3.0",
              "prerelease": false,
              "assets": [
                {
                  "name": "evil.apk",
                  "browser_download_url": "https://evil.example.com/pure-water.apk"
                }
              ]
            }
        """.trimIndent()

        val result = AppUpdateChecker.parseLatestRelease(json, "2.2.0") as UpdateCheckResult.Available
        assertNull(result.update.apkDownloadUrl)
        assertEquals(
            "https://gitee.com/niub66666/pure-water/releases/tag/v2.3.0",
            result.update.preferredDownloadUrl,
        )
    }

    @Test fun trustedGiteeUrlEnforcesHttpsAndExactHost() {
        assertTrue(AppUpdateChecker.isTrustedGiteeUrl("https://gitee.com/niub66666/pure-water/releases"))
        assertTrue(AppUpdateChecker.isTrustedGiteeUrl("https://cdn.gitee.com/file.apk"))
        assertFalse(AppUpdateChecker.isTrustedGiteeUrl("http://gitee.com/file.apk"))
        assertFalse(AppUpdateChecker.isTrustedGiteeUrl("https://gitee.com.evil.com/file.apk"))
        assertFalse(AppUpdateChecker.isTrustedGiteeUrl("https://gitee.com@evil.com/file.apk"))
        assertFalse(AppUpdateChecker.isTrustedGiteeUrl("https://github.com/file.apk"))
        assertFalse(AppUpdateChecker.isTrustedGiteeUrl(""))
        assertFalse(AppUpdateChecker.isTrustedGiteeUrl(null))
    }
}
