package com.water.pure.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.water.pure.MainActivity
import com.water.pure.R

/**
 * 本地通知的唯一入口。
 *
 * 【为什么集中在这里】通知涉及权限、渠道与 PendingIntent 三处易错点，
 * 分散在业务代码里迟早会出现「渠道没建」「权限没判」「Intent 缺 FLAG_IMMUTABLE」。
 * 这里统一处理，业务侧只管「要不要发、发什么文案」。
 *
 * 【隐私红线】通知文案里不出现手机号、订单号、余额以外的任何账号信息；
 * 点击通知只回到应用内对应页面，不携带任何凭证。
 */
object NotificationCenter {

    /** 每日饮水目标提醒（默认重要度，安静） */
    const val CHANNEL_REMINDER = "hydration_reminder"

    /** 余额预警与接水异常（高重要度） */
    const val CHANNEL_ALERT = "account_alert"

    /** 接水完成提醒（高重要度，带声音与震动） */
    const val CHANNEL_POUR = "pour_status"

    const val ID_DAILY_REMINDER = 2101
    const val ID_LOW_BALANCE = 2102
    const val ID_POUR_ALERT = 2103
    const val ID_POUR_DONE = 2104

    private const val GROUP_KEY = "com.water.pure.NOTIFICATIONS"

    /** 幂等：重复调用不会重建渠道，也不会覆盖用户已经改过的渠道设置。 */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channels = listOf(
            NotificationChannel(
                CHANNEL_REMINDER,
                "饮水目标提醒",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "每天固定时间提醒今日饮水目标未达成"
                enableVibration(false)
                setShowBadge(false)
            },
            NotificationChannel(
                CHANNEL_ALERT,
                "余额与接水异常",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "余额低于预警线、接水中断或结算状态不明时提醒"
                enableVibration(true)
            },
            NotificationChannel(
                CHANNEL_POUR,
                "接水完成提醒",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "接水结算完成时提醒（放下手机也能知道已经接好）"
                enableVibration(true)
                setShowBadge(false)
            },
        )
        channels.forEach { manager.createNotificationChannel(it) }
    }

    /**
     * 当前是否允许发通知。
     *
     * Android 13+ 需要运行时权限；用户也可能在系统设置里整体关掉通知。
     * 两种情况都要判，否则 NotificationManagerCompat.notify 会抛 SecurityException 或静默丢弃。
     */
    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }
            .getOrDefault(false)
    }

    /**
     * @return 是否真的投递了通知；没有权限或系统拒绝时返回 false（调用方无需再提示用户）。
     */
    @SuppressLint("MissingPermission") // 权限已由上面的 canPost() 判定，且整段包在 runCatching 里兜底
    fun post(
        context: Context,
        id: Int,
        channelId: String,
        title: String,
        text: String,
        action: String = MainActivity.ACTION_HOME,
        ongoing: Boolean = false,
    ): Boolean {
        if (!canPost(context)) return false
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_ACTION, action)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setGroup(GROUP_KEY)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(false)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

        return runCatching {
            NotificationManagerCompat.from(context).notify(id, builder.build())
            true
        }.getOrDefault(false)
    }
}
