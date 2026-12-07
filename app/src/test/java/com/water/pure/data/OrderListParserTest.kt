package com.water.pure.data

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OrderListParserTest {
    @Test fun parsesTopLevelArrayAndWrappedContainers() {
        val payloads = listOf(
            """[{"orderNo":"A","payPrice":"0.20"}]""",
            """{"items":[{"orderNo":"A","payPrice":"0.20"}]}""",
            """{"records":[{"orderNo":"A","payPrice":"0.20"}]}""",
            """{"list":[{"orderNo":"A","payPrice":"0.20"}]}""",
            """{"rows":[{"orderNo":"A","payPrice":"0.20"}]}""",
            """{"data":[{"orderNo":"A","payPrice":"0.20"}]}""",
        )
        for (json in payloads) {
            val parsed = WaterRepository.parseOrderList(JsonParser.parseString(json))
            assertEquals(0, parsed.skippedRows)
            assertEquals(listOf("A"), parsed.items.map { it.orderNo })
        }
    }

    @Test fun skipsDamagedRowsWithoutAbortingSyncAndCoercesNumericStrings() {
        val json = """
            {
              "items": [
                null,
                "not-an-object",
                {"orderNo": "O1", "id": 99, "payPrice": 0.3, "machineName": "一楼直饮水"},
                {"orderNo": "O2", "orderStatus": "not-an-int"}
              ]
            }
        """.trimIndent()
        val parsed = WaterRepository.parseOrderList(JsonParser.parseString(json))
        assertEquals(3, parsed.skippedRows)
        assertEquals(1, parsed.items.size)
        val row = parsed.items.single()
        assertEquals("O1", row.orderNo)
        assertEquals("99", row.id)
        assertEquals("0.3", row.payPrice)
        assertEquals("一楼直饮水", row.machineName)
    }

    @Test fun handlesNullAndRejectsUnrecognizedShape() {
        val empty = WaterRepository.parseOrderList(null)
        assertEquals(0, empty.items.size)
        assertEquals(0, empty.skippedRows)

        assertThrows(IllegalStateException::class.java) {
            WaterRepository.parseOrderList(JsonParser.parseString("""{"unknown":123}"""))
        }
    }
}
