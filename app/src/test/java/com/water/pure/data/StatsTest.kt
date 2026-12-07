package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 统计口径与金额换算 */
class StatsTest {

    private fun record(
        no: String,
        goods: String = "直饮水",
        origin: String = "0.30",
        pay: String? = "0.30",
        seconds: Long = 60L,
        at: Long = 1_700_000_000_000L,
        timeUnknown: Boolean = false,
        deviceKey: String = "dev",
    ) = OrderRecord(
        orderNo = no,
        orderId = no,
        deviceKey = deviceKey,
        goodsName = goods,
        originPrice = origin,
        ticketCost = "0.10",
        integralCost = "-",
        completedAt = at,
        durationSeconds = seconds,
        payPrice = pay,
        timeUnknown = timeUnknown,
    )

    @Test fun summarizeSeparatesKnownPricesFromTotal() {
        val summary = Stats.summarize(
            listOf(record("A", pay = "0.30"), record("B", pay = null), record("C", pay = "0.90")),
            normalRate = 0.20,
            hotRate = 0.30,
        )
        assertEquals(3, summary.count)
        assertEquals(2, summary.knownPrices)
        assertEquals(1.20, summary.totalYuan, 1e-9)
        assertEquals(0.60, summary.avgYuan, 1e-9)
        assertEquals(0.90, summary.maxYuan, 1e-9)
        assertEquals(180L, summary.totalSeconds)
    }

    /** 一条估不出水量的记录不能把整段水量统计干掉 */
    @Test fun partialVolumeEstimateSurvivesUnknownRows() {
        val summary = Stats.summarize(
            listOf(
                record("A", goods = "直饮水", origin = "0.20"), // 1.0 升
                record("B", goods = "开水", origin = "0.30"), // 1.0 升
                record("C", origin = "-"), // 估不出来
            ),
            normalRate = 0.20,
            hotRate = 0.30,
        )
        assertEquals(2.0, summary.totalLiters!!, 1e-9)
        assertEquals(2, summary.litersKnown)
        assertEquals(3, summary.count)
    }

    @Test fun noEstimableRowYieldsNullInsteadOfZero() {
        val summary = Stats.summarize(listOf(record("A", origin = "-")), 0.20, 0.30)
        assertNull(summary.totalLiters)
        assertEquals(0, summary.litersKnown)
    }

    @Test fun timeUnknownRowsAreCountedAndExcludedFromRanges() {
        val now = 1_700_000_000_000L
        val unknown = record("U", timeUnknown = true, at = 0L)
        val known = record("K", at = now)

        val all = Stats.summarize(listOf(known, unknown), 0.20, 0.30)
        assertEquals(1, all.timeUnknown)

        // 「今日」等范围必须排除时间未知的记录
        assertEquals(listOf("K"), Stats.filter(listOf(known, unknown), Stats.Range.TODAY, now).map { it.orderNo })
        assertEquals(2, Stats.filter(listOf(known, unknown), Stats.Range.ALL, now).size)
        assertTrue(Stats.last7Days(listOf(known, unknown), now).sumOf { it.count } <= 1)
    }

    @Test fun byDeviceGroupsAndSortsByUsage() {
        val stats = Stats.byDevice(
            listOf(
                record("A", goods = "直饮水", deviceKey = "d1"),
                record("B", goods = "开水", deviceKey = "d2"),
                record("C", goods = "开水", deviceKey = "d2"),
            ),
        )
        assertEquals("开水", stats.first().deviceName)
        assertEquals(2, stats.first().count)
    }

    @Test fun byDeviceMergesSyncedSummaryWithLocalDeviceIdAndUsesAlias() {
        val stats = Stats.byDevice(
            records = listOf(
                record("A", goods = "一楼直饮水", deviceKey = "goods-101", pay = "0.20", seconds = 30L),
                // 服务端同步回来的记录只有 machineName，没有 goodsId
                record("B", goods = "一楼直饮水", deviceKey = "一楼直饮水", pay = "0.30", seconds = 0L),
            ),
            devices = listOf(
                DeviceItem(goodsId = "goods-101", goodsName = "一楼直饮水", alias = "宿舍楼下"),
            ),
        )
        assertEquals(1, stats.size)
        assertEquals("goods-101", stats.single().deviceKey)
        assertEquals("宿舍楼下", stats.single().deviceName)
        assertEquals(2, stats.single().count)
        assertEquals(0.50, stats.single().totalYuan, 1e-9)
        assertEquals(30L, stats.single().totalSeconds)
    }

    @Test fun billingValuesRejectGarbage() {
        assertNull(BillingValues.amount(null))
        assertNull(BillingValues.amount(""))
        assertNull(BillingValues.amount("abc"))
        assertNull(BillingValues.amount("-1"))
        assertNull(BillingValues.amount("NaN"))
        assertEquals(0.0, BillingValues.amount("0")!!, 1e-9)
        assertEquals(0.25, BillingValues.amount(" 0.25 ")!!, 1e-9)
    }

    @Test fun volumeEstimateGuardsAgainstInvalidRate() {
        assertNull(BillingValues.estimatedLiters("0.30", 0.0))
        assertNull(BillingValues.estimatedLiters("0.30", -1.0))
        assertNull(BillingValues.estimatedLiters("-", 0.2))
        assertEquals(1.5, BillingValues.estimatedLiters("0.30", 0.20)!!, 1e-9)
    }

    @Test fun serverTimeParsingIsStrictAndNeverThrows() {
        assertNull(BillingValues.serverTime(null))
        assertNull(BillingValues.serverTime(""))
        assertNull(BillingValues.serverTime("2024-13-01 00:00:00")) // 非法月份
        assertNull(BillingValues.serverTime("2024/01/01 00:00:00")) // 格式不符
        assertNull(BillingValues.serverTime("2024-02-30 00:00:00")) // 不存在的日期
        val millis = BillingValues.serverTime("2024-01-01 08:00:00")
        assertTrue(millis != null && millis > 0)
    }

    /** 免密支付与积分抵扣必须可关闭 */
    @Test fun promotionsCanDisablePoints() {
        val withPoints = Promotions.build(usePoints = true)
        val withoutPoints = Promotions.build(usePoints = false)

        assertTrue(withPoints.contains(""""promotionType":"8""""))
        assertFalse(withoutPoints.contains(""""promotionType":"8""""))

        // 两条占位优惠（-6 / -7）是官方客户端固定携带的字段，必须始终存在
        for (payload in listOf(withPoints, withoutPoints)) {
            assertTrue(payload.contains(""""promotionType":"-6""""))
            assertTrue(payload.contains(""""promotionType":"-7""""))
        }

        // 结构必须是合法 JSON 数组，元素数随开关变化
        val withArray = com.google.gson.JsonParser.parseString(withPoints).asJsonArray
        val withoutArray = com.google.gson.JsonParser.parseString(withoutPoints).asJsonArray
        assertEquals(3, withArray.size())
        assertEquals(2, withoutArray.size())
    }

    @Test fun hotWaterDetectionIsCaseInsensitive() {
        assertTrue(SettingsStore.isHotWater("一楼开水机"))
        assertTrue(SettingsStore.isHotWater("Hot Water"))
        assertFalse(SettingsStore.isHotWater("直饮水"))
    }

    @Test fun weekRangeAndLast7DaysLitersWorkCorrectly() {
        val now = 1_700_000_000_000L
        val inside = record("IN", goods = "直饮水", origin = "0.20", pay = "0.20", at = now - 2L * 24 * 3600 * 1000)
        val outside = record("OUT", goods = "直饮水", origin = "0.20", pay = "0.20", at = now - 10L * 24 * 3600 * 1000)
        assertEquals(listOf("IN"), Stats.filter(listOf(inside, outside), Stats.Range.WEEK, now).map { it.orderNo })

        val days = Stats.last7Days(listOf(inside, outside), now, normalRate = 0.20, hotRate = 0.30)
        assertEquals(1.0, days.sumOf { it.estimatedLiters }, 1e-9)
    }
}
