package com.water.pure.data

import com.google.gson.JsonParser
import com.water.pure.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * 语义化版本号解析与比较（纯函数，无 Android 依赖）。
 *
 * 支持 `v2.2.0`、`2.3.0-debug`、`2.10` 等格式：
 * 去除前缀 `v`/`V` 与 `-suffix`/`+build` 后按数字分段比较，避免字典序误判（如 `2.10.0 > 2.2.0`）。
 */
data class AppVersion(val parts: List<Int>) : Comparable<AppVersion> {

    override fun compareTo(other: AppVersion): Int {
        val len = maxOf(parts.size, other.parts.size)
        for (i in 0 until len) {
            val a = parts.getOrElse(i) { 0 }
            val b = other.parts.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    companion object {
        fun parse(raw: String?): AppVersion? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val withoutPrefix = trimmed.removePrefix("v").removePrefix("V")
            val core = withoutPrefix.substringBefore('-').substringBefore('+').trim()
            if (core.isEmpty()) return null
            val segments = core.split('.')
            if (segments.isEmpty()) return null
            val numbers = segments.map { part ->
                part.toIntOrNull()?.takeIf { it >= 0 } ?: return null
            }
            return AppVersion(numbers)
        }

        fun isNewer(remoteVersion: String?, currentVersion: String): Boolean {
            val remote = parse(remoteVersion) ?: return false
            val current = parse(currentVersion) ?: return false
            return remote > current
        }
    }
}

/** 从 Gitee Releases 解析出的可更新版本信息 */
data class ReleaseUpdate(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val publishedDate: String?,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val releasePageUrl: String,
    /** APK 附件体积（字节），Gitee API 未提供时为 null */
    val apkSizeBytes: Long? = null,
) {
    /** 首选 APK 直链，缺少 APK 附件时退回 Release 发布页 */
    val preferredDownloadUrl: String get() = apkDownloadUrl ?: releasePageUrl
}

sealed interface UpdateCheckResult {
    data class Available(val update: ReleaseUpdate) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String?) : UpdateCheckResult
}

/**
 * 基于 Gitee 公开 Releases API 的版本更新检测器。
 *
 * 安全与隐私约束：
 * 1. 使用完全独立的 OkHttpClient，不挂载 [HeaderInterceptor]，绝不携带胖乖生活 Token 或设备伪装头；
 * 2. 仅请求固定只读端点 `gitee.com/api/v5/repos/niub66666/pure-water/releases/latest`，不上传任何用户或设备信息；
 * 3. 下载链接与跳转链接严格校验 `https://` 且限定 `gitee.com` 域名，防止劫持与开放重定向；
 * 4. 使用 `JsonParser` 手工读取字段，不依赖 Gson 反射 DTO，在 R8 强混淆下零风险。
 */
class AppUpdateChecker(
    private val fetchLatestJson: suspend () -> String = { defaultFetchLatestJson() },
) {
    suspend fun checkLatest(currentVersion: String = BuildConfig.VERSION_NAME): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            try {
                val rawJson = fetchLatestJson()
                parseLatestRelease(rawJson, currentVersion)
            } catch (e: CancellationException) {
                throw e
            } catch (e: AppError) {
                throw e
            } catch (e: SocketTimeoutException) {
                throw AppError.Network("检查更新超时，请稍后再试")
            } catch (e: IOException) {
                throw AppError.Network("无法连接 Gitee，请检查网络后再试")
            } catch (e: Exception) {
                throw AppError.Business("检查更新失败，请稍后重试")
            }
        }

    companion object {
        const val REPO_OWNER = "niub66666"
        const val REPO_NAME = "pure-water"
        const val RELEASES_PAGE_URL = "https://gitee.com/$REPO_OWNER/$REPO_NAME/releases"
        const val LATEST_RELEASE_API_URL =
            "https://gitee.com/api/v5/repos/$REPO_OWNER/$REPO_NAME/releases/latest"

        /** 启动自动检测节流间隔：12 小时 */
        const val AUTO_CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L

        private val httpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }

        private fun defaultFetchLatestJson(): String {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API_URL)
                .get()
                .header("Accept", "application/json")
                .header("User-Agent", "PureWater-Android")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw AppError.Network("版本服务暂不可用（HTTP ${response.code}）")
                }
                return response.body?.string()
                    ?.takeIf { it.isNotBlank() }
                    ?: throw AppError.Business("未获取到版本信息")
            }
        }

        /** 解析 Gitee Releases latest JSON（纯函数，可直接单测） */
        internal fun parseLatestRelease(json: String, currentVersion: String): UpdateCheckResult {
            val root = runCatching { JsonParser.parseString(json) }
                .getOrNull()
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: throw AppError.Business("版本信息格式异常")

            fun stringField(name: String): String? = root.get(name)
                ?.takeIf { it.isJsonPrimitive && !it.isJsonNull }
                ?.asString
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

            val isPrerelease = root.get("prerelease")
                ?.takeIf { it.isJsonPrimitive && !it.isJsonNull }
                ?.runCatching { asBoolean }
                ?.getOrDefault(false)
                ?: false

            val tagName = stringField("tag_name")
                ?: return UpdateCheckResult.UpToDate(currentVersion, null)

            if (isPrerelease || !AppVersion.isNewer(tagName, currentVersion)) {
                return UpdateCheckResult.UpToDate(currentVersion, tagName)
            }

            val assets = root.get("assets")
                ?.takeIf { it.isJsonArray }
                ?.asJsonArray

            var apkUrl: String? = null
            var apkName: String? = null
            var apkSize: Long? = null
            if (assets != null) {
                for (item in assets) {
                    val obj = item?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                    val name = obj.get("name")
                        ?.takeIf { it.isJsonPrimitive && !it.isJsonNull }
                        ?.asString
                        ?.trim()
                    val url = obj.get("browser_download_url")
                        ?.takeIf { it.isJsonPrimitive && !it.isJsonNull }
                        ?.asString
                        ?.trim()
                    if (!name.isNullOrBlank() &&
                        name.lowercase(Locale.ROOT).endsWith(".apk") &&
                        isTrustedGiteeUrl(url)
                    ) {
                        apkName = name
                        apkUrl = url
                        apkSize = obj.get("size")
                            ?.takeIf { it.isJsonPrimitive && !it.isJsonNull }
                            ?.runCatching { asLong }
                            ?.getOrNull()
                            ?.takeIf { it > 0L }
                        break
                    }
                }
            }

            val encodedTag = runCatching { URLEncoder.encode(tagName, "UTF-8") }.getOrDefault(tagName)
            val releasePage = "$RELEASES_PAGE_URL/tag/$encodedTag"
            val normalizedVersion = tagName.removePrefix("v").removePrefix("V")
            val rawDate = stringField("created_at")?.take(10)?.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) }

            return UpdateCheckResult.Available(
                ReleaseUpdate(
                    tagName = tagName,
                    versionName = normalizedVersion,
                    title = stringField("name") ?: "纯净饮水 $tagName",
                    notes = formatReleaseNotes(stringField("body")),
                    publishedDate = rawDate,
                    apkDownloadUrl = apkUrl,
                    apkFileName = apkName,
                    releasePageUrl = releasePage,
                    apkSizeBytes = apkSize,
                ),
            )
        }

        /** 仅允许 HTTPS 且主机属于 gitee.com（防止恶意重定向或伪造下载链接） */
        internal fun isTrustedGiteeUrl(url: String?): Boolean {
            val raw = url?.trim().orEmpty()
            if (raw.isEmpty() || raw.any { it.isWhitespace() }) return false
            val uri = runCatching { URI(raw) }.getOrNull() ?: return false
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            if (uri.userInfo != null) return false
            val host = uri.host?.lowercase(Locale.ROOT) ?: return false
            return host == "gitee.com" || host.endsWith(".gitee.com")
        }

        /** 轻量清理 Markdown 语法符号，保留层次感与可读性 */
        internal fun formatReleaseNotes(rawBody: String?): String {
            if (rawBody.isNullOrBlank()) return "包含体验优化与问题修复，建议升级体验。"
            return rawBody
                .replace("\r\n", "\n")
                .lines()
                .map { line ->
                    val trimmed = line.trimEnd()
                    when {
                        trimmed.startsWith("### ") -> trimmed.removePrefix("### ").trim()
                        trimmed.startsWith("## ") -> trimmed.removePrefix("## ").trim()
                        trimmed.startsWith("# ") -> trimmed.removePrefix("# ").trim()
                        trimmed.startsWith("- ") -> "• " + trimmed.removePrefix("- ").trim()
                        trimmed.startsWith("* ") -> "• " + trimmed.removePrefix("* ").trim()
                        else -> trimmed
                    }.replace("**", "")
                }
                .joinToString("\n")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
                .take(1600)
                .ifBlank { "包含体验优化与问题修复，建议升级体验。" }
        }
    }
}
