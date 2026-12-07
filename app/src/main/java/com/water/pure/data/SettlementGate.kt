package com.water.pure.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** 在提交结算前记录尝试。尝试结果未知时不再提交，账单编号已知时直接复用。 */
internal class SettlementGate(private val sessions: PourSessionStore) {
    suspend fun bill(
        scope: String,
        localId: String,
        submit: suspend (orderNo: String) -> String?,
    ): Pair<PourSession, String> {
        val session = withContext(Dispatchers.IO) { sessions.startSettlement(scope, localId) }
        val existingId = session.settlementOrderId
        if (existingId != null) return session to existingId

        val orderId = submit(checkNotNull(session.orderNo))?.takeIf { it.isNotBlank() }
            ?: throw AppError.Business("未取得账单编号，请先核对订单")
        val updated = withContext(NonCancellable + Dispatchers.IO) {
            sessions.recordSettlementOrder(scope, localId, orderId)
        }
        return updated to orderId
    }
}
