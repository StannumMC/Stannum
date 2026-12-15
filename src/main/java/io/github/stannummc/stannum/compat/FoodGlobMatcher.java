package io.github.stannummc.stannum.compat;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class FoodGlobMatcher {
    private static final int CACHE_LIMIT = 128;
    private static final Map<String, Pattern> WILDCARDS = new LinkedHashMap<>(16, 0.75f, true);

    private FoodGlobMatcher() {}

    public static boolean matches(String itemId, Collection<? extends String> globs) {
        for (String glob : globs) {
            if (glob.indexOf('*') < 0 ? itemId.equals(glob) : pattern(glob).matcher(itemId).matches()) return true;
        }
        return false;
    }

    private static synchronized Pattern pattern(String glob) {
        Pattern cached = WILDCARDS.get(glob);
        if (cached != null) return cached;
        var expression = new StringBuilder(glob.length());
        String[] parts = glob.split("\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) expression.append(".*");
            if (!parts[i].isEmpty()) expression.append(Pattern.quote(parts[i]));
        }
        Pattern compiled = Pattern.compile(expression.toString());
        if (WILDCARDS.size() == CACHE_LIMIT) WILDCARDS.remove(WILDCARDS.keySet().iterator().next());
        WILDCARDS.put(glob, compiled);
        return compiled;
    }
}
