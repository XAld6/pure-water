package com.water.pure.data

import android.content.Context
import android.content.SharedPreferences

/** 本地订单历史。写盘失败时保留进程内的最新快照，不把它当成已保存。 */
class OrderStore internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("order_history", Context.MODE_PRIVATE))

    private val pending = mutableMapOf<String, List<OrderRecord>>()

    @Synchronized
    fun list(scope: String): List<OrderRecord> {
        val records = snapshot(scope)
        if (scope in pending || read(queueKey(scope)) != null) write(scope, records)
        return records
    }

    /** @return 是否确认写盘；失败时数据仍可在本次运行内读取，下次读取会重试。 */
    @Synchronized
    fun add(scope: String, record: OrderRecord): Boolean {
        val previous = snapshot(scope)
        val next = OrderCodec.normalize(previous.filterNot { it.orderNo == record.orderNo } + record)
        return write(scope, next)
    }

    /** 合并服务端记录，并返回已保存的新增条数。 */
    @Synchronized
    fun merge(scope: String, records: List<OrderRecord>): Int {
        if (records.isEmpty()) return 0
        val previous = snapshot(scope)
        val previousIds = previous.mapTo(HashSet()) { it.orderNo }

        // 旧版未按账号划分的订单，只在服务器确认属于当前账号时认领。
        val legacy = OrderCodec.parse(read(KEY_ORDERS)).filter { it.orderNo !in previousIds }
        val adopted = OrderCodec.adoptLegacy(legacy, records)
        val merged = OrderCodec.merge(previous + adopted, records)
        if (!write(scope, merged)) {
            throw AppError.Business("已读取服务端订单，但本地保存失败，请检查存储空间后重试")
        }
        return merged.count { it.orderNo !in previousIds }
    }

    @Synchronized
    fun clear(scope: String) {
        val previous = snapshot(scope)
        if (!commit { remove(key(scope)); remove(queueKey(scope)) }) {
            // SharedPreferences 可能只删了内存副本，恢复历史，不在稍后自动补做删除。
            write(scope, previous)
            throw AppError.Business("未能清空本地订单，请检查存储空间后重试")
        }
        pending.remove(scope)
    }

    private fun snapshot(scope: String): List<OrderRecord> {
        pending[scope]?.let { return it }
        val main = OrderCodec.parse(read(key(scope)))
        // 兼容旧版队列；保留两个快照中的独有记录，避免旧快照覆盖新订单。
        val queued = read(queueKey(scope)) ?: return main
        return OrderCodec.merge(main, OrderCodec.parse(queued))
    }

    private fun write(scope: String, records: List<OrderRecord>): Boolean {
        val committed = commit {
            putString(key(scope), OrderCodec.encode(records))
            remove(queueKey(scope))
        }
        if (committed) pending.remove(scope) else pending[scope] = records
        return committed
    }

    private fun commit(block: SharedPreferences.Editor.() -> Unit): Boolean =
        runCatching {
            val editor = prefs.edit()
            editor.block()
            editor.commit()
        }.getOrDefault(false)

    private fun read(key: String): String? = runCatching { prefs.getString(key, null) }.getOrNull()

    private fun key(scope: String) = if (scope == TokenStore.LEGACY_SCOPE) KEY_ORDERS else "orders_$scope"

    private fun queueKey(scope: String) = "queue_$scope"

    private companion object {
        const val KEY_ORDERS = "orders"
    }
}
