package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用内更新的安全校验规则测试。
 *
 * 这些规则是「内置更新」的安全边界：下载通道不可信，只有签名与已安装应用一致、
 * 包名一致、版本不降级时才允许交给系统安装器。
 */
class UpdateInstallerTest {

    private val expected = ApkVerification.Expected(
        packageName = "com.water.pure",
        versionCode = 14L,
        signerFingerprints = setOf("aaa111", "bbb222"),
    )

    private fun actual(
        packageName: String? = "com.water.pure",
        versionCode: Long = 15L,
        signers: Set<String> = setOf("aaa111"),
    ) = ApkVerification.Actual(
        packageName = packageName,
        versionName = "2.5.0",
        versionCode = versionCode,
        signerFingerprints = signers,
    )

    @Test
    fun `accepts apk signed by current certificate`() {
        val outcome = ApkVerification.verify(expected, actual())
        assertEquals(ApkVerification.Outcome.Accepted, outcome)
    }

    @Test
    fun `accepts apk signed with rotated certificate present in history`() {
        val outcome = ApkVerification.verify(expected, actual(signers = setOf("bbb222")))
        assertEquals(ApkVerification.Outcome.Accepted, outcome)
    }

    @Test
    fun `rejects apk with foreign signature`() {
        val outcome = ApkVerification.verify(expected, actual(signers = setOf("ccc333")))
        assertTrue(outcome is ApkVerification.Outcome.Rejected)
        assertTrue((outcome as ApkVerification.Outcome.Rejected).reason.contains("签名"))
    }

    @Test
    fun `rejects apk with different package name`() {
        val outcome = ApkVerification.verify(expected, actual(packageName = "com.other.app"))
        assertTrue(outcome is ApkVerification.Outcome.Rejected)
        assertTrue((outcome as ApkVerification.Outcome.Rejected).reason.contains("包名"))
    }

    @Test
    fun `rejects unreadable package name`() {
        val outcome = ApkVerification.verify(expected, actual(packageName = null))
        assertTrue(outcome is ApkVerification.Outcome.Rejected)
    }

    @Test
    fun `rejects downgrade`() {
        val outcome = ApkVerification.verify(expected, actual(versionCode = 13L))
        assertTrue(outcome is ApkVerification.Outcome.Rejected)
        assertTrue((outcome as ApkVerification.Outcome.Rejected).reason.contains("版本"))
    }

    @Test
    fun `rejects when signer information missing on either side`() {
        assertTrue(
            ApkVerification.verify(expected, actual(signers = emptySet())) is ApkVerification.Outcome.Rejected,
        )
        assertTrue(
            ApkVerification.verify(expected.copy(signerFingerprints = emptySet()), actual()) is
                ApkVerification.Outcome.Rejected,
        )
    }

    @Test
    fun `safe file name keeps ascii and forces apk suffix`() {
        val update = releaseUpdate(fileName = "pure water 2.5-release")
        assertEquals("pure_water_2.5-release.apk", ApkVerification.safeFileName(update))
    }

    @Test
    fun `safe file name drops path segments and non ascii attachment name`() {
        val update = releaseUpdate(fileName = "download/纯净饮水.apk")
        // 中文附件名清洗后无法辨认，退回用 tag 命名，不能退化成 "apk.apk"
        assertEquals("pure-water-v2.5.0.apk", ApkVerification.safeFileName(update))
        val nested = releaseUpdate(fileName = "https://example.com/pure-water-2.5.0.apk")
        assertEquals("pure-water-2.5.0.apk", ApkVerification.safeFileName(nested))
    }

    @Test
    fun `safe file name falls back to tag when missing`() {
        val update = releaseUpdate(fileName = null)
        assertEquals("pure-water-v2.5.0.apk", ApkVerification.safeFileName(update))
    }

    @Test
    fun `safe file name never produces empty or traversal name`() {
        val update = releaseUpdate(fileName = "..")
        val name = ApkVerification.safeFileName(update)
        assertTrue(name.endsWith(".apk"))
        assertTrue(!name.contains(".."))
    }

    @Test
    fun `format bytes`() {
        assertEquals("—", ApkVerification.formatBytes(0))
        assertEquals("812 B", ApkVerification.formatBytes(812))
        assertEquals("2.7 MB", ApkVerification.formatBytes(2_831_155))
    }

    @Test
    fun `download progress percent handles unknown total`() {
        assertEquals(-1, DownloadProgress(1024, -1).percent)
        assertEquals(0, DownloadProgress(0, 2048).percent)
        assertEquals(50, DownloadProgress(1024, 2048).percent)
        assertEquals(100, DownloadProgress(4096, 2048).percent)
    }

    private fun releaseUpdate(fileName: String?): ReleaseUpdate =
        ReleaseUpdate(
            tagName = "v2.5.0",
            versionName = "2.5.0",
            title = "纯净饮水 v2.5.0",
            notes = "",
            publishedDate = null,
            apkDownloadUrl = null,
            apkFileName = fileName,
            releasePageUrl = "https://gitee.com/niub66666/pure-water/releases/tag/v2.5.0",
        )
}
