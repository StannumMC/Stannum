package io.github.stannummc.stannum.compat.storage;

import java.util.Arrays;
import java.util.Locale;

/** Render-thread only. Owned by one renderer, never holds a drawer, stack, font or level. */
public final class DrawerLabels {
    private final int[] counts = new int[128];
    private final String[] text = new String[128];
    private Locale locale;

    public String format(int count) {
        if (count < 10_000) return String.valueOf(count);
        Locale current = Locale.getDefault(Locale.Category.FORMAT);
        if (!current.equals(locale)) {
            Arrays.fill(text, null);
            locale = current;
        }
        // Mix the high bits as quantities frequently differ by whole stacks or powers of two.
        int slot = (count * 0x9e3779b9) >>> 25;
        if (counts[slot] == count && text[slot] != null) return text[slot];

        // Keep the exact float divisions and decimal rounding used by CountFormatter.
        String value;
        if (count >= 1_000_000_000) value = String.format(current, "%.1fG", count / 1_000_000_000f);
        else if (count >= 100_000_000) value = String.format(current, "%.0fM", count / 1_000_000f);
        else if (count >= 1_000_000) value = String.format(current, "%.1fM", count / 1_000_000f);
        else if (count >= 100_000) value = String.format(current, "%.0fK", count / 1_000f);
        else value = String.format(current, "%.1fK", count / 1_000f);
        counts[slot] = count;
        text[slot] = value;
        return value;
    }
}
