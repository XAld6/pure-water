package com.water.pure.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** 一条脱敏后的诊断记录（用于设置页「诊断信息」与问题反馈）。 */
data class DiagnosticsEntry(
    val at: Long,
    val kind: String,
    val code: Int?,
    val message: String,
)

/**
 * 诊断日志：只保留最近若干条错误摘要，全部写在本机。
 *
 * 【隐私红线】这里绝不记录 token、手机号、订单号等敏感字段：
 * 所有文案先经过 [DiagnosticsRedactor] 脱敏，再落盘。
 */
class DiagnosticsLog internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
    )

    @Synchronized
    fun record(kind: String, code: Int?, message: String, at: Long = System.currentTimeMillis()) {
        val entry = DiagnosticsEntry(
            at = at,
            kind = DiagnosticsRedactor.scrub(kind, maxLength = 40),
            code = code,
            message = DiagnosticsRedactor.scrub(message),
        )
        val next = (entries() + entry).takeLast(MAX_ENTRIES)
        runCatching { prefs.edit { putString(KEY_ENTRIES, encode(next)) } }
    }

    @Synchronized
    fun entries(): List<DiagnosticsEntry> = decode(runCatching { prefs.getString(KEY_ENTRIES, null) }.getOrNull())

    @Synchronized
    fun clear() {
        runCatching { prefs.edit { remove(KEY_ENTRIES) } }
    }

    private fun encode(entries: List<DiagnosticsEntry>): String =
        entries.joinToString("\n") { "${it.at}\u0001${it.kind}\u0001${it.code ?: ""}\u0001${it.message}" }

    private fun decode(raw: String?): List<DiagnosticsEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val parts = line.split('\u0001')
            if (parts.size != 4) return@mapNotNull null
            val at = parts[0].toLongOrNull() ?: return@mapNotNull null
            DiagnosticsEntry(
                at = at,
                kind = parts[1],
                code = parts[2].toIntOrNull(),
                message = parts[3],
            )
        }
    }

    companion object {
        const val FILE_NAME = "diagnostics"
        const val KEY_ENTRIES = "entries"
        const val MAX_ENTRIES = 20
    }
}

/**
 * 诊断文案的脱敏与截断（纯函数，可单测）。
 *
 * 规则：
 * - 连续 11 位数字（手机号）替换为 `1**********`；
 * - 长度 ≥ 20 的连续字母数字串（token / 订单号 / 密钥）替换为 `***`；
 * - 换行与分隔符压平，避免撑坏单行存储；
 * - 超长文案截断到 200 字。
 */
object DiagnosticsRedactor {

    private val PHONE = Regex("""\d{11}""")
    private val TOKEN_LIKE = Regex("""[A-Za-z0-9]{20,}""")

    fun scrub(text: String, maxLength: Int = 200): String {
        if (text.isEmpty()) return ""
        val masked = text
            .replace(PHONE) { match ->
                val value = match.value
                value.first() + "*".repeat(value.length - 1)
            }
            .replace(TOKEN_LIKE, "***")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace('\u0001', ' ')
            .trim()
        return if (masked.length <= maxLength) masked else masked.take(maxLength) + "…"
    }

    /** 账号命名空间的展示形式：只留前 6 位，足以判断「是不是同一个账号」，又不暴露完整哈希。 */
    fun maskScope(scope: String): String = when {
        scope.isBlank() -> "(空)"
        scope == TokenStore.LEGACY_SCOPE -> "legacy（旧版无账号标识）"
        scope.length <= 6 -> "***"
        else -> scope.take(6) + "…" + scope.takeLast(4)
    }
}

/**
 * 诊断页展示用的汇总（全部来自内存与本机存储，不含任何凭证）。
 *
 * [sessions] 是已经格式化好的会话摘要行：结算闸门的状态都在这里，
 * 用户反馈「接水卡住」时最有用的就是这几行。
 */
data class DiagnosticsReport(
    val appVersion: String,
    val versionCode: Int,
    val buildType: String,
    val protocolVersion: String,
    val apiHost: String,
    val loggedIn: Boolean,
    val accountScopeMasked: String,
    val afterPayConsented: Boolean,
    val usePoints: Boolean,
    val orderCount: Int,
    val manualEntryCount: Int,
    val sessions: List<String>,
    val notificationsAllowed: Boolean,
    val notifyDailyReminder: Boolean,
    val notifyLowBalance: Boolean,
    val notifyPourAlerts: Boolean,
    val recentErrors: List<DiagnosticsEntry>,
) {
    /** 可直接粘贴到 issue 里的纯文本（已脱敏） */
    fun toShareText(): String = buildString {
        appendLine("纯净饮水诊断信息")
        appendLine("应用版本：$appVersion ($versionCode, $buildType)")
        appendLine("协议版本：$protocolVersion")
        appendLine("接口域名：$apiHost")
        appendLine("登录状态：${if (loggedIn) "已登录" else "未登录"}")
        appendLine("账号命名空间：$accountScopeMasked")
        appendLine("先享后付授权：${yesNo(afterPayConsented)}；积分抵扣：${yesNo(usePoints)}")
        appendLine("本地订单：$orderCount 条；手动补水：$manualEntryCount 条")
        appendLine("通知权限：${yesNo(notificationsAllowed)}；每日提醒：${yesNo(notifyDailyReminder)}；余额提醒：${yesNo(notifyLowBalance)}；接水提醒：${yesNo(notifyPourAlerts)}")
        appendLine("未结算会话：${sessions.size} 个")
        sessions.forEach { appendLine("  - $it") }
        appendLine("最近错误：${recentErrors.size} 条")
        recentErrors.forEach { entry ->
            val code = entry.code?.toString() ?: "-"
            appendLine("  - ${com.water.pure.util.DateFormats.formatDateTime(entry.at)} [${entry.kind}] code=$code ${entry.message}")
        }
    }

    private fun yesNo(value: Boolean) = if (value) "开" else "关"
}
