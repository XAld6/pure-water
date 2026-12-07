package com.water.pure.data

import org.junit.Assert.*
import org.junit.Test

class ModelTest {
    @Test fun onlyExplicitSuccessCodesPermitData() {
        for (code in listOf(0, 200)) assertEquals("ok", ApiEnvelope(code = code, data = "ok").requireData())
        for (code in listOf(null, 400)) {
            assertThrows(AppError.Business::class.java) { ApiEnvelope(code = code, data = "ignored").requireData() }
        }
        assertThrows(AppError.SessionExpired::class.java) { ApiEnvelope(code = 2, data = "old").requireData() }
    }

    @Test fun discountsDoNotDeterminePaidAmountOrVolume() {
        val record = OrderRecord("n", "i", "device", "开水", "0.30", "0.10", "-", completedAt = 1L)
        assertNull(record.paidYuan)
        assertEquals(0.0, record.copy(payPrice = "0").paidYuan!!, 0.00001)
        assertEquals(1.0, record.toPourResult().estimateLiters(0.20, 0.30)!!, 0.00001)
    }

    @Test fun aliasDoesNotChangeSourceOrIdentity() {
        val device = DeviceItem(goodsId = "", id = "1", goodsName = "开水机", alias = "楼下")
        assertEquals("1", device.key)
        assertEquals("楼下", device.displayName)
        assertEquals("开水机", device.copy(alias = null).displayName)
    }

    @Test fun resumeTimeoutStillAllowsObservingStoppedDevice() {
        assertFalse(WaterRepository.shouldTimeoutWait(WaterRepository.MAX_POUR_SECONDS, stoppedStreak = 0))
        assertTrue(WaterRepository.shouldTimeoutWait(WaterRepository.MAX_POUR_SECONDS + 1, stoppedStreak = 0))
        assertFalse(WaterRepository.shouldTimeoutWait(WaterRepository.MAX_POUR_SECONDS + 120, stoppedStreak = 1))
    }

    @Test fun syncReportMessageReflectsSkippedAndUnknownTime() {
        val msg = SyncReport(added = 2, skipped = 1, unknownTime = 3).message()
        assertTrue(msg.contains("已新增 2 条记录"))
        assertTrue(msg.contains("1 条异常或缺少订单号"))
        assertTrue(msg.contains("3 条时间未知"))
    }
}
