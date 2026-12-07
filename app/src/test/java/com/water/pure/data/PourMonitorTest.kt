package com.water.pure.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 接水结束判定。
 *
 * 这些用例锁死三条「绝对不能回退」的规则：
 *  1. identify 缺失或不是订单号时，**不能**首轮就判失败（否则接水功能整体不可用）；
 *  2. 终态码交替时不能活锁到超时；
 *  3. 弱证据路径也必须能走到 READY_TO_CONFIRM（结算始终用本地订单号，不会错单）。
 */
class PourMonitorTest {

    private fun monitor(orderNo: String = "ORD-1") = PourMonitor(orderNo)

    @Test fun blankOrderNoIsRejected() {
        assertThrowsIllegalArgument { PourMonitor("") }
        assertThrowsIllegalArgument { PourMonitor("   ") }
        assertThrowsIllegalArgument { PourMonitor(null) }
    }

    /** 强证据：identify 命中订单号，连续两次相同终态即可结算 */
    @Test fun strongEvidenceNeedsTwoIdenticalStoppedStates() {
        val m = monitor()
        assertEquals(PourMonitor.Decision.WAIT, m.observe(2, "ORD-1"))
        assertEquals(PourMonitor.Decision.WAIT, m.observe(3, "ORD-1"))
        assertEquals(PourMonitor.Decision.READY_TO_CONFIRM, m.observe(3, "ORD-1"))
        assertFalse(m.isWeakEvidence)
    }

    /** 终态码交替（3,4,3,4…）不能活锁：兜底阈值内必须放行 */
    @Test fun alternatingTerminalCodesStillConverge() {
        val m = monitor()
        var decision = PourMonitor.Decision.WAIT
        var i = 0
        while (decision == PourMonitor.Decision.WAIT && i < 20) {
            decision = m.observe(if (i % 2 == 0) 3 else 4, "ORD-1")
            i++
        }
        assertEquals(PourMonitor.Decision.READY_TO_CONFIRM, decision)
        assertTrue("不应等到超时才放行（实际轮数=$i）", i <= 10)
    }

    /** identify 缺失：首轮绝不能判失败，连续 3 次非运行后放行并标记弱证据 */
    @Test fun missingIdentityUsesWeakEvidenceAndNeverFailsFirstRound() {
        val m = monitor()
        val first = m.observe(3, null)
        assertEquals("identify 缺失时首轮不能直接失败", PourMonitor.Decision.WAIT, first)
        assertEquals(PourMonitor.Decision.WAIT, m.observe(3, null))
        assertEquals(PourMonitor.Decision.READY_TO_CONFIRM, m.observe(3, null))
        assertTrue(m.isWeakEvidence)
    }

    /** identify 是设备号而不是订单号：同样走弱证据，而不是首轮失败 */
    @Test fun deviceIdentityIsTreatedAsWeakEvidenceNotFailure() {
        val m = monitor()
        assertEquals(PourMonitor.Decision.WAIT, m.observe(3, "867400000000001"))
        assertEquals(PourMonitor.Decision.WAIT, m.observe(3, "867400000000001"))
        assertEquals(PourMonitor.Decision.READY_TO_CONFIRM, m.observe(3, "867400000000001"))
        assertTrue(m.isWeakEvidence)
    }

    /** 设备在服务别人的订单且仍在出水：继续等，但有上限 */
    @Test fun foreignRunningEventuallyAsksUserToCheckAtDevice() {
        val m = monitor()
        var decision = PourMonitor.Decision.WAIT
        var rounds = 0
        while (decision == PourMonitor.Decision.WAIT && rounds < 40) {
            decision = m.observe(2, "OTHER-ORDER")
            rounds++
        }
        assertEquals(PourMonitor.Decision.CHECK_AT_DEVICE, decision)
        assertTrue("不应无限等待（实际轮数=$rounds）", rounds <= 13)
    }

    /** 设备停水后即使 identify 是别人的，也按弱证据放行（一次只服务一笔订单） */
    @Test fun foreignIdentityButStoppedFallsBackToWeakEvidence() {
        val m = monitor()
        assertEquals(PourMonitor.Decision.WAIT, m.observe(2, "OTHER"))
        assertEquals(PourMonitor.Decision.WAIT, m.observe(3, "OTHER"))
        assertEquals(PourMonitor.Decision.WAIT, m.observe(3, "OTHER"))
        assertEquals(PourMonitor.Decision.READY_TO_CONFIRM, m.observe(3, "OTHER"))
    }

    /** 网络抖动：状态缺失要连续 5 次才判失败，且中途恢复要清零 */
    @Test fun missingStatusToleratesJitterButNotPermanentFailure() {
        val m = monitor()
        repeat(4) { assertEquals(PourMonitor.Decision.WAIT, m.observe(null, null)) }
        assertEquals(PourMonitor.Decision.CHECK_AT_DEVICE, m.observe(null, null))

        val m2 = monitor()
        repeat(4) { m2.observe(null, null) }
        // 恢复一次正常观测，缺失计数必须清零
        assertEquals(PourMonitor.Decision.WAIT, m2.observe(2, "ORD-1"))
        repeat(4) { assertEquals(PourMonitor.Decision.WAIT, m2.observe(null, null)) }
    }

    /** 出水期间不应误判为结束 */
    @Test fun runningNeverConfirms() {
        val m = monitor()
        repeat(30) { assertEquals(PourMonitor.Decision.WAIT, m.observe(2, "ORD-1")) }
    }

    /** 停水后又重新出水（例如同一订单续接）不能直接结算 */
    @Test fun restartAfterStopResetsStreak() {
        val m = monitor()
        m.observe(3, null)
        m.observe(3, null)
        assertEquals(PourMonitor.Decision.WAIT, m.observe(2, null))
        assertEquals(0, m.stoppedStreak())
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        try {
            block()
            throw AssertionError("应当抛出 IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // ok
        }
    }
}
