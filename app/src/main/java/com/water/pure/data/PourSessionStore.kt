package com.water.pure.data

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonParser

/**
 * 「已发起但尚未结算」的接水会话存储。
 *
 * 【替代了什么】
 * 早期版本只在 SharedPreferences 里存一个设备名（`pending_<scope>`），
 * 由此产生三个严重问题：
 *  1. 中断后不知道是哪笔订单 → 无法补结算，用户只能回官方 App；
 *  2. 标记永久残留 → `beginAttempt` 抛异常，后续所有接水被锁死；
 *  3. 「解除提醒」只清标记、不结算 → 用户以为没事了，实际可能欠费。
 *
 * 现在会话携带订单号/规格/时间，因此：
 *  - 会话仍然新鲜（15 分钟内）→ 视为设备可能还在出水，**继续阻塞**新的接水；
 *  - 会话已过期 → 不再阻塞，但仍保留在列表里供用户补结算或核对；
 *  - 补结算走 [WaterRepository.settleSession]，用订单号向服务端要账单。
 */
class PourSessionStore(context: Context) {

    private val prefs = context.getSharedPreferences("pour_sessions", Context.MODE_PRIVATE)
    private val gson = Gson()

    /** 所有未结算会话，新的在前。永不抛异常。 */
    @Synchronized
    fun sessions(scope: String): List<PourSession> {
        val raw = prefs.getString(key(scope), null) ?: return emptyList()
        val array = runCatching { JsonParser.parseString(raw) }
            .getOrNull()
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?: return emptyList()
        return array
            .mapNotNull { runCatching { gson.fromJson(it, PourSession::class.java) }.getOrNull() }
            .filter { it.deviceKey.isNotBlank() || !it.orderNo.isNullOrBlank() }
            .sortedByDescending { it.startedAt }
            .take(MAX_SESSIONS)
    }

    /** 仍然新鲜、可能还在出水的会话（会阻塞新的接水）。 */
    fun active(scope: String, now: Long = System.currentTimeMillis()): PourSession? =
        sessions(scope).firstOrNull { it.phase != PourSession.Phase.STOPPED_UNSETTLED && it.isFresh(now) }

    /**
     * 开始一次新的接水。
     *
     * @throws AppError.Business 仍有新鲜会话（设备可能还在出水）
     */
    @Synchronized
    fun begin(scope: String, deviceKey: String, deviceName: String): PourSession {
        val now = System.currentTimeMillis()
        active(scope, now)?.let {
            throw AppError.Business("「${it.deviceName}」的接水可能还没结束，请先在机旁确认停水")
        }
        // 过期会话不再阻塞，但保留下来让用户可以补结算
        val kept = sessions(scope).map {
            if (it.phase != PourSession.Phase.STOPPED_UNSETTLED) {
                it.copy(phase = PourSession.Phase.STOPPED_UNSETTLED)
            } else {
                it
            }
        }
        val session = PourSession(
            deviceKey = deviceKey,
            deviceName = deviceName,
            startedAt = now,
            phase = PourSession.Phase.STARTING,
        )
        persist(scope, (listOf(session) + kept).take(MAX_SESSIONS))
        return session
    }

    /** 解锁成功：把订单号与规格写进最新会话。写不进去也不影响接水本身。 */
    @Synchronized
    fun attachOrder(scope: String, orderNo: String, skuId: String?) {
        val list = sessions(scope)
        val newest = list.firstOrNull() ?: return
        val updated = newest.copy(
            orderNo = orderNo,
            skuId = skuId ?: newest.skuId,
            phase = PourSession.Phase.RUNNING,
        )
        persist(scope, listOf(updated) + list.drop(1))
    }

    /** 设备已停水，但本地尚未完成结算。 */
    @Synchronized
    fun markStopped(scope: String, durationSeconds: Long = 0L) {
        val list = sessions(scope)
        val newest = list.firstOrNull() ?: return
        val updated = newest.copy(
            phase = PourSession.Phase.STOPPED_UNSETTLED,
            durationSeconds = if (durationSeconds > 0) durationSeconds else newest.durationSeconds,
        )
        persist(scope, listOf(updated) + list.drop(1))
    }

    /**
     * 结束会话（结算完成 / 已确认服务端已结算 / 用户手动解除）。
     *
     * @param orderNo 指定要移除的订单；为 null 时移除最新一条
     */
    @Synchronized
    fun resolve(scope: String, orderNo: String? = null) {
        val list = sessions(scope)
        if (list.isEmpty()) return
        val remaining = if (orderNo == null) {
            list.drop(1)
        } else {
            list.filterNot { it.orderNo == orderNo }
        }
        persist(scope, remaining)
    }

    @Synchronized
    fun clear(scope: String) {
        runCatching { prefs.edit().remove(key(scope)).commit() }
    }

    private fun persist(scope: String, sessions: List<PourSession>) {
        runCatching { prefs.edit().putString(key(scope), gson.toJson(sessions)).commit() }
    }

    private fun key(scope: String) = "sessions_$scope"

    private companion object {
        /** 最多保留多少条未结算会话（防止异常堆积） */
        const val MAX_SESSIONS = 10
    }
}
