package io.github.stannummc.stannum.compat;

import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/** No world references. The first construction (even a failed one or a subclass) disarms a gate permanently. */
public final class EntityPresence {
    public interface Frame {}
    public interface Shake {}
    public interface FrameTest {}
    public interface ShakeTest {}

    private static volatile boolean frame;
    private static volatile boolean shake;

    private EntityPresence() {}

    public static void frameCreated() {
        if (!frame) frame = true;
    }

    public static void shakeCreated() {
        if (!shake) shake = true;
    }

    public static boolean noFrame(Object storage, EntityTypeTest<?, ?> query, AABB bounds, Object consumer) {
        return !frame && query instanceof FrameTest && plain(storage, query, bounds, consumer)
                && absent(query.m_142225_(), Frame.class, "net.minecraft.world.entity.decoration.ItemFrame");
    }

    public static boolean noShake(Object storage, EntityTypeTest<?, ?> query, AABB bounds, Object consumer) {
        return !shake && query instanceof ShakeTest && plain(storage, query, bounds, consumer)
                && absent(query.m_142225_(), Shake.class, "com.bobmowzie.mowziesmobs.server.entity.effects.EntityCameraShake");
    }

    private static boolean plain(Object storage, EntityTypeTest<?, ?> query, AABB bounds, Object consumer) {
        return storage.getClass() == EntitySectionStorage.class && consumer != null && bounds != null
                && bounds.getClass() == AABB.class
                && query.getClass().getName().equals("net.minecraft.world.level.entity.EntityTypeTest$1");
    }

    private static boolean absent(Class<?> type, Class<?> marker, String name) {
        return type != null && type.getName().equals(name) && marker.isAssignableFrom(type);
    }
}
