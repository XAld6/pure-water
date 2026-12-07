package com.water.pure.data

import android.content.Context

/**
 * 本地订单历史（SharedPreferences 持久化）。
 *
 * 相比原项目（上限 50 条、无统计能力）：
 *  - 提升到 500 条，足以覆盖一个学期的用水记录；
 *  - 附带设备标识与耗时，为消费统计与习惯分析提供数据基础；
 *  - **写入失败不再抛异常**：内容会进入待写队列，下次启动/读取时自动重放，
 *    避免「结算成功但本地没记录 → 接水标记残留 → 后续接水被锁死」的连锁故障。
 *
 * 解析与合并逻辑全部在 [OrderCodec]（纯函数，可单测）。
 */
class OrderStore(context: Context) {

    private val prefs = context.getSharedPreferences("order_history", Context.MODE_PRIVATE)

    /** 读取历史。永不抛异常；坏行只丢自己。 */
    @Synchronized
    fun list(scope: String): List<OrderRecord> {
        flushPending(scope)
        return OrderCodec.parse(prefs.getString(key(scope), null))
    }

    /**
     * 追加一条记录。
     *
     * @return true 表示数据已安全落盘（直接写入成功，或已进待写队列等待重放）；
     *         false 表示两者都失败，调用方应当提示用户并保留会话以便重试。
     */
    @Synchronized
    fun add(scope: String, record: OrderRecord): Boolean {
        val previous = OrderCodec.parse(prefs.getString(key(scope), null))
        val next = OrderCodec.normalize(previous.filterNot { it.orderNo == record.orderNo } + record)
        return write(scope, next)
    }

    /**
     * 合并服务端订单（补齐本地缺失的历史，解决换手机后记录丢失）。
     *
     * @return 新增了多少条本地此前没有的订单
     */
    @Synchronized
    fun merge(scope: String, records: List<OrderRecord>): Int {
        if (records.isEmpty()) return 0
        val previous = OrderCodec.parse(prefs.getString(key(scope), null))
        val previousIds = previous.mapTo(HashSet()) { it.orderNo }

        // 认领旧版本写在「无账号命名空间」里的历史行
        val legacy = OrderCodec.parse(prefs.getString(KEY_ORDERS, null))
            .filter { it.orderNo !in previousIds }
        val adopted = OrderCodec.adoptLegacy(legacy, records)

        val merged = OrderCodec.merge(previous + adopted, records)
        write(scope, merged)
        return merged.count { it.orderNo !in previousIds }
    }

    /** 把待写队列重放回主存储。 */
    @Synchronized
    fun flushPending(scope: String): Boolean {
        val queued = prefs.getString(queueKey(scope), null) ?: return true
        return runCatching {
            prefs.edit().putString(key(scope), queued).remove(queueKey(scope)).commit()
        }.getOrDefault(false)
    }

    @Synchronized
    fun clear(scope: String) {
        runCatching { prefs.edit().remove(key(scope)).remove(queueKey(scope)).commit() }
    }

    private fun write(scope: String, records: List<OrderRecord>): Boolean {
        val json = OrderCodec.encode(records)
        val ok = runCatching { prefs.edit().putString(key(scope), json).commit() }.getOrDefault(false)
        if (ok) {
            runCatching { prefs.edit().remove(queueKey(scope)).commit() }
            return true
        }
        // 主写入失败（存储满 / ROM 限制）：排队等待重放，读取时会自动 flush
        return runCatching { prefs.edit().putString(queueKey(scope), json).commit() }
            .getOrDefault(false)
    }

    private fun key(scope: String) = if (scope == LEGACY_SCOPE) KEY_ORDERS else "orders_$scope"

    private fun queueKey(scope: String) = "queue_$scope"

    private companion object {
        const val KEY_ORDERS = "orders"
        const val LEGACY_SCOPE = "unassigned"
    }
}
