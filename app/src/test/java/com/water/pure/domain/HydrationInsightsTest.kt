package com.water.pure.domain

import com.water.pure.data.BalanceData
import com.water.pure.data.DeviceItem
import com.water.pure.data.ManualHydrationEntry
import com.water.pure.data.OrderRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class HydrationInsightsTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun millis(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private fun order(
        no: String,
        at: Long,
        pay: String? = "0.20",
        origin: String = "0.20",
        goods: String = "一楼直饮水",
        deviceKey: String = "dev-1",
        timeUnknown: Boolean = false,
    ) = OrderRecord(
        orderNo = no,
        orderId = no,
        deviceKey = deviceKey,
        goodsName = goods,
        originPrice = origin,
        ticketCost = "-",
        integralCost = "-",
        completedAt = at,
        durationSeconds = 30L,
        payPrice = pay,
        timeUnknown = timeUnknown,
    )

    @Test fun computeTodayCalculatesEstimatedMlProgressAndStreak() {
        val now = millis(2026, 6, 15, 20, 0)
        val records = listOf(
            order("1", millis(2026, 6, 15, 9, 0), pay = "0.20", origin = "0.20"), // 1.0 L
            order("2", millis(2026, 6, 15, 19, 0), pay = "0.30", origin = "0.30", goods = "开水机"), // 1.0 L
            order("3", millis(2026, 6, 14, 15, 0)),
            order("4", millis(2026, 6, 13, 15, 0)),
            order("5", millis(2026, 6, 10, 15, 0)), // 断签
        )

        val today = HydrationInsights.computeToday(
            records = records,
            normalRate = 0.20,
            hotRate = 0.30,
            dailyGoalMl = 1500,
            now = now,
            zone = zone,
        )

        assertEquals(2, today.todayCount)
        assertEquals(0.50, today.todaySpentYuan, 1e-9)
        assertEquals(2000, today.todayEstimatedMl)
        assertEquals(1.0f, today.progress, 1e-6f)
        assertTrue(today.goalReached)
        assertEquals(3, today.activeStreakDays)
    }

    @Test fun streakCarriesFromYesterdayWhenTodayNotPouredYet() {
        val now = millis(2026, 6, 15, 8, 0)
        val records = listOf(
            order("1", millis(2026, 6, 14, 21, 0)),
            order("2", millis(2026, 6, 13, 21, 0)),
        )
        assertEquals(2, HydrationInsights.computeActiveStreakDays(records, now, zone))
    }

    @Test fun streakResetsWhenGapExceedsOneDay() {
        val now = millis(2026, 6, 15, 8, 0)
        val records = listOf(order("1", millis(2026, 6, 13, 21, 0)))
        assertEquals(0, HydrationInsights.computeActiveStreakDays(records, now, zone))
    }

    @Test fun balanceForecastFlagsLowBalanceAndEstimatesPoursAndDays() {
        val now = millis(2026, 6, 15, 20, 0)
        val records = listOf(
            order("1", millis(2026, 6, 15, 10, 0), pay = "0.25"),
            order("2", millis(2026, 6, 15, 16, 0), pay = "0.25"),
            order("3", millis(2026, 6, 14, 10, 0), pay = "0.25"),
            order("4", millis(2026, 6, 14, 16, 0), pay = "0.25"),
        ) // 2 活跃天，均价 0.25 元/次，日均 0.50 元/天

        val lowForecast = HydrationInsights.computeBalanceForecast(
            balance = BalanceData(tokenCoin = "150", integral = "10"), // ¥1.50
            records = records,
            lowBalanceThresholdYuan = 2.0,
            now = now,
            zone = zone,
        )
        assertTrue(lowForecast.lowBalance)
        assertEquals(6, lowForecast.estimatedRemainingPours)
        assertEquals(3, lowForecast.estimatedRemainingDays)

        val healthyForecast = HydrationInsights.computeBalanceForecast(
            balance = BalanceData(tokenCoin = "1000", integral = "10"), // ¥10.00
            records = records,
            lowBalanceThresholdYuan = 2.0,
            now = now,
            zone = zone,
        )
        assertFalse(healthyForecast.lowBalance)
        assertEquals(40, healthyForecast.estimatedRemainingPours)
        assertEquals(20, healthyForecast.estimatedRemainingDays)
    }

    @Test fun deviceUsageMapCanonicalizesSyncedOrdersByName() {
        val devices = listOf(DeviceItem(goodsId = "g-1", goodsName = "一楼直饮水", alias = "宿舍楼下"))
        val t1 = millis(2026, 6, 14, 10, 0)
        val t2 = millis(2026, 6, 15, 18, 30)
        val records = listOf(
            order("1", t1, pay = "0.20", goods = "一楼直饮水", deviceKey = "g-1"),
            order("2", t2, pay = "0.30", goods = "一楼直饮水", deviceKey = "一楼直饮水"),
        )
        val map = HydrationInsights.deviceUsageMap(records, devices)
        val usage = map["g-1"]!!
        assertEquals(2, usage.count)
        assertEquals(t2, usage.lastUsedAt)
        assertEquals(0.50, usage.totalYuan, 1e-9)
    }

    @Test fun habitSummaryFindsPeakPeriodAndMonthDelta() {
        val now = millis(2026, 6, 20, 21, 0)
        val records = listOf(
            order("1", millis(2026, 6, 18, 20, 0), pay = "0.50"),
            order("2", millis(2026, 6, 19, 21, 0), pay = "0.50"),
            order("3", millis(2026, 5, 10, 20, 0), pay = "2.50"),
        )
        val habit = HydrationInsights.computeHabit(records, now, zone)
        assertEquals("晚间 18:00–23:00", habit.peakPeriodLabel)
        assertEquals(-1.50, habit.monthDeltaYuan!!, 1e-9)
    }

    @Test fun habitSummaryReturnsNullDeltaWithoutPreviousMonthOrders() {
        val now = millis(2026, 6, 20, 21, 0)
        val habit = HydrationInsights.computeHabit(listOf(order("1", millis(2026, 6, 18, 20, 0))), now, zone)
        assertNull(habit.monthDeltaYuan)
        assertNull(habit.peakPeriodLabel)
    }

    @Test fun manualEntriesAddToTodayVolumeAndReachGoal() {
        val now = millis(2026, 6, 15, 20, 0)
        val records = listOf(order("1", millis(2026, 6, 15, 9, 0), pay = "0.20", origin = "0.20")) // 1.0 L
        val manual = listOf(
            ManualHydrationEntry(millis(2026, 6, 15, 12, 0), 250),
            ManualHydrationEntry(millis(2026, 6, 15, 13, 0), 350),
            ManualHydrationEntry(millis(2026, 6, 14, 13, 0), 500), // 昨天：不计入今日水量
        )

        val today = HydrationInsights.computeToday(
            records = records,
            normalRate = 0.20,
            hotRate = 0.30,
            dailyGoalMl = 1500,
            manualEntries = manual,
            now = now,
            zone = zone,
        )

        assertEquals(1000, today.machineEstimatedMl)
        assertEquals(600, today.manualMl)
        assertEquals(1600, today.todayEstimatedMl)
        assertEquals(1.0f, today.progress, 1e-6f)
        assertTrue(today.goalReached)
        assertEquals(1, today.todayCount)
    }

    @Test fun manualOnlyDayStillCountsForProgressAndStreak() {
        val now = millis(2026, 6, 15, 20, 0)
        val manual = listOf(
            ManualHydrationEntry(millis(2026, 6, 15, 8, 0), 250),
            ManualHydrationEntry(millis(2026, 6, 14, 8, 0), 250),
            ManualHydrationEntry(millis(2026, 6, 13, 8, 0), 250),
        )

        val today = HydrationInsights.computeToday(
            records = emptyList(),
            normalRate = 0.20,
            hotRate = 0.30,
            dailyGoalMl = 1000,
            manualEntries = manual,
            now = now,
            zone = zone,
        )

        assertNull(today.machineEstimatedMl)
        assertEquals(250, today.todayEstimatedMl)
        assertEquals(0.25f, today.progress, 1e-6f)
        assertFalse(today.goalReached)
        assertEquals(3, today.activeStreakDays)
        assertEquals(3, HydrationInsights.computeActiveStreakDays(emptyList(), now, zone, manual))
    }
}
