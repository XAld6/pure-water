package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 订单历史的容错编解码。
 *
 * 核心回归点：**单条脏数据不能清空历史，也不能让写入失败**。
 */
class OrderCodecTest {

    private fun record(
        no: String,
        at: Long = 1_700_000_000_000L,
        payPrice: String? = null,
        timeUnknown: Boolean = false,
        goods: String = "直饮水",
    ) = OrderRecord(
        orderNo = no,
        orderId = "id-$no",
        deviceKey = "dev-$no",
        goodsName = goods,
        originPrice = "0.30",
        ticketCost = "0.10",
        integralCost = "-",
        completedAt = at,
        durationSeconds = 42L,
        payPrice = payPrice,
        timeUnknown = timeUnknown,
    )

    @Test fun parseNeverThrowsAndSkipsOnlyUnusableRows() {
        val raw = """
            [
              {"orderNo":"A","goodsName":"直饮水","completedAt":1700000000000,"originPrice":"0.30"},
              {"goodsName":"没有订单号的脏行"},
              {"orderNo":"B","goodsName":"开水","completedAt":"不是数字"},
              "根本不是对象",
              null,
              {"orderNo":"C","goodsName":"直饮水","completedAt":1700000001000}
            ]
        """.trimIndent()

        val parsed = OrderCodec.parse(raw)
        assertEquals(listOf("C", "A", "B"), parsed.map { it.orderNo })

        // 时间解析失败不丢记录，只标记未知
        val b = parsed.first { it.orderNo == "B" }
        assertTrue(b.timeUnknown)
        assertEquals(0L, b.completedAt)
    }

    @Test fun parseToleratesGarbageInput() {
        assertEquals(emptyList<OrderRecord>(), OrderCodec.parse(null))
        assertEquals(emptyList<OrderRecord>(), OrderCodec.parse(""))
        assertEquals(emptyList<OrderRecord>(), OrderCodec.parse("   "))
        assertEquals(emptyList<OrderRecord>(), OrderCodec.parse("不是 JSON"))
        assertEquals(emptyList<OrderRecord>(), OrderCodec.parse("{\"orderNo\":\"A\"}"))
        assertEquals(emptyList<OrderRecord>(), OrderCodec.parse("["))
    }

    @Test fun oneBadRowDoesNotWipeTheRestOfHistory() {
        val good = OrderCodec.encode(listOf(record("A"), record("B")))
        // 插入一条「JSON 结构合法、但字段类型错误」的行：orderNo 是对象而不是字符串。
        // 严格解析实现会在这里整段抛异常 → 历史清空；容错实现只丢这一行。
        val corrupted = good.replaceFirst("[", """[{"orderNo":{"nested":1}},""")
        val parsed = OrderCodec.parse(corrupted)
        assertEquals("坏行只丢自己", 2, parsed.size)
    }

    @Test fun roundTripKeepsFieldsIncludingTimeUnknown() {
        val original = listOf(record("A", payPrice = "0.20"), record("B", timeUnknown = true))
        val parsed = OrderCodec.parse(OrderCodec.encode(original))
        assertEquals(2, parsed.size)
        val b = parsed.first { it.orderNo == "B" }
        assertTrue(b.timeUnknown)
        assertEquals(0.20, parsed.first { it.orderNo == "A" }.paidYuan!!, 1e-9)
    }

    @Test fun normalizeDeduplicatesSortsAndTruncates() {
        val list = listOf(
            record("old", at = 1_000L),
            record("new", at = 9_000L),
            record("dup", at = 5_000L),
            record("dup", at = 7_000L),
            record("unknown", timeUnknown = true),
            record("", at = 8_000L),
        )
        val normalized = OrderCodec.normalize(list)
        assertEquals(listOf("new", "dup", "old", "unknown"), normalized.map { it.orderNo })

        val many = (1..600).map { record("N$it", at = it.toLong()) }
        assertEquals(OrderCodec.MAX_HISTORY, OrderCodec.normalize(many).size)
    }

    @Test fun mergeKeepsLocalDetailAndFillsMissingPayPrice() {
        val local = listOf(record("A", payPrice = null))
        val remote = listOf(
            record("A", payPrice = "0.25", goods = "服务端名字"),
            record("B", payPrice = "0.40"),
        )
        val merged = OrderCodec.merge(local, remote)
        assertEquals(setOf("A", "B"), merged.map { it.orderNo }.toSet())

        val a = merged.first { it.orderNo == "A" }
        assertEquals("本地明细优先", "直饮水", a.goodsName)
        assertEquals("0.25", a.payPrice)
    }

    @Test fun mergeFillsUnknownTimeAndInvalidPriceWithoutDroppingDetails() {
        val local = record("A", payPrice = "-", timeUnknown = true)
        val remote = record("A", at = 7_000L, payPrice = "0.42", goods = "服务端名字")
        val merged = OrderCodec.merge(listOf(local), listOf(remote)).single()
        assertFalse(merged.timeUnknown)
        assertEquals(7_000L, merged.completedAt)
        assertEquals("0.42", merged.payPrice)
        assertEquals(local.goodsName, merged.goodsName)
        assertEquals(local.durationSeconds, merged.durationSeconds)
    }

    @Test fun mergeDoesNotOverwriteKnownLocalPayPrice() {
        val merged = OrderCodec.merge(listOf(record("A", payPrice = "0.11")), listOf(record("A", payPrice = "0.99")))
        assertEquals("0.11", merged.first { it.orderNo == "A" }.payPrice)
    }

    @Test fun adoptLegacyReplacesSummaryShapedRows() {
        val legacy = listOf(
            // 早期把服务端摘要直接写成订单行的特征：时长 0、deviceKey=商品名、原价=小票抵扣
            OrderRecord(
                orderNo = "A", orderId = "A", deviceKey = "直饮水", goodsName = "直饮水",
                originPrice = "0.30", ticketCost = "0.30", integralCost = "-",
                completedAt = 1_000L, durationSeconds = 0L,
            ),
            // 不是摘要行：保留本地，只补实付
            record("B"),
        )
        val incoming = listOf(
            record("A", at = 2_000L, payPrice = "0.30"),
            record("B", at = 2_000L, payPrice = "0.15"),
        )
        val adopted = OrderCodec.adoptLegacy(legacy, incoming)
        assertEquals(2, adopted.size)
        assertEquals(2_000L, adopted.first { it.orderNo == "A" }.completedAt)
        assertEquals(42L, adopted.first { it.orderNo == "A" }.durationSeconds)
        assertEquals("0.15", adopted.first { it.orderNo == "B" }.payPrice)
    }

    @Test fun adoptLegacyDropsRowsServerNoLongerKnows() {
        val adopted = OrderCodec.adoptLegacy(listOf(record("GONE")), listOf(record("A")))
        assertTrue(adopted.isEmpty())
    }

    @Test fun missingOptionalFieldsFallBackInsteadOfThrowing() {
        val parsed = OrderCodec.parse("""[{"orderNo":"A"}]""")
        assertEquals(1, parsed.size)
        val row = parsed.first()
        assertEquals("饮水设备", row.goodsName)
        assertEquals("-", row.originPrice)
        assertNull(row.paidYuan)
        // 没有 completedAt 字段 → 无法归入任何一天，标记为时间未知而不是丢弃
        assertTrue(row.timeUnknown)
    }
}
