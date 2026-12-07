package com.water.pure.util

/** 从手工输入或粘贴的短信原文中提取 4–6 位验证码。 */
object SmsCodeExtractor {
    private val LABELED_CODE =
        Regex("(?:验证码|校验码|动态码|code)\\D{0,6}(\\d{4,6})(?!\\d)", RegexOption.IGNORE_CASE)
    private val SIX_DIGITS = Regex("(?<!\\d)\\d{6}(?!\\d)")
    private val FOUR_TO_SIX_DIGITS = Regex("(?<!\\d)\\d{4,6}(?!\\d)")

    fun extract(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.all { it.isDigit() }) return trimmed.take(6)
        LABELED_CODE.find(trimmed)?.groupValues?.get(1)?.let { return it }
        SIX_DIGITS.find(trimmed)?.value?.let { return it }
        FOUR_TO_SIX_DIGITS.find(trimmed)?.value?.let { return it }
        return trimmed.filter { it.isDigit() }.take(6)
    }
}
