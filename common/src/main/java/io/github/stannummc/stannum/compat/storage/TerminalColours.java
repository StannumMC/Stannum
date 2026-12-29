package io.github.stannummc.stannum.compat.storage;

import java.util.Arrays;

/** CC terminal text uses ASCII hexadecimal characters; Unicode digits are not valid colours. */
public final class TerminalColours {
    private static final byte[] BACKGROUND = codes(15);
    private static final byte[] FOREGROUND = codes(0);

    private TerminalColours() {}

    private static byte[] codes(int empty) {
        byte[] table = new byte[128];
        Arrays.fill(table, (byte) empty);
        for (int i = 0; i < 10; i++) table['0' + i] = (byte) i;
        for (int i = 0; i < 6; i++) table['A' + i] = table['a' + i] = (byte) (10 + i);
        return table;
    }

    public static int background(char code) {
        return code < 128 ? BACKGROUND[code] : 15;
    }

    public static int foreground(char code) {
        return code < 128 ? FOREGROUND[code] : 0;
    }
}
