package io.github.stannummc.stannum.compat;

public final class DebugLineFlags {
    private DebugLineFlags() {}

    public static int flags(String line) {
        int start = line.indexOf(' ') + 1;
        boolean fps = start > 0 && line.startsWith("fps", start)
                && (line.length() - start == 3 || line.charAt(start + 3) == ' ');
        return (fps ? 1 : 0) | (line.contains("tx") && line.contains("rx") ? 2 : 0);
    }
}
