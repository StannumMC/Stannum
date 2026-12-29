package io.github.stannummc.stannum.compat;

import java.util.ArrayList;
import java.util.List;

public final class TooltipAlignment {
    private TooltipAlignment() {}

    public static boolean empty(Object receiver, Class<?> type, boolean sorted, List<?> elements, int[] starts, Enum<?> align) {
        if (!sorted || receiver.getClass() != type || elements == null || elements.getClass() != ArrayList.class
                || align == null || starts == null || starts.length != 2) return false;
        int a = starts[0], b = starts[1], n = elements.size();
        if (a < 0 || b < a || n < b) return false;
        return switch (align.ordinal()) {
            case 0 -> a == 0;
            case 1 -> a == b;
            case 2 -> b == n;
            default -> false;
        };
    }
}
