package com.water.pure.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 本地偏好设置：设备别名、默认设备、单价换算、主题模式、支付相关开关等。不含任何敏感凭证。
 *
 * 兼容性加固：所有读取都包裹类型转换异常。
 * 国产 ROM（MIUI/澎湃/ColorOS）在系统升级或数据迁移后，
 * SharedPreferences 里的值类型可能与写入时不一致，直接 getFloat/getInt
 * 会抛 ClassCastException 导致启动闪退。
 */
class SettingsStore internal constructor(
    private val prefs: SharedPreferences,
    private val accountScope: () -> String,
) {
    constructor(context: Context, accountScope: () -> String) : this(
        context.getSharedPreferences("settings", Context.MODE_PRIVATE),
        accountScope,
    )

    private fun scoped(key: String) =
        accountScope().let { if (it == TokenStore.LEGACY_SCOPE) key else "${it}_$key" }

    // ---------- 账号级数据（按 scope 隔离） ----------

    /** 设备别名：goodsId -> 用户自定义名称 */
    fun alias(deviceKey: String): String? = safeString(scoped("alias_$deviceKey"))

    fun setAlias(deviceKey: String, alias: String?) {
        runCatching {
            val editor = prefs.edit()
            if (alias.isNullOrBlank()) editor.remove(scoped("alias_$deviceKey"))
            else editor.putString(scoped("alias_$deviceKey"), alias)
            editor.apply()
        }
    }

    /** 默认设备（置顶显示） */
    var defaultDeviceKey: String?
        get() = safeString(scoped(KEY_DEFAULT_DEVICE))
        set(value) {
            runCatching { prefs.edit().putString(scoped(KEY_DEFAULT_DEVICE), value).apply() }
        }

    /** 手动添加（扫码）的设备 */
    fun manualDevices(): Set<String> = try {
        prefs.getStringSet(scoped(KEY_MANUAL_DEVICES), emptySet()) ?: emptySet()
    } catch (e: Throwable) {
        emptySet()
    }

    fun isManual(deviceKey: String): Boolean = manualDevices().contains(deviceKey)

    fun manualDevice(id: String) = DeviceItem(
        goodsId = id,
        goodsName = safeString(scoped("scan_$id")) ?: "扫码设备 · ${id.takeLast(4)}",
    )

    fun addManualDevice(device: DeviceItem) {
        runCatching {
            prefs.edit().putString(scoped("scan_${device.key}"), device.goodsName ?: "扫码设备")
                .putStringSet(scoped(KEY_MANUAL_DEVICES), manualDevices() + device.key).apply()
        }
    }

    /** 移除扫码添加的设备（同时清掉它的别名，避免残留） */
    fun removeManualDevice(deviceKey: String) {
        runCatching {
            prefs.edit()
                .remove(scoped("scan_$deviceKey"))
                .remove(scoped("alias_$deviceKey"))
                .putStringSet(scoped(KEY_MANUAL_DEVICES), manualDevices() - deviceKey)
                .apply()
        }
        if (defaultDeviceKey == deviceKey) {
            runCatching { prefs.edit().remove(scoped(KEY_DEFAULT_DEVICE)).apply() }
        }
    }

    /**
     * 把旧版本写在「无 scope」命名空间里的账号级数据迁移到当前账号。
     *
     * 【为什么需要】早期版本没有账号隔离，别名/扫码设备/默认设备都写在固定 key 下；
     * 后来加了 scope，但旧数据没迁，于是用户重新登录后发现「我的别名和扫码设备全没了」。
     * 这里在登录成功后调用一次：只补缺失的 key，不覆盖当前账号已有的值。
     */
    fun migrateLegacy(scope: String) {
        if (scope == TokenStore.LEGACY_SCOPE || scope.isBlank()) return
        runCatching {
            val editor = prefs.edit()
            var changed = false
            for ((rawKey, value) in prefs.all) {
                val target = legacyTarget(rawKey, scope) ?: continue
                if (prefs.contains(target)) continue
                when (value) {
                    is String -> editor.putString(target, value)
                    is Set<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        editor.putStringSet(target, value as Set<String>)
                    }
                    else -> continue
                }
                changed = true
            }
            if (changed) editor.apply()
        }
    }

    /** 判断一个裸 key 是否属于「旧版账号级数据」，并返回迁移后的 key */
    private fun legacyTarget(rawKey: String, scope: String): String? = when {
        rawKey.startsWith("alias_") -> "${scope}_$rawKey"
        rawKey.startsWith("scan_") -> "${scope}_$rawKey"
        rawKey == KEY_MANUAL_DEVICES -> "${scope}_$KEY_MANUAL_DEVICES"
        rawKey == KEY_DEFAULT_DEVICE -> "${scope}_$KEY_DEFAULT_DEVICE"
        else -> null
    }

    // ---------- 全局设置（不随账号变化） ----------

    /** 直饮水单价（元/升） */
    var normalPricePerLiter: Double
        get() = safePrice(KEY_NORMAL_PRICE, DEFAULT_NORMAL_PRICE.toString().toDouble())
        set(value) {
            if (!value.isFinite() || value <= 0.0) return
            runCatching { prefs.edit().putString(KEY_NORMAL_PRICE, value.toString()).apply() }
        }

    /** 开水单价（元/升） */
    var hotPricePerLiter: Double
        get() = safePrice(KEY_HOT_PRICE, DEFAULT_HOT_PRICE.toString().toDouble())
        set(value) {
            if (!value.isFinite() || value <= 0.0) return
            runCatching { prefs.edit().putString(KEY_HOT_PRICE, value.toString()).apply() }
        }

    /** 是否显示估算水量 */
    var showWaterEstimate: Boolean
        get() = safeBoolean(KEY_SHOW_ESTIMATE, true)
        set(value) {
            runCatching { prefs.edit().putBoolean(KEY_SHOW_ESTIMATE, value).apply() }
        }

    /** 主题模式：0 跟随系统 / 1 浅色 / 2 深色 */
    var themeMode: Int
        get() = safeInt(KEY_THEME_MODE, 0)
        set(value) {
            runCatching { prefs.edit().putInt(KEY_THEME_MODE, value).apply() }
        }

    /** 当前登录态是否有独立账号命名空间，能安全落盘免密授权 */
    val canPersistAfterPayConsent: Boolean
        get() = afterPayKey() != null

    /** 免密支付授权只属于确认它的账号。旧版的全局开关不能证明谁授权过。 */
    var afterPayConsented: Boolean
        get() = afterPayKey()?.let { safeBoolean(it, false) } ?: false
        set(value) {
            val key = afterPayKey() ?: return
            runCatching { prefs.edit().putBoolean(key, value).apply() }
        }

    private fun afterPayKey(): String? = accountScope()
        .takeUnless { it.isBlank() || it == TokenStore.LEGACY_SCOPE }
        ?.let { "${it}_$KEY_AFTER_PAY_CONSENT" }

    /** 是否使用积分抵扣（关闭后接水不再携带积分优惠） */
    var usePoints: Boolean
        get() = safeBoolean(KEY_USE_POINTS, true)
        set(value) {
            runCatching { prefs.edit().putBoolean(KEY_USE_POINTS, value).apply() }
        }

    /** 每日饮水目标（毫升），默认 1500mL，范围 300..5000mL */
    var dailyGoalMl: Int
        get() = safeInt(KEY_DAILY_GOAL_ML, DEFAULT_DAILY_GOAL_ML).coerceIn(MIN_DAILY_GOAL_ML, MAX_DAILY_GOAL_ML)
        set(value) {
            val clamped = value.coerceIn(MIN_DAILY_GOAL_ML, MAX_DAILY_GOAL_ML)
            runCatching { prefs.edit { putInt(KEY_DAILY_GOAL_ML, clamped) } }
        }

    /** 低余额提醒阈值（元），0 表示关闭提醒，默认 2.0 元 */
    var lowBalanceThresholdYuan: Double
        get() = safeNonNegativeDouble(KEY_LOW_BALANCE_THRESHOLD, DEFAULT_LOW_BALANCE_THRESHOLD)
            .coerceIn(0.0, MAX_LOW_BALANCE_THRESHOLD)
        set(value) {
            if (!value.isFinite() || value < 0.0) return
            val clamped = value.coerceIn(0.0, MAX_LOW_BALANCE_THRESHOLD)
            runCatching { prefs.edit { putString(KEY_LOW_BALANCE_THRESHOLD, clamped.toString()) } }
        }

    /** 是否在启动时自动静默检查 Gitee 新版本（默认开启，可随时关闭） */
    var autoCheckUpdate: Boolean
        get() = safeBoolean(KEY_AUTO_CHECK_UPDATE, true)
        set(value) {
            runCatching { prefs.edit { putBoolean(KEY_AUTO_CHECK_UPDATE, value) } }
        }

    // ---------- 通知开关（默认全关：未授权时不打扰，开启即视为显式同意） ----------

    /** 每日饮水目标提醒（达成即静默） */
    var notifyDailyReminder: Boolean
        get() = safeBoolean(KEY_NOTIFY_DAILY_REMINDER, false)
        set(value) {
            runCatching { prefs.edit { putBoolean(KEY_NOTIFY_DAILY_REMINDER, value) } }
        }

    /** 提醒时刻（当天分钟数，0..1439），默认 20:30 */
    var reminderMinuteOfDay: Int
        get() = safeInt(KEY_REMINDER_MINUTE_OF_DAY, DEFAULT_REMINDER_MINUTE_OF_DAY)
            .coerceIn(0, 24 * 60 - 1)
        set(value) {
            runCatching { prefs.edit { putInt(KEY_REMINDER_MINUTE_OF_DAY, value.coerceIn(0, 24 * 60 - 1)) } }
        }

    /** 结算后余额跌破预警线时推送 */
    var notifyLowBalance: Boolean
        get() = safeBoolean(KEY_NOTIFY_LOW_BALANCE, false)
        set(value) {
            runCatching { prefs.edit { putBoolean(KEY_NOTIFY_LOW_BALANCE, value) } }
        }

    /** 接水完成提醒与接水异常/结算不明提醒 */
    var notifyPourAlerts: Boolean
        get() = safeBoolean(KEY_NOTIFY_POUR_ALERTS, false)
        set(value) {
            runCatching { prefs.edit { putBoolean(KEY_NOTIFY_POUR_ALERTS, value) } }
        }

    /** 上一次已发送每日提醒的「当天 00:00」时间戳，用于当天判重 */
    var lastReminderDayStart: Long
        get() = safeLong(KEY_LAST_REMINDER_DAY_START, 0L)
        set(value) {
            runCatching { prefs.edit { putLong(KEY_LAST_REMINDER_DAY_START, value.coerceAtLeast(0L)) } }
        }

    /** 上一次已发送低余额提醒的时间戳，用于间隔判重 */
    var lastLowBalanceAlertAt: Long
        get() = safeLong(KEY_LAST_LOW_BALANCE_ALERT_AT, 0L)
        set(value) {
            runCatching { prefs.edit { putLong(KEY_LAST_LOW_BALANCE_ALERT_AT, value.coerceAtLeast(0L)) } }
        }

    /** 用户选择「暂不提示」的发布标签（手动检查更新不受此限制） */
    var ignoredUpdateTag: String?
        get() = safeString(KEY_IGNORED_UPDATE_TAG)
        set(value) {
            runCatching {
                prefs.edit {
                    if (value.isNullOrBlank()) remove(KEY_IGNORED_UPDATE_TAG)
                    else putString(KEY_IGNORED_UPDATE_TAG, value.trim())
                }
            }
        }

    /** 上次自动检查更新的时间戳（毫秒），用于 12 小时节流 */
    var lastUpdateCheckAt: Long
        get() = safeLong(KEY_LAST_UPDATE_CHECK_AT, 0L)
        set(value) {
            runCatching { prefs.edit { putLong(KEY_LAST_UPDATE_CHECK_AT, value.coerceAtLeast(0L)) } }
        }

    // ---------- 安全读取 ----------

    private fun safeString(key: String): String? = try {
        prefs.getString(key, null)
    } catch (e: Throwable) {
        null
    }

    private fun safeInt(key: String, default: Int): Int = try {
        prefs.getInt(key, default)
    } catch (e: Throwable) {
        // 类型不匹配时清除脏数据，避免下次再崩
        runCatching { prefs.edit { remove(key) } }
        default
    }

    /** 兼容读取旧版 Float 与新版 String 单价，避免 0.2f -> Double 精度漂移 */
    private fun safePrice(key: String, default: Double): Double {
        val raw = runCatching { prefs.all[key] }.getOrNull() ?: return default
        val parsed = when (raw) {
            is String -> raw.toDoubleOrNull()
            is Float -> raw.toString().toDoubleOrNull()
            is Number -> raw.toDouble()
            else -> {
                runCatching { prefs.edit { remove(key) } }
                null
            }
        }
        return parsed?.takeIf { it.isFinite() && it > 0.0 } ?: default
    }

    private fun safeBoolean(key: String, default: Boolean): Boolean = try {
        prefs.getBoolean(key, default)
    } catch (e: Throwable) {
        runCatching { prefs.edit { remove(key) } }
        default
    }

    private fun safeLong(key: String, default: Long): Long = try {
        prefs.getLong(key, default)
    } catch (e: Throwable) {
        runCatching { prefs.edit { remove(key) } }
        default
    }

    private fun safeNonNegativeDouble(key: String, default: Double): Double {
        val raw = runCatching { prefs.all[key] }.getOrNull() ?: return default
        val parsed = when (raw) {
            is String -> raw.toDoubleOrNull()
            is Float -> raw.toString().toDoubleOrNull()
            is Number -> raw.toDouble()
            else -> {
                runCatching { prefs.edit { remove(key) } }
                null
            }
        }
        return parsed?.takeIf { it.isFinite() && it >= 0.0 } ?: default
    }

    companion object {
        const val KEY_DEFAULT_DEVICE = "default_device"
        const val KEY_NORMAL_PRICE = "normal_price_per_liter"
        const val KEY_HOT_PRICE = "hot_price_per_liter"
        const val KEY_SHOW_ESTIMATE = "show_estimate"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_MANUAL_DEVICES = "manual_devices"
        const val KEY_AFTER_PAY_CONSENT = "after_pay_consented"
        const val KEY_USE_POINTS = "use_points"
        const val KEY_DAILY_GOAL_ML = "daily_goal_ml"
        const val KEY_LOW_BALANCE_THRESHOLD = "low_balance_threshold_yuan"
        const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
        const val KEY_IGNORED_UPDATE_TAG = "ignored_update_tag"
        const val KEY_LAST_UPDATE_CHECK_AT = "last_update_check_at"
        const val KEY_NOTIFY_DAILY_REMINDER = "notify_daily_reminder"
        const val KEY_REMINDER_MINUTE_OF_DAY = "reminder_minute_of_day"
        const val KEY_NOTIFY_LOW_BALANCE = "notify_low_balance"
        const val KEY_NOTIFY_POUR_ALERTS = "notify_pour_alerts"
        const val KEY_LAST_REMINDER_DAY_START = "last_reminder_day_start"
        const val KEY_LAST_LOW_BALANCE_ALERT_AT = "last_low_balance_alert_at"

        /** 每日提醒默认时刻：20:30 */
        const val DEFAULT_REMINDER_MINUTE_OF_DAY = 20 * 60 + 30

        /** 把「当天分钟数」格式化为 HH:mm */
        fun formatMinuteOfDay(minuteOfDay: Int): String {
            val safe = minuteOfDay.coerceIn(0, 24 * 60 - 1)
            return "%02d:%02d".format(java.util.Locale.ROOT, safe / 60, safe % 60)
        }

        /** 直饮水默认 0.2 元/升 */
        const val DEFAULT_NORMAL_PRICE = 0.2f
        /** 开水默认 0.3 元/升 */
        const val DEFAULT_HOT_PRICE = 0.3f
        /** 每日饮水目标默认 1500mL */
        const val DEFAULT_DAILY_GOAL_ML = 1500
        const val MIN_DAILY_GOAL_ML = 300
        const val MAX_DAILY_GOAL_ML = 5000
        /** 低余额提醒默认 2.0 元 */
        const val DEFAULT_LOW_BALANCE_THRESHOLD = 2.0
        const val MAX_LOW_BALANCE_THRESHOLD = 100.0

        /** 设备名是否表示开水设备 */
        fun isHotWater(deviceName: String): Boolean {
            val n = deviceName.lowercase(java.util.Locale.ROOT)
            return listOf("开水", "热水", "沸腾", "hot", "boil").any { n.contains(it) }
        }
    }
}
