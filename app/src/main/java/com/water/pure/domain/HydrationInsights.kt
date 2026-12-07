package com.water.pure.domain

import com.water.pure.data.BalanceData
import com.water.pure.data.BillingValues
import com.water.pure.data.DeviceItem
import com.water.pure.data.ManualHydrationEntry
import com.water.pure.data.OrderRecord
import com.water.pure.data.SettingsStore
import com.water.pure.data.Stats
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 饮水洞察与智能预测引擎（纯函数，无 Android 依赖，可完整 JVM 单测）。
 *
 * 将原始订单与余额提炼为真正贴近日常接水决策的三项信息：
 * 1. 今日饮水进度与连续打卡天数（Apple Health 圆环数据模型）
 * 2. 余额续航预测与低余额预警（预计还能接多少次 / 多少天）
 * 3. 设备维度历史元数据（上次接水时间、累计接水次数）与习惯高峰时段
 */
object HydrationInsights {

    data class TodayHydration(
        val todayCount: Int,
        val todaySpentYuan: Double,
        /** 今日已估算水量（mL，含手动补水）；机器与手动都没有任何数据时为 null */
        val todayEstimatedMl: Int?,
        /** 其中由饮水机订单按水价反推的水量（mL）；今天没有可折算的订单时为 null */
        val machineEstimatedMl: Int?,
        /** 其中由用户手动记录的水量（mL） */
        val manualMl: Int,
        val dailyGoalMl: Int,
        /** 圆环完成度 0f..1f（无水量数据时按次数提供温和进度兜底，或显式展示次数） */
        val progress: Float,
        val goalReached: Boolean,
        /** 连续饮水天数（截至今天或昨天） */
        val activeStreakDays: Int,
    )

    data class BalanceForecast(
        val ticketYuan: Double?,
        val lowBalance: Boolean,
        val thresholdYuan: Double,
        /** 基于近 30 天单次均价估算还可接水次数 */
        val estimatedRemainingPours: Int?,
        /** 基于近 30 天日均消费估算还可用天数 */
        val estimatedRemainingDays: Int?,
    )

    data class DeviceUsage(
        val count: Int,
        val lastUsedAt: Long?,
        val totalYuan: Double,
    )

    data class HabitSummary(
        /** 最常接水时段标签，如 "晚间 19:00–23:00" */
        val peakPeriodLabel: String?,
        /** 本月相对上月消费差额（元），正数表示多花，负数表示节省；上月无记录则为 null */
        val monthDeltaYuan: Double?,
    )

    fun computeToday(
        records: List<OrderRecord>,
        normalRate: Double,
        hotRate: Double,
        dailyGoalMl: Int,
        manualEntries: List<ManualHydrationEntry> = emptyList(),
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): TodayHydration {
        val safeGoal = dailyGoalMl.coerceAtLeast(100)
        val todayRecords = Stats.filter(records, Stats.Range.TODAY, now)
        val spent = todayRecords.mapNotNull { it.paidYuan }.sum()
        val litersList = todayRecords.mapNotNull { record ->
            val rate = if (SettingsStore.isHotWater(record.goodsName)) hotRate else normalRate
            BillingValues.estimatedLiters(record.originPrice, rate)
        }
        val machineMl = litersList.takeIf { it.isNotEmpty() }
            ?.sum()
            ?.times(1000.0)
            ?.roundToInt()
        // 手动补水只算今天的；历史记录只影响连续天数，不参与今日水量。
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val manualMl = manualEntries
            .filter { it.id > 0L && Instant.ofEpochMilli(it.id).atZone(zone).toLocalDate() == today }
            .sumOf { it.milliliters }
        val estimatedMl = when {
            machineMl != null -> machineMl + manualMl
            manualMl > 0 -> manualMl
            else -> null
        }

        val progress = when {
            estimatedMl != null -> (estimatedMl.toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
            todayRecords.isNotEmpty() -> (todayRecords.size * 0.25f).coerceIn(0f, 1f)
            else -> 0f
        }

        val streak = computeActiveStreakDays(records, now, zone, manualEntries)
        return TodayHydration(
            todayCount = todayRecords.size,
            todaySpentYuan = spent,
            todayEstimatedMl = estimatedMl,
            machineEstimatedMl = machineMl,
            manualMl = manualMl,
            dailyGoalMl = safeGoal,
            progress = progress,
            goalReached = estimatedMl != null && estimatedMl >= safeGoal,
            activeStreakDays = streak,
        )
    }

    /** 连续有饮水记录的天数（若今天尚未接水但昨天有记录，仍延续昨日连续计数，次日断签归零） */
    fun computeActiveStreakDays(
        records: List<OrderRecord>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        manualEntries: List<ManualHydrationEntry> = emptyList(),
    ): Int {
        val activeDates = HashSet<LocalDate>()
        records
            .asSequence()
            .filter { !it.timeUnknown && it.completedAt > 0L }
            .mapTo(activeDates) { Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate() }
        // 手动补水同样算「今天喝过水」，否则只喝瓶装水的日子会被误判为断签。
        manualEntries
            .asSequence()
            .filter { it.id > 0L }
            .mapTo(activeDates) { Instant.ofEpochMilli(it.id).atZone(zone).toLocalDate() }
        if (activeDates.isEmpty()) return 0

        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        var cursor: LocalDate = when {
            today in activeDates -> today
            today.minusDays(1) in activeDates -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (cursor in activeDates) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun computeBalanceForecast(
        balance: BalanceData?,
        records: List<OrderRecord>,
        lowBalanceThresholdYuan: Double,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): BalanceForecast {
        val ticketYuan = balance?.ticketCents?.let { it / 100.0 }
        val low = ticketYuan != null && lowBalanceThresholdYuan > 0.0 && ticketYuan <= lowBalanceThresholdYuan
        if (ticketYuan == null || ticketYuan <= 0.0) {
            return BalanceForecast(
                ticketYuan = ticketYuan,
                lowBalance = low,
                thresholdYuan = lowBalanceThresholdYuan,
                estimatedRemainingPours = if (ticketYuan == 0.0) 0 else null,
                estimatedRemainingDays = if (ticketYuan == 0.0) 0 else null,
            )
        }

        val windowStart = now - 30L * 24L * 3600L * 1000L
        val recent = records.filter { !it.timeUnknown && it.completedAt in windowStart..now }
        val paidValues = recent.mapNotNull { it.paidYuan }.filter { it > 0.0 }
        if (paidValues.isEmpty()) {
            return BalanceForecast(
                ticketYuan = ticketYuan,
                lowBalance = low,
                thresholdYuan = lowBalanceThresholdYuan,
                estimatedRemainingPours = null,
                estimatedRemainingDays = null,
            )
        }

        val avgPerPour = paidValues.sum() / paidValues.size
        val remainingPours = floor(ticketYuan / avgPerPour).toInt().coerceIn(0, 999)

        val activeDays = recent
            .map { Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate() }
            .distinct()
            .size
            .coerceAtLeast(1)
        val avgPerActiveDay = paidValues.sum() / activeDays
        val remainingDays = if (activeDays >= 2 && avgPerActiveDay > 0.0) {
            floor(ticketYuan / avgPerActiveDay).toInt().coerceIn(0, 999)
        } else {
            null
        }

        return BalanceForecast(
            ticketYuan = ticketYuan,
            lowBalance = low,
            thresholdYuan = lowBalanceThresholdYuan,
            estimatedRemainingPours = remainingPours,
            estimatedRemainingDays = remainingDays,
        )
    }

    /** 汇总每台设备的使用次数与最近一次接水时间 */
    fun deviceUsageMap(
        records: List<OrderRecord>,
        devices: List<DeviceItem>,
    ): Map<String, DeviceUsage> {
        if (records.isEmpty()) return emptyMap()
        val deviceByKey = devices.filter { it.key.isNotBlank() }.associateBy { it.key }
        val keyByName = devices
            .filter { !it.goodsName.isNullOrBlank() && it.key.isNotBlank() }
            .groupBy { it.goodsName!! }
            .mapNotNull { (name, list) ->
                val keys = list.map { it.key }.distinct()
                if (keys.size == 1) name to keys.single() else null
            }
            .toMap()

        fun resolveKey(record: OrderRecord): String {
            if (record.deviceKey.isNotBlank() && record.deviceKey in deviceByKey) return record.deviceKey
            if (record.deviceKey.isNotBlank() && record.deviceKey != record.goodsName) return record.deviceKey
            return keyByName[record.goodsName] ?: record.deviceKey.ifBlank { record.goodsName }
        }

        return records.groupBy(::resolveKey).mapValues { (_, list) ->
            DeviceUsage(
                count = list.size,
                lastUsedAt = list.filter { !it.timeUnknown && it.completedAt > 0L }
                    .maxOfOrNull { it.completedAt },
                totalYuan = list.mapNotNull { it.paidYuan }.sum(),
            )
        }
    }

    /** 提取饮水高峰时段与月度环比变化 */
    fun computeHabit(
        records: List<OrderRecord>,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): HabitSummary {
        val timed = records.filter { !it.timeUnknown && it.completedAt > 0L }
        if (timed.isEmpty()) return HabitSummary(peakPeriodLabel = null, monthDeltaYuan = null)

        val buckets = linkedMapOf(
            "清晨 06:00–09:00" to 0,
            "上午 09:00–12:00" to 0,
            "午间 12:00–14:00" to 0,
            "下午 14:00–18:00" to 0,
            "晚间 18:00–23:00" to 0,
            "深夜 23:00–06:00" to 0,
        )
        timed.forEach { rec ->
            val hour = Instant.ofEpochMilli(rec.completedAt).atZone(zone).hour
            val label = when (hour) {
                in 6..8 -> "清晨 06:00–09:00"
                in 9..11 -> "上午 09:00–12:00"
                in 12..13 -> "午间 12:00–14:00"
                in 14..17 -> "下午 14:00–18:00"
                in 18..22 -> "晚间 18:00–23:00"
                else -> "深夜 23:00–06:00"
            }
            buckets[label] = (buckets[label] ?: 0) + 1
        }
        val peak = buckets.maxByOrNull { it.value }?.takeIf { it.value >= 2 }?.key

        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val thisMonthStart = today.withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val prevMonthStart = today.withDayOfMonth(1).minusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val thisMonthYuan = timed.filter { it.completedAt >= thisMonthStart }.mapNotNull { it.paidYuan }.sum()
        val prevMonthOrders = timed.filter { it.completedAt in prevMonthStart until thisMonthStart }
        val prevMonthPrices = prevMonthOrders.mapNotNull { it.paidYuan }
        val delta = if (prevMonthPrices.isNotEmpty()) thisMonthYuan - prevMonthPrices.sum() else null

        return HabitSummary(peakPeriodLabel = peak, monthDeltaYuan = delta)
    }
}
