package com.water.pure.data

import com.google.gson.annotations.SerializedName

/** 服务端统一响应外壳 */
data class ApiEnvelope<T>(
    val code: Int? = null,
    val msg: String? = null,
    val message: String? = null,
    val data: T? = null,
) {
    fun ensureSuccess() {
        if (code == CODE_NOT_LOGIN) throw AppError.SessionExpired
        if (!isSuccess) throw AppError.Business(errorText())
    }

    fun requireData(): T {
        ensureSuccess()
        return data ?: throw AppError.Business("服务未返回所需数据")
    }

    /** 业务失败码：0 与 200 都表示成功 */
    val isSuccess: Boolean get() = code == 0 || code == 200

    fun errorText(): String = message ?: msg ?: "请求失败"

    companion object {
        /** 未登录（Token 失效）业务码 */
        const val CODE_NOT_LOGIN = 2
    }
}

data class EmptyData(val ignored: String? = null)

data class LoginData(val token: String? = null)

data class DeviceItem(
    val goodsId: String? = null,
    val goodsName: String? = null,
    val id: String? = null,
    /** 设备工作状态：官方接口返回，2 通常表示运行中 */
    val workStatus: Int? = null,
    val shopName: String? = null,
    val orgName: String? = null,
    val alias: String? = null,
    /** 是否为扫码手动添加（本地标记，不来自服务端） */
    val manual: Boolean = false,
) {
    val displayName: String get() = alias ?: goodsName?.takeIf { it.isNotBlank() } ?: "未命名设备"

    /** 稳定标识：优先 goodsId，其次 id */
    val key: String get() = goodsId?.takeIf { it.isNotBlank() } ?: id.orEmpty()
}

data class BalanceData(
    val tokenCoin: String? = null,
    @SerializedName("integral") val integral: String? = null,
    val integralAmount: String? = null,
) {
    /** 小票余额：服务端以分为单位 */
    val ticketText: String
        get() = tokenCoin?.toDoubleOrNull()?.let { "%.2f".format(it / 100.0) } ?: "-"

    val pointsText: String get() = integral ?: "-"

    /** 小票余额数值（分），用于余额不足预检 */
    val ticketCents: Long? get() = tokenCoin?.toDoubleOrNull()?.toLong()
}

data class SkuData(val skuId: String? = null)

data class ImeiData(val imei: String? = null)

data class UnlockData(
    val msgId: String? = null,
    val orderNo: String? = null,
)

data class SyncData(
    val workStatus: Int? = null,
    val identify: String? = null,
)

data class AfterPayCreatingData(val orderId: String? = null)

data class OrderDetailData(
    val tradeOrderItem: List<TradeOrderItem>? = null,
    val promotionList: List<PromotionItem>? = null,
    val createTime: String? = null,
    val finishTime: String? = null,
    val payPrice: String? = null,
    val markPrice: String? = null,
)

data class TradeOrderItem(
    val originPrice: String? = null,
    val discountPrice: String? = null,
    val realPrice: String? = null,
    val skuName: String? = null,
)

data class PromotionItem(
    val promotionType: Int? = null,
    val discountAmount: String? = null,
)

/** 一次接水完成后的结算结果 */
data class PourResult(
    val orderNo: String,
    val orderId: String,
    val deviceKey: String,
    val deviceName: String,
    val originPrice: String,
    val ticketCost: String,
    val integralCost: String,
    val otherPromotions: List<PromotionSummary>,
    val completedAt: Long,
    /** 本次接水耗时（秒），来自本地计时 */
    val durationSeconds: Long = 0L,
    val payPrice: String? = null,
    /** 用户未在限时内确认停水，结算已自动继续 */
    val autoConfirmed: Boolean = false,
) {
    /** 实际支付金额数值（元），无法解析时为 null */
    val paidYuan: Double?
        get() = BillingValues.amount(payPrice)

    /**
     * 估算水量（升）。
     * 按原价和设备水温对应的单价折算（可在设置调整）。
     */
    fun estimateLiters(normalPrice: Double, hotPrice: Double): Double? {
        val rate = if (SettingsStore.isHotWater(deviceName)) hotPrice else normalPrice
        return BillingValues.estimatedLiters(originPrice, rate)
    }
}

data class PromotionSummary(
    val promotionType: Int?,
    val discountAmount: String?,
)

/** 本地持久化的历史订单 */
data class OrderRecord(
    val orderNo: String,
    val orderId: String,
    val deviceKey: String = "",
    val goodsName: String,
    val originPrice: String,
    val ticketCost: String,
    val integralCost: String,
    val otherPromotions: List<PromotionSummary> = emptyList(),
    val completedAt: Long,
    val durationSeconds: Long = 0L,
    val payPrice: String? = null,
    /**
     * 服务端时间无法解析时为 true，此时 [completedAt] 为 0。
     *
     * 【为什么不再丢弃】早期版本遇到解析失败直接 `return@mapNotNull null`，
     * 结果是「同步一次后某些订单凭空消失」。现在保留记录，只是标记时间未知，
     * 并且只出现在「全部」范围里（它无法被归入任何一天）。
     */
    val timeUnknown: Boolean = false,
) {
    fun toPourResult(): PourResult = PourResult(
        orderNo = orderNo,
        orderId = orderId,
        deviceKey = deviceKey,
        deviceName = goodsName,
        originPrice = originPrice,
        ticketCost = ticketCost,
        integralCost = integralCost,
        otherPromotions = otherPromotions,
        completedAt = completedAt,
        durationSeconds = durationSeconds,
        payPrice = payPrice,
    )

    val paidYuan: Double?
        get() = BillingValues.amount(payPrice)
}

/**
 * 一次「已发起但尚未结算」的接水会话。
 *
 * 【为什么需要它】
 * 早期版本只在本地记一个「设备名」，用户切后台被杀或手滑退出后：
 *  - 不知道是哪笔订单（没有订单号），无法补结算；
 *  - 标记会一直锁住「开始接水」按钮，只能回官方 App 处理。
 *
 * 现在会话携带 [orderNo] / [skuId] / [startedAt]，因此 App 重启后可以：
 *  1. 仍在出水（会话很新）→ 直接恢复轮询；
 *  2. 已停水但没结算 → 用订单号补结算；
 *  3. 服务端其实已结算 → 查订单列表后自动消掉标记。
 */
data class PourSession(
    val deviceKey: String,
    val deviceName: String,
    val startedAt: Long,
    /** 解锁成功后才有值 */
    val orderNo: String? = null,
    val skuId: String? = null,
    val phase: Phase = Phase.STARTING,
    /** 已观测到的接水时长（秒）；补结算时用于统计 */
    val durationSeconds: Long = 0L,
) {
    enum class Phase {
        /** 已发起解锁，尚未拿到订单号 */
        STARTING,

        /** 已拿到订单号，设备可能仍在出水 */
        RUNNING,

        /** 设备已停水，但本地还没完成结算 */
        STOPPED_UNSETTLED,
    }

    /** 能否补结算：必须知道订单号 */
    val settleable: Boolean get() = !orderNo.isNullOrBlank()

    /** 会话是否仍然「新鲜」（可能还在出水） */
    fun isFresh(now: Long = System.currentTimeMillis()): Boolean =
        now - startedAt < ACTIVE_WINDOW_MS

    companion object {
        /** 超过这个时长的会话不再阻塞新的接水（设备不可能还在出水） */
        const val ACTIVE_WINDOW_MS = 15 * 60 * 1000L
    }
}

