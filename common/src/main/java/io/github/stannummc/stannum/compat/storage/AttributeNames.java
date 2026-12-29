package io.github.stannummc.stannum.compat.storage;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

/** Per-sort only. ClassValue holds field metadata, never a language, a screen or a translated value. */
public final class AttributeNames {
    private static final String CLIENT = "net.minecraft.client.resources.language.ClientLanguage";
    private static final ClassValue<Optional<Field>> FIELDS = new ClassValue<>() {
        @Override
        protected Optional<Field> computeValue(Class<?> type) {
            boolean client = CLIENT.equals(type.getName());
            String[] names = client ? new String[]{"storage", "f_118910_"} : new String[]{"language", "f_118934_"};
            for (String name : names) {
                try {
                    var field = type.getDeclaredField(name);
                    if (field.trySetAccessible()) return Optional.of(field);
                } catch (NoSuchFieldException ignored) {
                    // Different platform mapping.
                } catch (SecurityException denied) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    private final Field current;
    private final Map<String, String> values = new HashMap<>();
    private Object language;
    private Locale locale;

    public AttributeNames(Class<?> i18n) {
        current = FIELDS.get(i18n).orElse(null);
    }

    private Object stableLanguage() {
        if (current == null) return null;
        try {
            Object value = current.get(null);
            if (value == null || !CLIENT.equals(value.getClass().getName())) return null;
            Field storage = FIELDS.get(value.getClass()).orElse(null);
            Object translations = storage == null ? null : storage.get(value);
            return translations != null && translations.getClass().getName().equals("com.google.common.collect.RegularImmutableMap")
                    ? value : null;
        } catch (IllegalAccessException unavailable) {
            return null;
        }
    }

    public static String translate(String key, Object[] args, AttributeNames cache,
                                   BiFunction<String, Object[], String> original) {
        Object language = cache.stableLanguage();
        Locale locale = Locale.getDefault(Locale.Category.FORMAT);
        if (cache.language != language || !locale.equals(cache.locale)) {
            cache.values.clear();
            cache.language = language;
            cache.locale = locale;
        }
        if (language == null || key == null || args.length != 0) return original.apply(key, args);
        String text = cache.values.get(key);
        if (text != null) return text;
        text = original.apply(key, args);
        if (text != null && language == cache.stableLanguage() && locale.equals(Locale.getDefault(Locale.Category.FORMAT))) {
            cache.values.put(key, text);
        }
        return text;
    }
}
