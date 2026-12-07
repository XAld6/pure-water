package com.water.pure.util

import com.water.pure.CrashGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class DurationAndDateFormatTest {
    @Test fun durationUsesAsciiDigitsRegardlessOfDefaultLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("00:00", DurationFormat.formatDuration(-5L))
            assertEquals("00:59", DurationFormat.formatDuration(59L))
            assertEquals("01:05", DurationFormat.formatDuration(65L))
            assertEquals("1:01:01", DurationFormat.formatDuration(3661L))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test fun dateFormatsUseExplicitZoneDeterministically() {
        val millis = Instant.parse("2026-03-15T00:05:00Z").toEpochMilli()
        val zone = ZoneId.of("Asia/Shanghai")
        assertEquals("08:05", DateFormats.formatClock(millis, zone))
        assertEquals("03-15 08:05", DateFormats.formatMonthDayTime(millis, zone))
        assertEquals("2026-03-15 08:05", DateFormats.formatDateTime(millis, zone))
    }

    @Test fun crashGuardRecordsCauseChainWithoutLeakingMessages() {
        val root = IllegalStateException("phone=13800138000")
        val outer = RuntimeException("token=super-secret-value", root)
        val formatted = CrashGuard.formatStack(outer)
        assertTrue(formatted.contains("java.lang.RuntimeException"))
        assertTrue(formatted.contains("Caused by:"))
        assertTrue(formatted.contains("java.lang.IllegalStateException"))
        assertFalse(formatted.contains("super-secret-value"))
        assertFalse(formatted.contains("13800138000"))
    }
}
