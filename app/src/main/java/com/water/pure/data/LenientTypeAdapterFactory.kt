package com.water.pure.data

import com.google.gson.Gson
import com.google.gson.TypeAdapter
import com.google.gson.TypeAdapterFactory
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter

/**
 * Gson 容错适配器。
 *
 * 【为什么需要】
 * 服务端对「无返回体」的接口（sendCode、checkIntegralRisk 等）会返回
 * 不一致的结构：null / 空对象 / 空数组 / 甚至整个字段缺失。
 * 原项目用 Moshi 的自定义 Adapter 兜底，换 Gson 后必须补回等价实现，
 * 否则 `ApiEnvelope<EmptyData>` 解析会抛异常 —— 表现为「点获取验证码没反应」。
 */
class LenientTypeAdapterFactory : TypeAdapterFactory {

    override fun <T> create(gson: Gson, type: TypeToken<T>): TypeAdapter<T>? {
        val rawType = type.rawType

        // EmptyData：跳过任意内容，永远返回实例
        if (rawType == EmptyData::class.java) {
            @Suppress("UNCHECKED_CAST")
            return object : TypeAdapter<EmptyData>() {
                override fun write(out: JsonWriter, value: EmptyData?) {
                    out.nullValue()
                }

                override fun read(reader: JsonReader): EmptyData {
                    if (reader.peek() == JsonToken.NULL) {
                        reader.nextNull()
                    } else {
                        reader.skipValue()
                    }
                    return EmptyData()
                }
            } as TypeAdapter<T>
        }

        // String 字段：服务端可能返回数字/布尔，统一按字符串读
        if (rawType == String::class.java) {
            @Suppress("UNCHECKED_CAST")
            return object : TypeAdapter<String>() {
                override fun write(out: JsonWriter, value: String?) {
                    if (value == null) out.nullValue() else out.value(value)
                }

                override fun read(reader: JsonReader): String? = when (reader.peek()) {
                    JsonToken.NULL -> {
                        reader.nextNull()
                        null
                    }
                    JsonToken.STRING -> reader.nextString()
                    JsonToken.NUMBER -> reader.nextString()
                    JsonToken.BOOLEAN -> reader.nextBoolean().toString()
                    else -> {
                        reader.skipValue()
                        null
                    }
                }
            } as TypeAdapter<T>
        }

        return null
    }
}
