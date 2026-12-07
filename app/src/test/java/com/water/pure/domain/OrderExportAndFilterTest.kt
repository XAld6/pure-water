package com.water.pure.domain

import com.water.pure.data.DeviceItem
import com.water.pure.data.OrderRecord
import com.water.pure.data.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class OrderExportAndFilterTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun order(
        no: String,
        goods: String = "直饮水",
        deviceKey: String = "g-1",
        pay: String? = "0.20",
        origin: String = "0.20",
    ) = OrderRecord(
        orderNo = no,
        orderId = no,
        deviceKey = deviceKey,
        goodsName = goods,
        originPrice = origin,
        ticketCost = "0.10",
        integralCost = "-",
        completedAt = LocalDateTime.of(2026, 6, 15, 14, 30).atZone(zone).toInstant().toEpochMilli(),
        durationSeconds = 45L,
        payPrice = pay,
    )

    @Test fun csvIncludesUtf8BomAndGuardsFormulaInjection() {
        val devices = listOf(DeviceItem(goodsId = "g-1", goodsName = "直饮水", alias = "=SUM(A1)"))
        val csv = OrderExport.toCsv(
            records = listOf(order("ORD1001")),
            normalRate = 0.20,
            hotRate = 0.30,
            devices = devices,
            zone = zone,
        )
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("完成时间,设备名称,订单号"))
        assertTrue(csv.contains("'=SUM(A1)"))
        assertTrue(csv.contains("ORD1001,0.20,0.20,0.10,,45,1.00"))
    }

    @Test fun receiptAndPeriodSummaryFormatCleanly() {
        val receipt = OrderExport.toReceiptText(
            order = order("ORD2002"),
            normalRate = 0.20,
            hotRate = 0.30,
            displayName = "宿舍楼下",
            zone = zone,
        )
        assertTrue(receipt.contains("设备：宿舍楼下"))
        assertTrue(receipt.contains("实付：¥0.20"))
        assertTrue(receipt.contains("估算水量：约 1.00 升"))
        assertTrue(receipt.contains("订单号：ORD2002"))

        val summary = Stats.summarize(listOf(order("ORD2002")), 0.20, 0.30)
        val report = OrderExport.toPeriodSummaryText(
            rangeLabel = "本月",
            summary = summary,
            topDevice = Stats.DeviceStat("g-1", "宿舍楼下", 1, 0.20, 45L),
        )
        assertTrue(report.contains("本月消费简报"))
        assertTrue(report.contains("最常使用：宿舍楼下"))
    }

    @Test fun orderFilterMatchesAliasOrderNoAndDeviceKey() {
        val devices = listOf(
            DeviceItem(goodsId = "g-1", goodsName = "一楼饮水机", alias = "宿舍楼下"),
            DeviceItem(goodsId = "g-2", goodsName = "图书馆开水机"),
        )
        val list = listOf(
            order("ORD-111", goods = "一楼饮水机", deviceKey = "一楼饮水机"),
            order("ORD-222", goods = "图书馆开水机", deviceKey = "g-2"),
        )

        assertEquals(listOf("ORD-111"), OrderFilter.filter(list, "宿舍", null, devices).map { it.orderNo })
        assertEquals(listOf("ORD-222"), OrderFilter.filter(list, "222", null, devices).map { it.orderNo })
        assertEquals(listOf("ORD-111"), OrderFilter.filter(list, "", "g-1", devices).map { it.orderNo })
    }
}
