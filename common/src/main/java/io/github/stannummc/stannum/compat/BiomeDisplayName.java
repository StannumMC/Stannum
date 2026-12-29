package io.github.stannummc.stannum.compat;

public final class BiomeDisplayName {
    private BiomeDisplayName() {}

    public static String format(String name) {
        if (name.isEmpty()) return "";
        StringBuilder result = null;
        int start = 0;
        for (int i = 1; i < name.length(); i++) {
            if (!Character.isUpperCase(name.charAt(i))) continue;
            char previous = name.charAt(i - 1);
            if (Character.isLowerCase(previous) && Character.isAlphabetic(previous)) {
                if (result == null) result = new StringBuilder(name.length());
                result.append(name, start, i).append(' ');
                start = i;
            }
        }
        // The original concatenation returns a distinct object for every nonempty translation.
        return result == null ? new String(name) : result.append(name, start, name.length()).toString();
    }
}
