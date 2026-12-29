package io.github.stannummc.stannum.compat.storage;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Optional;

/** The first verified group per structure, valid only during a single compass table build. */
public final class StructureGroups {
    private static final ClassValue<Boolean> IDENTITY = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("equals", Object.class).getDeclaringClass() == Object.class;
            } catch (SecurityException | NoSuchMethodException | NoClassDefFoundError ignored) {
                return false;
            }
        }
    };

    private static final ClassValue<Optional<Field>> FROZEN = new ClassValue<>() {
        @Override
        protected Optional<Field> computeValue(Class<?> type) {
            for (String name : new String[]{"frozen", "f_205845_"}) {
                try {
                    var field = type.getDeclaredField(name);
                    if (field.getType() == boolean.class && field.trySetAccessible()) return Optional.of(field);
                } catch (NoSuchFieldException ignored) {
                    // Different platform mapping.
                } catch (SecurityException denied) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    private final IdentityHashMap<Object, Object> first = new IdentityHashMap<>();
    private Object source;
    private boolean disabled;
    private boolean complete;

    public Object lookup(Object registry, Object structure) {
        if (disabled) return null;
        if (source == null) source = registry;
        if (source != registry || registry == null
                || !registry.getClass().getName().equals("net.minecraft.core.MappedRegistry") || !frozen(registry)) {
            disabled = true;
            return null;
        }
        return first.get(structure);
    }

    private static boolean frozen(Object registry) {
        Field state = FROZEN.get(registry.getClass()).orElse(null);
        if (state == null) return false;
        try {
            return state.getBoolean(registry);
        } catch (IllegalAccessException denied) {
            return false;
        }
    }

    public void checkMembers(Object members) {
        if (!disabled) disabled = members == null || switch (members.getClass().getName()) {
            case "java.util.ImmutableCollections$ListN", "java.util.ImmutableCollections$List12",
                 "com.google.common.collect.RegularImmutableList", "com.google.common.collect.SingletonImmutableList" -> false;
            default -> true;
        };
    }

    public void record(Object member, Object holder, Object group) {
        if (disabled) return;
        if (member == null || !IDENTITY.get(member.getClass()) || holder == null
                || !(holder.getClass().getName().equals("net.minecraft.core.Holder$Reference")
                || holder.getClass().getName().equals("net.minecraft.core.Holder$Direct"))) {
            disabled = true;
            return;
        }
        first.putIfAbsent(member, group);
    }

    public void finished() {
        complete = true;
    }

    public boolean complete() {
        return complete && !disabled;
    }
}
