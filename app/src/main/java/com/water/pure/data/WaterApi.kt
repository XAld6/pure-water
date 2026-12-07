package com.water.pure.data

import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST

/**
 * 胖乖生活服务端接口（仅覆盖饮水场景所需的最小集合）。
 *
 * 设计约束：
 * - 不调用任何广告相关接口（`slot/get` 等），从根源上实现无广告
 * - 不调用任何与积分任务、签到相关的自动化接口，避免账号风险
 */
interface WaterApi {

    @FormUrlEncoded
    @POST("common/sms/sendCode")
    suspend fun sendCode(
        @Field("phone") phone: String,
        @Field("template") template: String = "reg",
    ): ApiEnvelope<EmptyData>

    @FormUrlEncoded
    @POST("user/reg")
    suspend fun login(
        @Field("channel") channel: String = ApiConfig.LOGIN_CHANNEL,
        @Field("phone") phone: String,
        @Field("verify") verify: String,
    ): ApiEnvelope<LoginData>

    @FormUrlEncoded
    @POST("user/balance")
    suspend fun balance(@Field("token") token: String): ApiEnvelope<BalanceData>

    /** 最近使用过的设备（categoryCode=5 为饮水设备） */
    @FormUrlEncoded
    @POST("goods/latestUsed")
    suspend fun latestUsed(
        @Field("categoryCode") categoryCode: String = ApiConfig.CATEGORY_WATER,
        @Field("token") token: String,
    ): ApiEnvelope<List<DeviceItem>>

    /** 扫码查询设备信息（NQT 为二维码内容） */
    @FormUrlEncoded
    @POST("goods/scan/v2")
    suspend fun scan(
        @Field("NQT") nqt: String,
        @Field("token") token: String,
    ): ApiEnvelope<ScanData>

    @FormUrlEncoded
    @POST("goods/normal/skus")
    suspend fun skus(
        @Field("goodsId") goodsId: String,
        @Field("token") token: String,
    ): ApiEnvelope<List<SkuData>>

    @FormUrlEncoded
    @POST("goods/normal/details")
    suspend fun details(
        @Field("goodsId") goodsId: String,
        @Field("token") token: String,
    ): ApiEnvelope<ImeiData>

    @FormUrlEncoded
    @POST("userIntegral/checkUserIsRisk")
    suspend fun checkIntegralRisk(@Field("token") token: String): ApiEnvelope<EmptyData>

    @FormUrlEncoded
    @POST("payChannelRoute/addUserAfterPayChannel")
    suspend fun enableAfterPay(
        @Field("method") method: String = "15",
        @Field("token") token: String,
    ): ApiEnvelope<EmptyData>

    @FormUrlEncoded
    @POST("orderRisk/isCheckLocation")
    suspend fun checkLocation(
        @Field("categoryCode") categoryCode: String = ApiConfig.CATEGORY_RISK,
        @Field("imei") imei: String,
        @Field("token") token: String,
    ): ApiEnvelope<EmptyData>

    @FormUrlEncoded
    @POST("goods/water/unlock")
    suspend fun unlock(
        @Field("skuId") skuId: String,
        @Field("promotions") promotions: String,
        @Field("token") token: String,
    ): ApiEnvelope<UnlockData>

    @FormUrlEncoded
    @POST("goods/water/sync")
    suspend fun sync(
        @Field("skuId") skuId: String,
        @Field("token") token: String,
    ): ApiEnvelope<SyncData>

    @FormUrlEncoded
    @POST("order/afterPay/creating")
    suspend fun createAfterPay(
        @Field("orderNo") orderNo: String,
        @Field("token") token: String,
    ): ApiEnvelope<AfterPayCreatingData>

    @FormUrlEncoded
    @POST("order/detail")
    suspend fun orderDetail(
        @Field("orderId") orderId: String,
        @Field("token") token: String,
    ): ApiEnvelope<OrderDetailData>

    /**
     * 订单列表。
     *
     * 【为什么返回 JsonObject 而不是 List<OrderSummary>】
     * 服务端该接口的 `data` 字段结构不一致：有时直接是数组，
     * 有时是包着 items/records 的对象。直接声明成 List 会在对象情况下
     * 抛 `Expected BEGIN_ARRAY but was BEGIN_OBJECT`。
     * 这里返回原始 JSON，由 Repository 做兼容解析。
     */
    @FormUrlEncoded
    @POST("order/list")
    suspend fun orderList(
        @Field("page") page: Int = 1,
        @Field("pageSize") pageSize: Int = 20,
        @Field("orderStatus") orderStatus: String = "",
        @Field("token") token: String,
    ): ApiEnvelope<com.google.gson.JsonElement>
}

data class ScanData(
    val id: String? = null,
    val shopId: String? = null,
    val categoryCode: String? = null,
    val categoryName: String? = null,
    val type: String? = null,
)

data class OrderSummary(
    val id: String? = null,
    val orderNo: String? = null,
    val orderStatus: Int? = null,
    val createTime: String? = null,
    val payPrice: String? = null,
    val machineName: String? = null,
)
