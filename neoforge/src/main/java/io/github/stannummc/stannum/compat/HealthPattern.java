package io.github.stannummc.stannum.compat;

import java.text.DecimalFormat;
import java.util.Locale;

public final class HealthPattern {
    private record Entry(String pattern, Locale locale, DecimalFormat unused) {}
    private static final ThreadLocal<Entry> LAST = new ThreadLocal<>();

    private HealthPattern() {}

    public static DecimalFormat create(String pattern) {
        if (pattern == null || pattern.length() > 64) return new DecimalFormat(pattern);
        Locale locale = Locale.getDefault(Locale.Category.FORMAT);
        var old = LAST.get();
        if (old != null && old.pattern.equals(pattern) && old.locale.equals(locale)) {
            return (DecimalFormat) old.unused.clone();
        }
        var fresh = new DecimalFormat(pattern);
        if (locale.equals(Locale.getDefault(Locale.Category.FORMAT))) {
            LAST.set(new Entry(pattern, locale, (DecimalFormat) fresh.clone()));
        }
        return fresh;
    }
}
