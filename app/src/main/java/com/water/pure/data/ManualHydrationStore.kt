package com.water.pure.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * 一条手动补水记录：瓶装水、宿舍水壶、办公室杯子等「饮水机之外」的饮水。
 *
 * [id] 就是记录时间戳（毫秒）。同一毫秒内重复添加时自增，保证唯一。
 */
data class ManualHydrationEntry(
    val id: Long,
    val milliliters: Int,
)

/**
 * 手动补水记录的本地存储（按账号命名空间隔离，不上传）。
 *
 * 【为什么不放进 OrderStore】订单记录关联资金（订单号、实付金额），必须能与服务端对账；
 * 手动补水只是用户自述的饮水量，不应污染账单，也不应被「清空本地接水记录」误删。
 *
 * 【为什么不写失败就当成功】SharedPreferences.commit 返回 false 时界面会误报「已记录」，
 * 用户以为喝水量算进去了，实际没有。这里失败一律返回 false / null，由调用方提示重试。
 */
class ManualHydrationStore internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE),
    )

    @Synchronized
    fun list(scope: String): List<ManualHydrationEntry> =
        ManualHydrationCodec.decode(read(key(scope)))

    /** @return 新增的记录；水量越界、时间戳非法或写盘失败时返回 null（不假装成功）。 */
    @Synchronized
    fun add(
        scope: String,
        milliliters: Int,
        at: Long = System.currentTimeMillis(),
    ): ManualHydrationEntry? {
        if (milliliters !in MIN_ML..MAX_ML || at <= 0L) return null
        val existing = list(scope)
        var id = at
        while (existing.any { it.id == id }) id++
        val entry = ManualHydrationEntry(id = id, milliliters = milliliters)
        val next = (existing + entry).sortedBy { it.id }.takeLast(MAX_ENTRIES)
        if (!write(scope, next)) return null
        return entry
    }

    /** @return 是否确认删除；记录不存在或写盘失败时返回 false。 */
    @Synchronized
    fun remove(scope: String, id: Long): Boolean {
        val existing = list(scope)
        val next = existing.filterNot { it.id == id }
        if (next.size == existing.size) return false
        return write(scope, next)
    }

    @Synchronized
    fun clear(scope: String): Boolean = write(scope, emptyList())

    /**
     * 写盘并在失败时回滚内存副本。
     *
     * 【为什么要回滚】SharedPreferences.commit 返回 false 时，值仍然会写进内存副本。
     * 如果不回滚，调用方刚提示「未能保存」，下一次读取又把这条并未落盘的记录展示出来。
     */
    private fun write(scope: String, entries: List<ManualHydrationEntry>): Boolean {
        val key = key(scope)
        val previous = read(key)
        val committed = commit {
            if (entries.isEmpty()) remove(key)
            else putString(key, ManualHydrationCodec.encode(entries))
        }
        if (committed) return true
        runCatching {
            prefs.edit {
                if (previous == null) remove(key) else putString(key, previous)
            }
        }
        return false
    }

    /**
     * 同步写盘。
     *
     * 【为什么不用 KTX 的 prefs.edit(commit = true)】那个扩展返回 Unit，拿不到 commit 的布尔结果；
     * 而这里必须知道是否真的落盘（失败要回滚内存副本并如实告诉用户），所以保留显式 commit。
     */
    @SuppressLint("UseKtx")
    private fun commit(block: SharedPreferences.Editor.() -> Unit): Boolean = runCatching {
        val editor = prefs.edit()
        editor.block()
        editor.commit()
    }.getOrDefault(false)

    private fun read(key: String): String? = runCatching { prefs.getString(key, null) }.getOrNull()

    private fun key(scope: String) =
        if (scope == TokenStore.LEGACY_SCOPE) KEY_ENTRIES else "${KEY_ENTRIES}_$scope"

    companion object {
        const val FILE_NAME = "manual_hydration"
        const val KEY_ENTRIES = "entries"

        /** 单条记录的水量上下限（mL）：低于 10mL 没有意义，高于 3L 不可能是「一次」。 */
        const val MIN_ML = 10
        const val MAX_ML = 3000

        /** 只保留最近这么多条，超出后丢弃最旧的（一年多一点的量级，足够算连续天数）。 */
        const val MAX_ENTRIES = 500

        /** 首页快捷按钮默认水量 */
        const val DEFAULT_QUICK_ML = 250

        /** 快捷选择里的预设水量（mL） */
        val PRESET_ML = listOf(150, 250, 350, 500)
    }
}

/**
 * 纯函数编解码（不依赖 Android，可完整单测）。
 *
 * 格式：`id:ml;id:ml`。坏行逐条跳过，绝不因为一条脏数据丢掉全部历史。
 */
object ManualHydrationCodec {
    fun encode(entries: List<ManualHydrationEntry>): String =
        entries.joinToString(";") { "${it.id}:${it.milliliters}" }

    fun decode(raw: String?): List<ManualHydrationEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(';')
            .mapNotNull { line ->
                val parts = line.split(':')
                if (parts.size != 2) return@mapNotNull null
                val id = parts[0].toLongOrNull()?.takeIf { it > 0L } ?: return@mapNotNull null
                val ml = parts[1].toIntOrNull()
                    ?.takeIf { it in ManualHydrationStore.MIN_ML..ManualHydrationStore.MAX_ML }
                    ?: return@mapNotNull null
                ManualHydrationEntry(id = id, milliliters = ml)
            }
            .distinctBy { it.id }
            .sortedBy { it.id }
    }
}
