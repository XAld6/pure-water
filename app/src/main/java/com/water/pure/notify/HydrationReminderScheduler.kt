package com.water.pure.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.water.pure.PureWaterApp
import com.water.pure.data.SettingsStore
import com.water.pure.domain.HydrationInsights
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * 每日饮水目标提醒的调度。
 *
 * 【为什么用 AlarmManager 而不是 WorkManager】
 * 需求是「每天 20:30 提醒」这种与墙上时钟对齐的事，WorkManager 的最小周期是 15 分钟且会被系统
 * 批处理延后；AlarmManager 的非精确闹钟（setWindow/ set）足够准，也不会申请精确闹钟权限。
 *
 * 【为什么每次触发后都重新排下一次】
 * 不用 setInexactRepeating：用户改时间、换时区、系统重启后重复闹钟不会跟着变。
 * 每次触发（含开机、时区变化）都重新计算下一次，行为可预期。
 */
object HydrationReminderScheduler {

    const val REQUEST_CODE = 4101
    private const val ACTION_REMIND = "com.water.pure.action.HYDRATION_REMINDER"

    /** 按当前设置排下一次提醒；关闭提醒时等价于取消。 */
    fun schedule(context: Context, settings: SettingsStore) {
        if (!settings.notifyDailyReminder) {
            cancel(context)
            return
        }
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAt = NotificationPolicy.nextTriggerAt(
            now = System.currentTimeMillis(),
            minuteOfDay = settings.reminderMinuteOfDay,
        )
        val pendingIntent = pendingIntent(context)
        runCatching {
            // 允许 ±15 分钟窗口：省电，且不需要 SCHEDULE_EXACT_ALARM 权限
            alarmManager.setWindow(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                15 * 60 * 1000L,
                pendingIntent,
            )
        }
    }

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarmManager.cancel(pendingIntent(context)) }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply { action = ACTION_REMIND }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/** 闹钟触发：核对今日进度，决定提醒或静默，并排下一次。 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching { ReminderRunner.run(appContext) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/**
 * 开机、覆盖安装后重新排闹钟。
 *
 * 闹钟不会跨重启存活，不补排的话提醒会永久失效。
 *
 * 【关于时间/时区变化】Android 8+ 的隐式广播限制下，TIME_SET / TIMEZONE_CHANGED
 * 未必会投递到清单接收器；这两条保留在过滤器里只是「能收到就收」的兜底，
 * 真正可靠的是应用每次启动时都会重新排一次（见 MainActivity.onCreate）。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = PureWaterApp.from(appContext)
                runCatching { HydrationReminderScheduler.schedule(appContext, app.settings) }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}

/**
 * 提醒的实际执行体（后台线程调用）。
 *
 * 只读本机数据：本地订单 + 手动补水 + 设置，不发起任何网络请求，
 * 因此即使设备离线也能判断「今天喝够没有」。
 */
object ReminderRunner {

    fun run(context: Context) {
        val app = PureWaterApp.from(context)
        val settings = app.settings
        // 先排下一次：即使本次因为任何原因没发出去，明天也不会断
        HydrationReminderScheduler.schedule(context, settings)
        if (!settings.notifyDailyReminder) return
        if (!app.repository.isLoggedIn()) return

        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val scope = app.accountScope()
        val today = runCatching {
            HydrationInsights.computeToday(
                records = app.orderStore.list(scope),
                normalRate = settings.normalPricePerLiter,
                hotRate = settings.hotPricePerLiter,
                dailyGoalMl = settings.dailyGoalMl,
                manualEntries = app.manualHydration.list(scope),
                now = now,
                zone = zone,
            )
        }.getOrNull()

        val shouldSend = NotificationPolicy.shouldSendDailyReminder(
            today = today,
            lastNotifiedDayStart = settings.lastReminderDayStart,
            now = now,
            zone = zone,
        )
        if (!shouldSend) return

        val goalMl = settings.dailyGoalMl
        val text = when {
            today == null -> "今天还没有饮水记录，目标 $goalMl mL"
            today.todayEstimatedMl != null ->
                "今天已喝 ${today.todayEstimatedMl} mL，目标 $goalMl mL，还差 ${(goalMl - today.todayEstimatedMl).coerceAtLeast(0)} mL"
            else -> "今天接水 ${today.todayCount} 次，目标 $goalMl mL"
        }
        val posted = NotificationCenter.post(
            context = context,
            id = NotificationCenter.ID_DAILY_REMINDER,
            channelId = NotificationCenter.CHANNEL_REMINDER,
            title = "该喝水了",
            text = text,
        )
        if (posted) settings.lastReminderDayStart = NotificationPolicy.startOfDay(now, zone)
    }

    /** 供 UI 手动重排（改了提醒时间后立即生效，不必等下一次触发） */
    fun reschedule(context: Context) {
        val app = PureWaterApp.from(context)
        HydrationReminderScheduler.schedule(context, app.settings)
    }
}
