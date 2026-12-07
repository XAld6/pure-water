package com.water.pure.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 下载进度；[totalBytes] 未知时为 -1，[percent] 返回 -1 表示「不确定进度」 */
data class DownloadProgress(val downloadedBytes: Long, val totalBytes: Long) {
    val percent: Int
        get() = if (totalBytes <= 0L) {
            -1
        } else {
            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
        }
}

/** 已下载并通过校验的安装包 */
data class DownloadedApk(
    val file: File,
    val versionName: String?,
    val versionCode: Long,
)

/**
 * 应用内更新能力抽象。
 *
 * 让 [com.water.pure.ui.MainViewModel] 不直接依赖 Android 安装细节（也难以单测），
 * 与既有 `HydrationNotifier` / `WidgetPublisher` 保持同一套注入风格。
 */
interface UpdateInstaller {
    /** 系统是否已允许本应用「安装未知应用」；Android 8.0 以下恒为 true */
    val canInstallPackages: Boolean

    /** 打开「安装未知应用」授权页；系统不支持时返回 null */
    fun installPermissionIntent(): Intent?

    /** 下载并校验签名，失败时抛 [AppError] */
    suspend fun download(update: ReleaseUpdate, onProgress: (DownloadProgress) -> Unit): DownloadedApk

    /** 交给系统安装器；返回是否成功唤起 */
    fun install(apk: DownloadedApk): Boolean

    /** 丢弃已下载的安装包 */
    fun discard(apk: DownloadedApk?)
}

/**
 * 下载产物的校验规则（纯函数，可单测）。
 *
 * 安全模型：不信任发布页上的任何文本，只信任「签名证书与当前已安装应用一致」。
 * 这样即使下载链路被劫持、或 Gitee 侧附件被替换成别人签名的 APK，也无法装上。
 */
object ApkVerification {

    /** 单个安装包体积上限，防止被塞入超大文件撑爆存储 */
    const val MAX_APK_BYTES = 120L * 1024L * 1024L

    private val SAFE_NAME = Regex("[^A-Za-z0-9._-]")

    /** `.apk` 之前至少要留这么多个字符，否则视为附件名不可用 */
    private const val MIN_STEM_LENGTH = 6

    private const val FALLBACK_FILE_NAME = "pure-water-update.apk"

    /** 当前已安装应用侧的期望值 */
    data class Expected(
        val packageName: String,
        val versionCode: Long,
        val signerFingerprints: Set<String>,
    )

    /** 从待安装 APK 解析出的实际值 */
    data class Actual(
        val packageName: String?,
        val versionName: String?,
        val versionCode: Long,
        val signerFingerprints: Set<String>,
    )

    sealed interface Outcome {
        object Accepted : Outcome
        data class Rejected(val reason: String) : Outcome
    }

    fun verify(expected: Expected, actual: Actual): Outcome {
        if (actual.packageName.isNullOrBlank()) {
            return Outcome.Rejected("安装包已损坏，无法读取包名")
        }
        if (actual.packageName != expected.packageName) {
            return Outcome.Rejected("安装包包名不一致（${actual.packageName}），已拒绝安装")
        }
        if (actual.versionCode < expected.versionCode) {
            return Outcome.Rejected("安装包版本低于当前版本，已拒绝安装")
        }
        if (expected.signerFingerprints.isEmpty() || actual.signerFingerprints.isEmpty()) {
            return Outcome.Rejected("无法读取安装包签名，已拒绝安装")
        }
        if (actual.signerFingerprints.none { it in expected.signerFingerprints }) {
            return Outcome.Rejected("安装包签名与当前应用不一致，已拒绝安装")
        }
        return Outcome.Accepted
    }

    /** 生成安全的本地文件名：只保留 ASCII 字母数字与 `._-`，强制 `.apk` 结尾 */
    fun safeFileName(update: ReleaseUpdate): String {
        val fromAttachment = update.apkFileName?.takeIf { it.isNotBlank() }?.let(::sanitize)
        if (fromAttachment != null &&
            fromAttachment != FALLBACK_FILE_NAME &&
            fromAttachment.removeSuffix(".apk").length >= MIN_STEM_LENGTH
        ) {
            return fromAttachment
        }
        // 附件名全是非 ASCII（中文文件名）时退回用 tag，避免退化成 "apk.apk" 这类名字
        return sanitize("pure-water-${update.tagName}")
    }

    private fun sanitize(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = SAFE_NAME.replace(base, "_").trim('.', '_')
        val withApk = if (cleaned.lowercase(Locale.ROOT).endsWith(".apk")) cleaned else "$cleaned.apk"
        return withApk.takeIf { it.length > 4 && !it.contains("..") } ?: FALLBACK_FILE_NAME
    }

    /** 人类可读体积，例如 `2.7 MB` / `812 KB` */
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = 1024.0
        return when {
            bytes < kb -> "$bytes B"
            bytes < kb * kb -> String.format(Locale.ROOT, "%.0f KB", bytes / kb)
            else -> String.format(Locale.ROOT, "%.1f MB", bytes / (kb * kb))
        }
    }
}

/**
 * Android 实现：独立 OkHttp 客户端下载 → 校验包名/版本/签名 → 交给系统安装器。
 *
 * 与版本检测一样，下载通道**不挂载** `HeaderInterceptor`，绝不携带胖乖生活 Token；
 * 只允许 `gitee.com` 及其 CDN 子域，重定向后的最终主机名会被再次校验。
 */
class AndroidUpdateInstaller(
    context: Context,
    private val client: OkHttpClient = defaultClient(),
) : UpdateInstaller {

    private val appContext = context.applicationContext

    override val canInstallPackages: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { appContext.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }

    override fun installPermissionIntent(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                "package:${appContext.packageName}".toUri(),
            )
        } else {
            null
        }

    override suspend fun download(
        update: ReleaseUpdate,
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadedApk {
        val url = update.apkDownloadUrl?.takeIf { AppUpdateChecker.isTrustedGiteeUrl(it) }
            ?: throw AppError.Business("该版本没有可用的 APK 直链，请改用浏览器下载")
        val directory = File(appContext.cacheDir, DIR_NAME)
        val target = File(directory, ApkVerification.safeFileName(update))

        val temp = withContext(Dispatchers.IO) {
            // 每次下载先清掉旧产物，避免缓存目录堆积
            directory.mkdirs()
            directory.listFiles()?.forEach { it.delete() }
            val tempFile = File(directory, TEMP_NAME)
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "PureWater-Android")
                .build()
            val call = client.newCall(request)
            try {
                runCall(call) { response ->
                    if (!response.isSuccessful) {
                        throw AppError.Network("下载失败（HTTP ${response.code}），请稍后重试")
                    }
                    val host = response.request.url.host.lowercase(Locale.ROOT)
                    if (host != "gitee.com" && !host.endsWith(".gitee.com")) {
                        throw AppError.Business("下载地址跳转到了不受信任的域名，已中止")
                    }
                    val body = response.body ?: throw AppError.Network("下载失败：响应为空")
                    val total = body.contentLength()
                    if (total > ApkVerification.MAX_APK_BYTES) {
                        throw AppError.Business("安装包体积异常，已中止下载")
                    }
                    var downloaded = 0L
                    tempFile.outputStream().use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                downloaded += read
                                if (downloaded > ApkVerification.MAX_APK_BYTES) {
                                    throw AppError.Business("安装包体积异常，已中止下载")
                                }
                                output.write(buffer, 0, read)
                                onProgress(DownloadProgress(downloaded, total))
                            }
                        }
                    }
                    if (downloaded <= 0L) {
                        throw AppError.Network("下载失败：未收到数据，请稍后重试")
                    }
                    Unit
                }
            } catch (e: IOException) {
                tempFile.delete()
                throw AppError.Network("下载中断，请检查网络后重试")
            } catch (e: Throwable) {
                tempFile.delete()
                throw e
            }
            tempFile
        }

        val actual = readArchive(temp)
        when (val outcome = ApkVerification.verify(expected = readInstalled(), actual = actual)) {
            is ApkVerification.Outcome.Rejected -> {
                temp.delete()
                throw AppError.Business(outcome.reason)
            }
            ApkVerification.Outcome.Accepted -> Unit
        }

        val renamed = withContext(Dispatchers.IO) {
            target.delete()
            temp.renameTo(target)
        }
        if (!renamed) {
            temp.delete()
            throw AppError.Business("安装包保存失败，请清理存储后重试")
        }
        return DownloadedApk(target, actual.versionName, actual.versionCode)
    }

    override fun install(apk: DownloadedApk): Boolean {
        if (!apk.file.exists()) return false
        return runCatching {
            val uri = FileProvider.getUriForFile(appContext, authority(), apk.file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME)
                clipData = ClipData.newRawUri("apk", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override fun discard(apk: DownloadedApk?) {
        runCatching { apk?.file?.delete() }
        if (apk != null) pruneStale(appContext)
    }

    private fun authority(): String = "${appContext.packageName}.fileprovider"

    private fun readInstalled(): ApkVerification.Expected {
        val packageName = appContext.packageName
        val info = runCatching {
            appContext.packageManager.getPackageInfo(packageName, signatureFlags())
        }.getOrNull() ?: return ApkVerification.Expected(packageName, 0L, emptySet())
        return ApkVerification.Expected(
            packageName = packageName,
            versionCode = versionCodeOf(info),
            signerFingerprints = signerFingerprintsOf(info),
        )
    }

    private fun readArchive(file: File): ApkVerification.Actual {
        val info = runCatching {
            appContext.packageManager.getPackageArchiveInfo(file.absolutePath, signatureFlags())
        }.getOrNull() ?: return ApkVerification.Actual(null, null, 0L, emptySet())
        return ApkVerification.Actual(
            packageName = info.packageName,
            versionName = info.versionName,
            versionCode = versionCodeOf(info),
            signerFingerprints = signerFingerprintsOf(info),
        )
    }

    private fun signatureFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    @Suppress("DEPRECATION")
    private fun versionCodeOf(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signerFingerprintsOf(info: PackageInfo): Set<String> {
        // 兼容签名轮换：新 APK 用轮换后的证书，历史证书也要承认
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let { signing ->
                if (signing.hasMultipleSigners()) signing.apkContentsSigners else signing.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptySet()
        return signatures.mapNotNull { signature ->
            runCatching {
                MessageDigest.getInstance("SHA-256")
                    .digest(signature.toByteArray())
                    .joinToString("") { byte -> "%02x".format(byte) }
            }.getOrNull()
        }.toSet()
    }

    private suspend fun <T> runCall(call: Call, block: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { runCatching { call.cancel() } }
            try {
                call.execute().use { response -> continuation.resume(block(response)) }
            } catch (e: Throwable) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }
        }

    companion object {
        private const val DIR_NAME = "update"
        private const val TEMP_NAME = "download.tmp"
        private const val APK_MIME = "application/vnd.android.package-archive"

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        /** 清理历史下载残留（安装失败、取消后未删等），应用启动时调用 */
        fun pruneStale(context: Context) {
            runCatching {
                File(context.applicationContext.cacheDir, DIR_NAME)
                    .listFiles()
                    ?.forEach { it.delete() }
            }
        }
    }
}
