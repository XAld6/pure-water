package com.water.pure.data

import java.util.Calendar
import java.util.Locale

/**
 * 消费统计引擎（纯函数，不依赖 Android，可直接单测）。
 *
 * 设计动机来自真实用户反馈：
 * 「我想看到每次我的使用了多少钱的水，而不是账户余额」
 * —— 用户真正关心的是「花了多少」，而非「还剩多少」。
 */
object Stats {

    enum class Range(val label: String) {
        TODAY("今日"),
        WEEK("近7天"),
        MONTH("本月"),
        YEAR("本年"),
        ALL("全部"),
    }

    data class Summary(
        val count: Int,
        val totalYuan: Double,
        val knownPrices: Int,
        val avgYuan: Double,
        val maxYuan: Double,
        val totalSeconds: Long,
        /** 估算总水量（升）；一条都估不出来时为 null */
        val totalLiters: Double?,
        /** 有多少条参与水量估算（用于告诉用户「估算自 N 条」） */
        val litersKnown: Int,
        /** 有多少条时间未知（只可能出现在「全部」范围） */
        val timeUnknown: Int,
    )

    /**
     * 按时间范围过滤。
     *
     * 时间未知的记录（[OrderRecord.timeUnknown]）无法归入任何一天，
     * 因此只在「全部」范围里出现 —— 避免它们污染「今日/本月」的统计。
     */
    fun filter(records: List<OrderRecord>, range: Range, now: Long = System.currentTimeMillis()): List<OrderRecord> {
        if (range == Range.ALL) return records
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val start = when (range) {
            Range.TODAY -> cal.apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            Range.WEEK -> cal.apply {
                add(Calendar.DAY_OF_YEAR, -6)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            Range.MONTH -> cal.apply {
                set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            Range.YEAR -> cal.apply {
                set(Calendar.MONTH, Calendar.JANUARY); set(Calendar.DAY_OF_MONTH, 1)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            Range.ALL -> 0L
        }
        return records.filter { !it.timeUnknown && it.completedAt >= start }
    }

    /**
     * 汇总统计。
     *
     * 水量估算按设备类型分别计价：
     * - 直饮水（默认）0.2 元/升
     * - 开水（设备名含「开水/热水」）0.3 元/升
     *
     * 【为什么改成部分估算】早期版本要求「所有记录都能估算」才给总数，
     * 只要有一条服务端同步来的记录没有原价（originPrice = "-"），整段水量统计就消失了。
     * 现在按能估算的记录累加，并在 [Summary.litersKnown] 里如实说明覆盖了多少条。
     */
    fun summarize(
        records: List<OrderRecord>,
        normalRate: Double,
        hotRate: Double,
    ): Summary {
        val prices = records.mapNotNull { it.paidYuan }
        val total = prices.sum()
        val seconds = records.sumOf { it.durationSeconds }
        val volumes = records.mapNotNull { record ->
            val rate = if (SettingsStore.isHotWater(record.goodsName)) hotRate else normalRate
            BillingValues.estimatedLiters(record.originPrice, rate)
        }
        return Summary(
            count = records.size,
            totalYuan = total,
            knownPrices = prices.size,
            avgYuan = if (prices.isEmpty()) 0.0 else total / prices.size,
            maxYuan = prices.maxOrNull() ?: 0.0,
            totalSeconds = seconds,
            totalLiters = volumes.takeIf { it.isNotEmpty() }?.sum(),
            litersKnown = volumes.size,
            timeUnknown = records.count { it.timeUnknown },
        )
    }

    /**
     * 按设备聚合，找出最常用的设备。
     *
     * 服务端同步记录只有 `machineName`（无 `goodsId`），本地结算记录有 `goodsId`。
     * 当已知设备列表或本地记录中某个设备名唯一对应一台设备时，将两者归一并优先展示别名。
     */
    fun byDevice(
        records: List<OrderRecord>,
        devices: List<DeviceItem> = emptyList(),
    ): List<DeviceStat> {
        val deviceByKey = devices.filter { it.key.isNotBlank() }.associateBy { it.key }
        val keyByDeviceName = devices
            .filter { !it.goodsName.isNullOrBlank() && it.key.isNotBlank() }
            .groupBy { it.goodsName!! }
            .mapNotNull { (name, list) ->
                val keys = list.map { it.key }.distinct()
                if (keys.size == 1) name to keys.single() else null
            }
            .toMap()
        val inferredKeyByName = records
            .filter { it.deviceKey.isNotBlank() && it.deviceKey != it.goodsName && it.goodsName.isNotBlank() }
            .groupBy { it.goodsName }
            .mapNotNull { (name, list) ->
                val keys = list.map { it.deviceKey }.distinct()
                if (keys.size == 1) name to keys.single() else null
            }
            .toMap()

        fun canonicalKey(record: OrderRecord): String {
            if (record.deviceKey.isNotBlank() && record.deviceKey in deviceByKey) return record.deviceKey
            if (record.deviceKey.isNotBlank() && record.deviceKey != record.goodsName) return record.deviceKey
            return keyByDeviceName[record.goodsName]
                ?: inferredKeyByName[record.goodsName]
                ?: record.deviceKey.ifBlank { record.goodsName }
        }

        return records.groupBy(::canonicalKey)
            .map { (key, list) ->
                DeviceStat(
                    deviceKey = key,
                    deviceName = deviceByKey[key]?.displayName ?: list.first().goodsName,
                    count = list.size,
                    totalYuan = list.mapNotNull { it.paidYuan }.sum(),
                    totalSeconds = list.sumOf { it.durationSeconds },
                )
            }
            .sortedByDescending { it.count }
    }

    /** 最近 7 天每日消费与水量，用于趋势图 */
    fun last7Days(
        records: List<OrderRecord>,
        now: Long = System.currentTimeMillis(),
        normalRate: Double = SettingsStore.DEFAULT_NORMAL_PRICE.toString().toDouble(),
        hotRate: Double = SettingsStore.DEFAULT_HOT_PRICE.toString().toDouble(),
    ): List<DayStat> {
        val cal = Calendar.getInstance()
        val days = (6 downTo 0).map { offset ->
            cal.timeInMillis = now
            cal.add(Calendar.DAY_OF_YEAR, -offset)
            val start = cal.apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val end = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
            val dayRecords = records.filter { !it.timeUnknown && it.completedAt in start until end }
            val liters = dayRecords.mapNotNull { record ->
                val rate = if (SettingsStore.isHotWater(record.goodsName)) hotRate else normalRate
                BillingValues.estimatedLiters(record.originPrice, rate)
            }.sum()
            DayStat(
                startMillis = start,
                label = String.format(Locale.ROOT, "%d/%d", cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH)),
                count = dayRecords.size,
                totalYuan = dayRecords.mapNotNull { it.paidYuan }.sum(),
                estimatedLiters = liters,
            )
        }
        return days
    }

    data class DeviceStat(
        val deviceKey: String,
        val deviceName: String,
        val count: Int,
        val totalYuan: Double,
        val totalSeconds: Long,
    )

    data class DayStat(
        val startMillis: Long,
        val label: String,
        val count: Int,
        val totalYuan: Double,
        val estimatedLiters: Double = 0.0,
    )
}
