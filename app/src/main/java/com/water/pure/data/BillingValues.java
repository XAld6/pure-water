package com.water.pure.data;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;

public final class BillingValues {
    private static final DateTimeFormatter SERVER_TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    private static final ZoneId SERVER_ZONE = ZoneId.of("Asia/Shanghai");

    private BillingValues() {}

    public static Double amount(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        try {
            double value = Double.parseDouble(text.trim());
            return Double.isFinite(value) && value >= 0 ? value : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static Double estimatedLiters(String originalPrice, double rate) {
        Double original = amount(originalPrice);
        if (original == null || !Double.isFinite(rate) || rate <= 0) return null;
        double liters = original / rate;
        return Double.isFinite(liters) ? liters : null;
    }

    public static Long serverTime(String text) {
        if (text == null) return null;
        try {
            return LocalDateTime.parse(text, SERVER_TIME).atZone(SERVER_ZONE).toInstant().toEpochMilli();
        } catch (DateTimeException ignored) {
            return null;
        }
    }
}
