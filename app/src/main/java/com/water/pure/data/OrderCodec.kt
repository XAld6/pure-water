package com.water.pure.data

import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken

/**
 * 订单历史的纯函数编解码层（不依赖 Android，可直接单测）。
 *
 * 【为什么单独抽出来】
 * 早期版本把解析写在 [OrderStore] 里并用 `requireNotNull` 严格解析，
 * 结果是：本地只要有一条脏数据（缺订单号 / 时间是空串 / 版本升级后字段变了），
 *  - `list()` 整段 catch 成空列表 → 历史凭空消失；
 *  - `add()` / `merge()` 不 catch → 结算后保存直接抛异常 → 接水标记残留 → 后续接水被锁死。
 *
 * 现在的原则：
 *  1. **逐行容错**：坏行只丢自己，绝不影响其他行；
 *  2. **只丢无法去重的行**（没有订单号）；时间解析失败不再丢，改标记 [OrderRecord.timeUnknown]；
 *  3. **解析永不抛异常**：调用方不需要 try/catch，也就不会出现「读失败导致写失败」。
 */
object OrderCodec {

    /** 本地最多保留多少条（一个学期的用水记录足够） */
    const val MAX_HISTORY = 500

    private val gson = Gson()
    private val listType = object : TypeToken<List<OrderRecord>>() {}.type

    /** 解析本地 JSON。永不抛异常；坏行被跳过。 */
    fun parse(raw: String?): List<OrderRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JsonParser.parseString(raw) }
            .getOrNull()
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?: return emptyList()
        return array.mapNotNull { element -> runCatching { parseRow(element) }.getOrNull() }
            .let(::normalize)
    }

    /** 序列化。 */
    fun encode(records: List<OrderRecord>): String = gson.toJson(records, listType)

    /** 去重 + 排序（时间未知的排最后）+ 截断。 */
    fun normalize(records: List<OrderRecord>): List<OrderRecord> =
        records
            .filter { it.orderNo.isNotBlank() }
            .distinctBy { it.orderNo }
            .sortedWith(
                compareBy<OrderRecord> { it.timeUnknown }
                    .thenByDescending { it.completedAt },
            )
            .take(MAX_HISTORY)

    /**
     * 合并服务端记录。
     *
     * 本地行优先保留（本地有原价/抵扣/时长等更细的字段），
     * 缺失的实付金额或时间由服务端补齐；服务端新增的订单追加进来。
     */
    fun merge(previous: List<OrderRecord>, incoming: List<OrderRecord>): List<OrderRecord> {
        if (incoming.isEmpty()) return normalize(previous)
        val byNumber = incoming.associateBy { it.orderNo }
        val enriched = previous.map { local ->
            val remote = byNumber[local.orderNo] ?: return@map local
            val useRemoteTime = local.timeUnknown && !remote.timeUnknown
            local.copy(
                payPrice = if (local.paidYuan == null && remote.paidYuan != null) remote.payPrice else local.payPrice,
                completedAt = if (useRemoteTime) remote.completedAt else local.completedAt,
                timeUnknown = local.timeUnknown && !useRemoteTime,
            )
        }
        return normalize(enriched + incoming)
    }

    /**
     * 旧版本遗留行的认领：早期把服务端摘要直接写成了订单行，
     * 这类行的特征是「时长为 0、deviceKey 等于商品名、原价等于小票抵扣」。
     * 认领时用服务端的完整行替换，避免出现两份重复且口径错误的记录。
     */
    fun adoptLegacy(legacy: List<OrderRecord>, incoming: List<OrderRecord>): List<OrderRecord> {
        if (legacy.isEmpty() || incoming.isEmpty()) return emptyList()
        val byNumber = incoming.associateBy { it.orderNo }
        return legacy.mapNotNull { row ->
            val remote = byNumber[row.orderNo] ?: return@mapNotNull null
            val looksLikeSummary =
                row.durationSeconds == 0L &&
                    row.deviceKey == row.goodsName &&
                    row.originPrice == row.ticketCost
            if (looksLikeSummary) remote else row.copy(payPrice = remote.payPrice ?: row.payPrice)
        }
    }

    private fun parseRow(element: JsonElement): OrderRecord? {
        if (!element.isJsonObject) return null
        val obj = element.asJsonObject

        fun text(key: String): String? =
            obj.get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString

        // 没有订单号就无法去重与补结算，只能丢弃这一行
        val orderNo = text("orderNo")?.takeIf { it.isNotBlank() } ?: return null

        val promotions = obj.get("otherPromotions")
            ?.takeIf { it.isJsonArray }
            ?.asJsonArray
            ?.mapNotNull { runCatching { gson.fromJson(it, PromotionSummary::class.java) }.getOrNull() }
            .orEmpty()

        val completedAt = text("completedAt")?.toLongOrNull()
            ?.takeUnless { text("timeUnknown")?.toBooleanStrictOrNull() == true }

        return OrderRecord(
            orderNo = orderNo,
            orderId = text("orderId")?.takeIf { it.isNotBlank() } ?: orderNo,
            deviceKey = text("deviceKey").orEmpty(),
            goodsName = text("goodsName")?.takeIf { it.isNotBlank() } ?: "饮水设备",
            originPrice = text("originPrice") ?: "-",
            ticketCost = text("ticketCost") ?: "-",
            integralCost = text("integralCost") ?: "-",
            otherPromotions = promotions,
            completedAt = completedAt ?: 0L,
            durationSeconds = text("durationSeconds")?.toLongOrNull() ?: 0L,
            payPrice = text("payPrice"),
            timeUnknown = completedAt == null,
        )
    }
}
