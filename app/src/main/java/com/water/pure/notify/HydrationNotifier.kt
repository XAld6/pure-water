package com.water.pure.notify

import android.content.Context
import com.water.pure.data.SettingsStore
import java.util.Locale

/**
 * 业务侧看到的通知接口（不暴露任何 Android 类型，ViewModel 可以直接持有）。
 *
 * 所有方法都是「尽力而为」：没有权限、用户关掉了开关、渠道被静音时静默跳过，
 * 绝不因为发不出通知而影响接水与结算流程。
 */
interface HydrationNotifier {
    /**
     * 接水结算完成：震动 + 提示音 + 通知，放下手机也知道已经接好。
     *
     * 不带余额：调用时余额还在刷新中，写进通知会显示结算前的旧值；
     * 余额相关的信息交给结算后的低余额提醒。
     */
    fun pourCompleted(deviceName: String, durationSeconds: Long, paidYuan: Double?)

    /** 接水异常或结算状态不明：需要用户回机旁核对 */
    fun pourAbnormal(deviceName: String, reason: String)

    /** 结算后余额跌破预警线 */
    fun lowBalance(remainingYuan: Double, thresholdYuan: Double)
}

/**
 * 基于系统通知栏的实现。
 *
 * 【为什么接水完成也走通知而不是只震动】用户接水时通常把手机放在旁边或锁屏，
 * 只有震动很容易错过；通知栏留一条记录，事后还能回看花了多少。
 */
class AndroidHydrationNotifier(
    context: Context,
    private val settings: SettingsStore,
) : HydrationNotifier {

    private val appContext = context.applicationContext

    override fun pourCompleted(deviceName: String, durationSeconds: Long, paidYuan: Double?) {
        if (!settings.notifyPourAlerts) return
        val cost = paidYuan?.let { "¥%.2f".format(Locale.ROOT, it) } ?: "金额待核对"
        NotificationCenter.post(
            context = appContext,
            id = NotificationCenter.ID_POUR_DONE,
            channelId = NotificationCenter.CHANNEL_POUR,
            title = "接水完成",
            text = "$deviceName · 用时 ${formatDuration(durationSeconds)} · 实付 $cost",
        )
    }

    override fun pourAbnormal(deviceName: String, reason: String) {
        if (!settings.notifyPourAlerts) return
        NotificationCenter.post(
            context = appContext,
            id = NotificationCenter.ID_POUR_ALERT,
            channelId = NotificationCenter.CHANNEL_ALERT,
            title = "接水需要核对",
            text = "$deviceName：$reason",
        )
    }

    override fun lowBalance(remainingYuan: Double, thresholdYuan: Double) {
        if (!settings.notifyLowBalance) return
        NotificationCenter.post(
            context = appContext,
            id = NotificationCenter.ID_LOW_BALANCE,
            channelId = NotificationCenter.CHANNEL_ALERT,
            title = "余额偏低",
            text = "当前余额 ¥%.2f，已低于预警线 ¥%.2f，接水前请先充值".format(
                Locale.ROOT,
                remainingYuan,
                thresholdYuan,
            ),
            action = com.water.pure.MainActivity.ACTION_BALANCE,
        )
    }

    private fun formatDuration(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        val minutes = safe / 60
        val rest = safe % 60
        return if (minutes > 0) "${minutes}分${rest}秒" else "${rest}秒"
    }
}
