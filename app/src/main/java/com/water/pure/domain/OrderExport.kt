package com.water.pure.domain

import com.water.pure.data.BillingValues
import com.water.pure.data.DeviceItem
import com.water.pure.data.OrderRecord
import com.water.pure.data.SettingsStore
import com.water.pure.data.Stats
import com.water.pure.util.DateFormats
import com.water.pure.util.DurationFormat
import java.time.ZoneId
import java.util.Locale

/**
 * 账单导出与电子凭证格式化（纯函数，无 Android 依赖）。
 *
 * - CSV 采用 UTF-8 BOM 头，保证 Excel / Numbers / WPS 直接打开中文不乱码；
 * - 对以 `=`, `+`, `-`, `@` 开头的字段进行公式注入防御转义。
 */
object OrderExport {

    private const val UTF8_BOM = "\uFEFF"

    fun toCsv(
        records: List<OrderRecord>,
        normalRate: Double,
        hotRate: Double,
        devices: List<DeviceItem> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String {
        val aliasByKey = devices.filter { it.key.isNotBlank() }.associate { it.key to it.displayName }
        return buildString {
            append(UTF8_BOM)
            appendLine("完成时间,设备名称,订单号,实付(元),原价(元),小票抵扣(元),积分抵扣(元),接水时长(秒),估算水量(升)")
            for (order in records) {
                val timeText = if (order.timeUnknown) "时间未知" else DateFormats.formatDateTime(order.completedAt, zone)
                val displayName = aliasByKey[order.deviceKey] ?: order.goodsName
                val rate = if (SettingsStore.isHotWater(order.goodsName)) hotRate else normalRate
                val liters = BillingValues.estimatedLiters(order.originPrice, rate)
                    ?.let { "%.2f".format(Locale.ROOT, it) } ?: ""
                val cols = listOf(
                    timeText,
                    displayName,
                    order.orderNo,
                    order.paidYuan?.let { "%.2f".format(Locale.ROOT, it) } ?: "",
                    if (order.originPrice == "-") "" else order.originPrice,
                    if (order.ticketCost == "-") "" else order.ticketCost,
                    if (order.integralCost == "-") "" else order.integralCost,
                    if (order.durationSeconds > 0) order.durationSeconds.toString() else "",
                    liters,
                )
                appendLine(cols.joinToString(",") { escapeCsv(it) })
            }
        }
    }

    fun toReceiptText(
        order: OrderRecord,
        normalRate: Double,
        hotRate: Double,
        displayName: String = order.goodsName,
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = buildString {
        appendLine("纯净饮水 · 消费凭证")
        appendLine("设备：$displayName")
        appendLine("实付：${order.paidYuan?.let { "¥%.2f".format(Locale.ROOT, it) } ?: "待确认"}")
        if (order.originPrice != "-") appendLine("原价：¥${order.originPrice}")
        if (order.ticketCost != "-") appendLine("小票抵扣：¥${order.ticketCost}")
        if (order.integralCost != "-") appendLine("积分抵扣：¥${order.integralCost}")
        if (order.durationSeconds > 0) {
            appendLine("时长：${DurationFormat.formatDuration(order.durationSeconds)}")
        }
        val rate = if (SettingsStore.isHotWater(order.goodsName)) hotRate else normalRate
        BillingValues.estimatedLiters(order.originPrice, rate)?.let { liters ->
            appendLine("估算水量：约 %.2f 升".format(Locale.ROOT, liters))
        }
        appendLine(
            if (order.timeUnknown) "时间：未知"
            else "时间：${DateFormats.formatDateTime(order.completedAt, zone)}",
        )
        append("订单号：${order.orderNo}")
    }

    fun toPeriodSummaryText(
        rangeLabel: String,
        summary: Stats.Summary,
        topDevice: Stats.DeviceStat?,
    ): String = buildString {
        appendLine("纯净饮水 · ${rangeLabel}消费简报")
        appendLine("总花费：¥%.2f（${summary.knownPrices}/${summary.count} 笔有金额）".format(Locale.ROOT, summary.totalYuan))
        if (summary.knownPrices > 0) {
            appendLine("单次均值：¥%.2f · 单次最高：¥%.2f".format(Locale.ROOT, summary.avgYuan, summary.maxYuan))
        }
        summary.totalLiters?.let {
            appendLine("估算水量：约 %.1f 升".format(Locale.ROOT, it))
        }
        if (summary.totalSeconds > 0) {
            appendLine("累计时长：${DurationFormat.formatDuration(summary.totalSeconds)}")
        }
        topDevice?.let {
            append("最常使用：${it.deviceName}（${it.count} 次，¥%.2f）".format(Locale.ROOT, it.totalYuan))
        }
    }.trimEnd()

    internal fun escapeCsv(raw: String): String {
        val guarded = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            "'$raw"
        } else {
            raw
        }
        val needsQuotes = guarded.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"${guarded.replace("\"", "\"\"")}\"" else guarded
    }
}
