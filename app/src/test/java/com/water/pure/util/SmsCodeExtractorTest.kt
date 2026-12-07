package com.water.pure.util

import org.junit.Assert.assertEquals
import org.junit.Test

class SmsCodeExtractorTest {
    @Test fun directDigitsPreserveUpToSix() {
        assertEquals("", SmsCodeExtractor.extract(""))
        assertEquals("123", SmsCodeExtractor.extract("123"))
        assertEquals("123456", SmsCodeExtractor.extract("123456"))
        assertEquals("123456", SmsCodeExtractor.extract("123456789"))
    }

    @Test fun extractsCodeFromSmsWithLeadingExpiryMinutes() {
        val sms = "【胖乖生活】5分钟内有效，您的登录验证码为654321，请勿泄露。"
        assertEquals("654321", SmsCodeExtractor.extract(sms))
    }

    @Test fun ignoresPhoneTailDigitsAndFindsSixDigitCode() {
        val sms = "【胖乖生活】尾号1234的用户，您的验证码是654321，5分钟内有效。"
        assertEquals("654321", SmsCodeExtractor.extract(sms))
    }

    @Test fun extractsFourDigitCodeNearLabelEvenWithYearInText() {
        val sms = "2026年胖乖通知：验证码：8842，5分钟内有效。"
        assertEquals("8842", SmsCodeExtractor.extract(sms))
    }

    @Test fun fallsBackForSpacedDigits() {
        assertEquals("123456", SmsCodeExtractor.extract("123 456"))
    }
}
