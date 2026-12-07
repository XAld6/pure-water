package com.water.pure.data

import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LenientTypeAdapterFactoryTest {
    private val emptyType = object : TypeToken<ApiEnvelope<EmptyData>>() {}.type
    private val deviceType = object : TypeToken<ApiEnvelope<DeviceItem>>() {}.type

    @Test fun emptyDataToleratesNullObjectArrayAndPrimitives() {
        val payloads = listOf(
            """{"code":0,"data":null}""",
            """{"code":0,"data":{}}""",
            """{"code":0,"data":[]}""",
            """{"code":0,"data":"ok"}""",
            """{"code":0,"data":123}""",
            """{"code":0,"data":{"nested":[1,2,3]}}""",
        )
        for (json in payloads) {
            val envelope: ApiEnvelope<EmptyData> = WaterRepository.lenientGson.fromJson(json, emptyType)
            assertEquals(0, envelope.code)
            assertNotNull(envelope.data)
        }
    }

    @Test fun stringFieldsCoerceNumbersBooleansAndSkipObjects() {
        val json = """
            {
              "code": 0,
              "data": {
                "goodsId": 12345,
                "goodsName": true,
                "shopName": {"unexpected": "object"},
                "orgName": ["unexpected", "array"]
              }
            }
        """.trimIndent()
        val envelope: ApiEnvelope<DeviceItem> = WaterRepository.lenientGson.fromJson(json, deviceType)
        val device = envelope.requireData()
        assertEquals("12345", device.goodsId)
        assertEquals("true", device.goodsName)
        assertNull(device.shopName)
        assertNull(device.orgName)
    }
}
