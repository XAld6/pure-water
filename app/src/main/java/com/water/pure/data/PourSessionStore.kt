package com.water.pure.data

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonParser
import java.util.UUID

/** 持久化未完成的接水会话。每次更新只操作指定会话，不假设它是最新一条。 */
class PourSessionStore internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("pour_sessions", Context.MODE_PRIVATE))

    private val gson = Gson()

    @Synchronized
    fun sessions(scope: String): List<PourSession> {
        val raw = runCatching { prefs.getString(key(scope), null) }.getOrNull() ?: return emptyList()
        val array = runCatching { JsonParser.parseString(raw) }
            .getOrNull()
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?: return emptyList()
        return array.mapNotNull { element ->
            val row = element.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            fun text(name: String): String? = row.get(name)
                ?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }

            val deviceKey = text("deviceKey").orEmpty()
            val orderNo = text("orderNo")
            if (deviceKey.isBlank() && orderNo == null) return@mapNotNull null
            val attemptId = text("attemptId")
            val settlementOrderId = text("settlementOrderId")
            // 旧版没有提交标记。有订单号时无法断定它是否已请求过结算。
            val legacyUncertain = attemptId == null && orderNo != null && !row.has("settlementStarted")
            PourSession(
                deviceKey = deviceKey,
                deviceName = text("deviceName") ?: "饮水设备",
                startedAt = text("startedAt")?.toLongOrNull()?.takeIf { it > 0 } ?: 0L,
                orderNo = orderNo,
                skuId = text("skuId"),
                phase = PourSession.Phase.entries.find { it.name == text("phase") }
                    ?: PourSession.Phase.STARTING,
                durationSeconds = text("durationSeconds")?.toLongOrNull()?.coerceAtLeast(0) ?: 0L,
                attemptId = attemptId,
                settlementStarted = settlementOrderId != null || legacyUncertain ||
                    (row.has("settlementStarted") && text("settlementStarted") != "false"),
                settlementOrderId = settlementOrderId,
            )
        }.distinctBy { it.localId }.sortedByDescending { it.startedAt }.take(MAX_SESSIONS)
    }

    fun active(scope: String, now: Long = System.currentTimeMillis()): PourSession? =
        sessions(scope).firstOrNull { it.mayStillBeRunning(now) }

    fun find(scope: String, localId: String): PourSession? =
        sessions(scope).firstOrNull { it.localId == localId }

    fun requireNoActive(scope: String) = requireNoActive(active(scope))

    private fun requireNoActive(active: PourSession?) {
        if (active != null) {
            throw AppError.Business("「${active.deviceName}」的接水可能还没结束，请先在机旁确认停水")
        }
    }

    /** 启动请求发出前，必须确认本地能保存会话。 */
    @Synchronized
    fun begin(scope: String, deviceKey: String, deviceName: String): PourSession {
        val now = System.currentTimeMillis()
        val previous = sessions(scope)
        requireNoActive(previous.firstOrNull { it.mayStillBeRunning(now) })
        val session = PourSession(deviceKey, deviceName, now, attemptId = UUID.randomUUID().toString())
        persist(scope, (listOf(session) + previous).take(MAX_SESSIONS), previous)
        return session
    }

    @Synchronized
    fun attachOrder(scope: String, localId: String, orderNo: String, skuId: String): PourSession =
        update(scope, localId) {
            check(it.phase == PourSession.Phase.STARTING && it.orderNo == null)
            it.copy(orderNo = orderNo, skuId = skuId, phase = PourSession.Phase.RUNNING)
        }

    @Synchronized
    fun markStopped(scope: String, localId: String, durationSeconds: Long): PourSession =
        update(scope, localId) {
            check(it.phase == PourSession.Phase.RUNNING)
            it.copy(
                phase = PourSession.Phase.STOPPED_UNSETTLED,
                durationSeconds = durationSeconds.coerceAtLeast(it.durationSeconds),
            )
        }

    /** 必须先保存提交标记。已知账单编号时只允许读详情，不再次提交。 */
    @Synchronized
    fun startSettlement(scope: String, localId: String): PourSession = update(scope, localId) {
        if (!it.canContinueSettlement) {
            val message = if (it.settlementUncertain) {
                "结算状态未知，请先核对订单，不要重复结算"
            } else {
                "尚未确认停水或缺少订单号，请到设备旁或官方客户端核对"
            }
            throw AppError.Business(message)
        }
        it.copy(settlementStarted = true)
    }

    @Synchronized
    fun recordSettlementOrder(scope: String, localId: String, orderId: String): PourSession =
        update(scope, localId) {
            check(it.settlementStarted && orderId.isNotBlank())
            it.copy(settlementOrderId = orderId)
        }

    @Synchronized
    fun resolve(scope: String, localId: String) {
        val previous = sessions(scope)
        val remaining = previous.filterNot { it.localId == localId }
        if (remaining.size != previous.size) persist(scope, remaining, previous)
    }

    private fun update(scope: String, localId: String, transform: (PourSession) -> PourSession): PourSession {
        val previous = sessions(scope)
        val index = previous.indexOfFirst { it.localId == localId }
        if (index == -1) throw AppError.Business("这笔接水会话已变化，请刷新后再试")
        val updated = transform(previous[index])
        if (updated != previous[index]) {
            persist(scope, previous.toMutableList().apply { this[index] = updated }, previous)
        }
        return updated
    }

    private fun persist(scope: String, next: List<PourSession>, previous: List<PourSession>) {
        val committed = runCatching { prefs.edit().putString(key(scope), gson.toJson(next)).commit() }
            .getOrDefault(false)
        if (!committed) {
            // commit 返回 false 时可能已经改了内存值，恢复之前的状态以免界面误报成功。
            runCatching { prefs.edit().putString(key(scope), gson.toJson(previous)).commit() }
            throw AppError.Business("未能保存接水记录，请检查存储空间后重试；若已启动，请到机旁核对")
        }
    }

    private fun key(scope: String) = "sessions_$scope"

    private companion object {
        const val MAX_SESSIONS = 10
    }
}
