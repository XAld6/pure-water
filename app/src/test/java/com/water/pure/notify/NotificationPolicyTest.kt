package com.water.pure.notify

import com.water.pure.domain.HydrationInsights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class NotificationPolicyTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private fun today(
        goalReached: Boolean = false,
        estimatedMl: Int? = 800,
        count: Int = 1,
    ) = HydrationInsights.TodayHydration(
        todayCount = count,
        todaySpentYuan = 0.2,
        todayEstimatedMl = estimatedMl,
        machineEstimatedMl = estimatedMl,
        manualMl = 0,
        dailyGoalMl = 1500,
        progress = if (goalReached) 1f else 0.5f,
        goalReached = goalReached,
        activeStreakDays = 1,
    )

    @Test fun remindsWhenGoalNotReachedAndNotYetNotifiedToday() {
        val now = millis(2026, 6, 15, 20, 30)
        assertTrue(NotificationPolicy.shouldSendDailyReminder(today(), 0L, now, zone))
        assertTrue(
            NotificationPolicy.shouldSendDailyReminder(
                today(),
                NotificationPolicy.startOfDay(millis(2026, 6, 14), zone),
                now,
                zone,
            ),
        )
    }

    @Test fun staysSilentWhenGoalReachedOrAlreadyRemindedToday() {
        val now = millis(2026, 6, 15, 20, 30)
        assertFalse(NotificationPolicy.shouldSendDailyReminder(today(goalReached = true), 0L, now, zone))
        assertFalse(
            NotificationPolicy.shouldSendDailyReminder(
                today(),
                NotificationPolicy.startOfDay(now, zone),
                now,
                zone,
            ),
        )
        assertFalse(NotificationPolicy.shouldSendDailyReminder(null, 0L, now, zone))
    }

    @Test fun lowBalanceRespectsThresholdUnknownBalanceAndRepeatWindow() {
        val now = millis(2026, 6, 15, 20, 30)
        assertTrue(NotificationPolicy.shouldSendLowBalance(1.5, 2.0, 0L, now))
        assertFalse(NotificationPolicy.shouldSendLowBalance(2.5, 2.0, 0L, now))
        assertFalse(NotificationPolicy.shouldSendLowBalance(null, 2.0, 0L, now))
        assertFalse(NotificationPolicy.shouldSendLowBalance(1.5, 0.0, 0L, now))

        val oneHourAgo = now - 60 * 60 * 1000L
        assertFalse(NotificationPolicy.shouldSendLowBalance(1.5, 2.0, oneHourAgo, now))
        val longAgo = now - NotificationPolicy.LOW_BALANCE_REPEAT_MS - 1
        assertTrue(NotificationPolicy.shouldSendLowBalance(1.5, 2.0, longAgo, now))
    }

    @Test fun nextTriggerRollsOverToTomorrowOnceTimeHasPassed() {
        val before = millis(2026, 6, 15, 19, 0)
        val after = millis(2026, 6, 15, 21, 0)
        assertEquals(millis(2026, 6, 15, 20, 30), NotificationPolicy.nextTriggerAt(before, 20 * 60 + 30, zone))
        assertEquals(millis(2026, 6, 16, 20, 30), NotificationPolicy.nextTriggerAt(after, 20 * 60 + 30, zone))
    }

    @Test fun nextTriggerClampsOutOfRangeMinutes() {
        val now = millis(2026, 6, 15, 10, 0)
        assertEquals(millis(2026, 6, 15, 23, 59), NotificationPolicy.nextTriggerAt(now, 99_999, zone))
        assertEquals(millis(2026, 6, 16, 0, 0), NotificationPolicy.nextTriggerAt(now, -5, zone))
    }

    @Test fun startOfDayUsesGivenZone() {
        assertEquals(millis(2026, 6, 15, 0, 0), NotificationPolicy.startOfDay(millis(2026, 6, 15, 23, 59), zone))
    }
}
