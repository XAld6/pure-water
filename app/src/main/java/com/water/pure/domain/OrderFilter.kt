package com.water.pure.domain

import com.water.pure.data.DeviceItem
import com.water.pure.data.OrderRecord
import java.util.Locale

/**
 * 账单搜索与按设备筛选（纯函数）。
 */
object OrderFilter {

    fun filter(
        records: List<OrderRecord>,
        query: String,
        selectedDeviceKey: String?,
        devices: List<DeviceItem> = emptyList(),
    ): List<OrderRecord> {
        val trimmed = query.trim().lowercase(Locale.ROOT)
        if (trimmed.isEmpty() && selectedDeviceKey.isNullOrBlank()) return records

        val deviceByKey = devices.filter { it.key.isNotBlank() }.associateBy { it.key }
        val keyByName = devices
            .filter { !it.goodsName.isNullOrBlank() && it.key.isNotBlank() }
            .groupBy { it.goodsName!! }
            .mapNotNull { (name, list) ->
                val keys = list.map { it.key }.distinct()
                if (keys.size == 1) name to keys.single() else null
            }
            .toMap()

        fun canonicalKey(record: OrderRecord): String {
            if (record.deviceKey.isNotBlank() && record.deviceKey in deviceByKey) return record.deviceKey
            if (record.deviceKey.isNotBlank() && record.deviceKey != record.goodsName) return record.deviceKey
            return keyByName[record.goodsName] ?: record.deviceKey.ifBlank { record.goodsName }
        }

        return records.filter { order ->
            val key = canonicalKey(order)
            val deviceMatches = selectedDeviceKey.isNullOrBlank() || key == selectedDeviceKey
            if (!deviceMatches) return@filter false
            if (trimmed.isEmpty()) return@filter true
            val alias = deviceByKey[key]?.displayName.orEmpty().lowercase(Locale.ROOT)
            order.goodsName.lowercase(Locale.ROOT).contains(trimmed) ||
                alias.contains(trimmed) ||
                order.orderNo.lowercase(Locale.ROOT).contains(trimmed)
        }
    }
}
