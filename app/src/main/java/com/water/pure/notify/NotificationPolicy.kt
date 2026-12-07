package com.water.pure.notify

import com.water.pure.domain.HydrationInsights
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 通知触发的纯判定（不依赖 Android，可完整单测）。
 *
 * 【为什么单独抽出来】提醒类逻辑最容易出现「重复轰炸」和「该提醒时沉默」两类 bug，
 * 而它们都只是时间与状态的纯函数；放进可单测的纯对象里，比散在 BroadcastReceiver 中安全得多。
 */
object NotificationPolicy {

    /** 低余额提醒的最小间隔：同一次「余额见底」不重复推送 */
    const val LOW_BALANCE_REPEAT_MS = 12L * 60L * 60L * 1000L

    /**
     * 是否发送每日饮水目标提醒。
     *
     * 规则：
     * - 今天已经达标 → 静默（这是「达成即静默」的含义）；
     * - 今天已经提醒过 → 不重复；
     * - 完全没有数据（没接水也没手动记录）→ 仍然提醒，否则新用户永远收不到。
     */
    fun shouldSendDailyReminder(
        today: HydrationInsights.TodayHydration?,
        lastNotifiedDayStart: Long,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (today == null) return false
        if (today.goalReached) return false
        if (lastNotifiedDayStart <= 0L) return true
        val todayStart = startOfDay(now, zone)
        return lastNotifiedDayStart != todayStart
    }

    /**
     * 是否发送低余额提醒。
     *
     * 阈值 ≤ 0 表示用户关闭了预警；余额未知（接口失败）时不提醒，避免误报。
     */
    fun shouldSendLowBalance(
        ticketYuan: Double?,
        thresholdYuan: Double,
        lastAlertAt: Long,
        now: Long,
    ): Boolean {
        if (ticketYuan == null || !ticketYuan.isFinite()) return false
        if (thresholdYuan <= 0.0) return false
        if (ticketYuan > thresholdYuan) return false
        if (lastAlertAt <= 0L) return true
        return now - lastAlertAt >= LOW_BALANCE_REPEAT_MS
    }

    /** 当天 00:00 的时间戳（用于「今天是否已提醒」的判重键） */
    fun startOfDay(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

    /**
     * 下一次提醒的触发时间：今天的该时刻若已过去，则顺延到明天。
     *
     * 用「分钟数」而不是具体时间戳保存，避免时区或夏令时变化后提醒时间漂移。
     */
    fun nextTriggerAt(
        now: Long,
        minuteOfDay: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val safeMinute = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        fun at(day: LocalDate): Long = day.atStartOfDay(zone)
            .plusMinutes(safeMinute.toLong())
            .toInstant()
            .toEpochMilli()
        val candidate = at(today)
        // 用「明天同一本地时刻」而不是 +24 小时：夏令时切换日不会漂移一小时
        return if (candidate > now) candidate else at(today.plusDays(1))
    }
}
