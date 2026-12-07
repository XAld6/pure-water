package com.water.pure.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 本地偏好设置：设备别名、默认设备、单价换算、主题模式、支付相关开关等。不含任何敏感凭证。
 *
 * 兼容性加固：所有读取都包裹类型转换异常。
 * 国产 ROM（MIUI/澎湃/ColorOS）在系统升级或数据迁移后，
 * SharedPreferences 里的值类型可能与写入时不一致，直接 getFloat/getInt
 * 会抛 ClassCastException 导致启动闪退。
 */
class SettingsStore(context: Context, private val accountScope: () -> String) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun scoped(key: String) = accountScope().let { if (it == "legacy") key else "${it}_$key" }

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
        if (scope == "legacy" || scope.isBlank()) return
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
        get() = safeFloat(KEY_NORMAL_PRICE, DEFAULT_NORMAL_PRICE).toDouble()
        set(value) {
            runCatching { prefs.edit().putFloat(KEY_NORMAL_PRICE, value.toFloat()).apply() }
        }

    /** 开水单价（元/升） */
    var hotPricePerLiter: Double
        get() = safeFloat(KEY_HOT_PRICE, DEFAULT_HOT_PRICE).toDouble()
        set(value) {
            runCatching { prefs.edit().putFloat(KEY_HOT_PRICE, value.toFloat()).apply() }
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

    /**
     * 是否已明确同意「先享后付 / 小额免密支付」通道。
     *
     * 【为什么默认 false】
     * 早期版本在每次接水前静默调用 `payChannelRoute/addUserAfterPayChannel`，
     * 等于替用户开通了免密支付通道 —— 这是资金授权，必须由用户明示同意。
     * 现在只有用户同意过才会调用；不同意时若解锁失败，会明确提示「需要先开通」。
     */
    var afterPayConsented: Boolean
        get() = safeBoolean(KEY_AFTER_PAY_CONSENT, false)
        set(value) {
            runCatching { prefs.edit().putBoolean(KEY_AFTER_PAY_CONSENT, value).apply() }
        }

    /** 是否使用积分抵扣（关闭后接水不再携带积分优惠） */
    var usePoints: Boolean
        get() = safeBoolean(KEY_USE_POINTS, true)
        set(value) {
            runCatching { prefs.edit().putBoolean(KEY_USE_POINTS, value).apply() }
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
        runCatching { prefs.edit().remove(key).apply() }
        default
    }

    private fun safeFloat(key: String, default: Float): Float = try {
        prefs.getFloat(key, default)
    } catch (e: Throwable) {
        runCatching { prefs.edit().remove(key).apply() }
        default
    }

    private fun safeBoolean(key: String, default: Boolean): Boolean = try {
        prefs.getBoolean(key, default)
    } catch (e: Throwable) {
        runCatching { prefs.edit().remove(key).apply() }
        default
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

        /** 直饮水默认 0.2 元/升 */
        const val DEFAULT_NORMAL_PRICE = 0.2f
        /** 开水默认 0.3 元/升 */
        const val DEFAULT_HOT_PRICE = 0.3f

        /** 设备名是否表示开水设备 */
        fun isHotWater(deviceName: String): Boolean {
            val n = deviceName.lowercase()
            return listOf("开水", "热水", "沸腾", "hot", "boil").any { n.contains(it) }
        }
    }
}
