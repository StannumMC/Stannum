package io.github.stannummc.stannum.compat;

import java.util.Locale;

/** One immutable kilometer label per button. Mouse state, font width and current distance are never cached. */
public record WaystoneDistance(int meters, Locale locale, String text) {
    public static WaystoneDistance label(WaystoneDistance previous, int meters) {
        var locale = Locale.getDefault(Locale.Category.FORMAT);
        if (previous != null && meters == previous.meters && locale.equals(previous.locale)) return previous;
        String text = String.format(locale, "%.1f", meters / 1000.0f).replace(",0", "").replace(".0", "") + "km";
        return new WaystoneDistance(meters, locale, text);
    }
}
