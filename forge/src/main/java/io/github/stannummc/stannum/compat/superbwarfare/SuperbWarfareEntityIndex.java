package io.github.stannummc.stannum.compat.superbwarfare;

import com.atsuishio.superbwarfare.entity.OBBEntity;
import com.atsuishio.superbwarfare.entity.projectile.SmokeDecoyEntity;
import com.atsuishio.superbwarfare.tools.OBB;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.level.LevelEvent;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Per-{@link Level} live index of Superb Warfare {@link OBBEntity} (vehicles) and
 * {@link SmokeDecoyEntity} (smoke grenades/decoys).
 *
 * Turns O(N_all_world_entities) scans on every projectile tick, every {@code GameRenderer.pick}
 * frame, and every {@code SeekTool.NOT_IN_SMOKE} check into O(1) empty checks when no vehicles
 * or smoke grenades are active, and O(K_active) checks when present.
 */
public final class SuperbWarfareEntityIndex {
    public static final class Buckets {
        final CopyOnWriteArrayList<Entity> obbEntities = new CopyOnWriteArrayList<>();
        final CopyOnWriteArrayList<Entity> smokeEntities = new CopyOnWriteArrayList<>();
    }

    private record CachedSlot(WeakReference<Level> levelRef, Buckets buckets) {}

    private static final Map<Level, Buckets> BY_LEVEL = new WeakHashMap<>(4);
    private static volatile CachedSlot cachedClient;
    private static volatile CachedSlot cachedServer;

    private SuperbWarfareEntityIndex() {}

    public static void onEntityAdded(Entity entity) {
        if (entity == null) {
            return;
        }
        boolean isObb = entity instanceof OBBEntity;
        boolean isSmoke = entity instanceof SmokeDecoyEntity;
        if (!isObb && !isSmoke) {
            return;
        }
        Level level = entity.m_9236_();
        if (level == null) {
            return;
        }
        Buckets buckets = getOrCreateBuckets(level);
        if (isObb) {
            buckets.obbEntities.addIfAbsent(entity);
        }
        if (isSmoke) {
            buckets.smokeEntities.addIfAbsent(entity);
        }
    }

    public static void onEntityRemoved(Entity entity) {
        if (entity == null) {
            return;
        }
        boolean isObb = entity instanceof OBBEntity;
        boolean isSmoke = entity instanceof SmokeDecoyEntity;
        if (!isObb && !isSmoke) {
            return;
        }
        Level level = entity.m_9236_();
        if (level == null) {
            return;
        }
        Buckets buckets = findBuckets(level);
        if (buckets == null) {
            return;
        }
        if (isObb) {
            buckets.obbEntities.remove(entity);
        }
        if (isSmoke) {
            buckets.smokeEntities.remove(entity);
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof Level level)) {
            return;
        }
        synchronized (BY_LEVEL) {
            BY_LEVEL.remove(level);
            // The bucket holds entities, and their Level references can keep the weak key alive.
            CachedSlot slot = level.f_46443_ ? cachedClient : cachedServer;
            if (slot != null && slot.levelRef.get() == level) {
                if (level.f_46443_) {
                    cachedClient = null;
                } else {
                    cachedServer = null;
                }
            }
        }
    }

    private static Buckets findBuckets(Level level) {
        if (level == null) {
            return null;
        }
        CachedSlot slot = level.f_46443_ ? cachedClient : cachedServer;
        if (slot != null && slot.levelRef.get() == level) {
            return slot.buckets;
        }
        synchronized (BY_LEVEL) {
            Buckets b = BY_LEVEL.get(level);
            if (b != null) {
                CachedSlot updated = new CachedSlot(new WeakReference<>(level), b);
                if (level.f_46443_) {
                    cachedClient = updated;
                } else {
                    cachedServer = updated;
                }
            }
            return b;
        }
    }

    private static Buckets getOrCreateBuckets(Level level) {
        Buckets existing = findBuckets(level);
        if (existing != null) {
            return existing;
        }
        synchronized (BY_LEVEL) {
            Buckets b = BY_LEVEL.computeIfAbsent(level, k -> new Buckets());
            CachedSlot updated = new CachedSlot(new WeakReference<>(level), b);
            if (level.f_46443_) {
                cachedClient = updated;
            } else {
                cachedServer = updated;
            }
            return b;
        }
    }

    private static boolean isActiveInLevel(Entity e, Level level) {
        return !e.m_213877_() && e.isAddedToWorld() && e.m_9236_() == level;
    }

    public static boolean hasObbEntities(Level level) {
        Buckets buckets = findBuckets(level);
        if (buckets == null || buckets.obbEntities.isEmpty()) {
            return false;
        }
        for (Entity e : buckets.obbEntities) {
            if (isActiveInLevel(e, level)) {
                return true;
            }
            buckets.obbEntities.remove(e);
        }
        return false;
    }

    /**
     * Replacement target for Superb Warfare {@code LevelMixin}'s {@code getEntities().getAll()} call.
     */
    public static Iterable<Entity> getObbEntities(Level level) {
        Buckets buckets = findBuckets(level);
        if (buckets == null || buckets.obbEntities.isEmpty()) {
            return Collections.emptyList();
        }
        List<Entity> active = null;
        for (Entity e : buckets.obbEntities) {
            if (!isActiveInLevel(e, level)) {
                buckets.obbEntities.remove(e);
                continue;
            }
            if (active == null) {
                active = new ArrayList<>(buckets.obbEntities.size());
            }
            active.add(e);
        }
        return active == null ? Collections.emptyList() : active;
    }

    /**
     * Replacement target for Superb Warfare {@code ProjectileUtilMixin}'s {@code level.getEntities(shooter, aabb.inflate(8), filter)}.
     */
    public static List<Entity> getMatchingObbEntities(Level level, Entity shooter, AABB inflatedAabb,
                                                       Predicate<? super Entity> filter) {
        Buckets buckets = findBuckets(level);
        if (buckets == null || buckets.obbEntities.isEmpty()) {
            return Collections.emptyList();
        }
        List<Entity> result = null;
        for (Entity e : buckets.obbEntities) {
            if (!isActiveInLevel(e, level)) {
                buckets.obbEntities.remove(e);
                continue;
            }
            if (e == shooter || !(e instanceof OBBEntity obbEntity) || obbEntity.enableAABB()) {
                continue;
            }
            if (!intersectsEntityOrObbs(e, obbEntity, inflatedAabb)) {
                continue;
            }
            if (filter != null && !filter.test(e)) {
                continue;
            }
            if (result == null) {
                result = new ArrayList<>(4);
            }
            result.add(e);
        }
        return result == null ? Collections.emptyList() : result;
    }

    private static boolean intersectsEntityOrObbs(Entity entity, OBBEntity obbEntity, AABB box) {
        if (entity.m_20191_().m_82381_(box)) {
            return true;
        }
        List<OBB> obbs = obbEntity.getOBBs();
        if (obbs == null) {
            return false;
        }
        for (int i = 0, n = obbs.size(); i < n; i++) {
            OBB obb = obbs.get(i);
            if (obb != null && SuperbWarfareCompat.isObbCollidingAabb(obb, box)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isNotInSmoke(Entity entity, double range) {
        if (entity == null) {
            return false;
        }
        if (entity instanceof SmokeDecoyEntity) {
            return true;
        }
        Level level = entity.m_9236_();
        Buckets buckets = findBuckets(level);
        if (buckets == null || buckets.smokeEntities.isEmpty()) {
            return true;
        }
        AABB base = entity.m_20191_();
        double minX = base.f_82288_ - range;
        double minY = base.f_82289_ - range;
        double minZ = base.f_82290_ - range;
        double maxX = base.f_82291_ + range;
        double maxY = base.f_82292_ + range;
        double maxZ = base.f_82293_ + range;

        for (Entity smoke : buckets.smokeEntities) {
            if (!isActiveInLevel(smoke, level)) {
                buckets.smokeEntities.remove(smoke);
                continue;
            }
            if (smoke == entity) {
                continue;
            }
            AABB sb = smoke.m_20191_();
            if (sb.f_82288_ < maxX && sb.f_82291_ > minX
                    && sb.f_82289_ < maxY && sb.f_82292_ > minY
                    && sb.f_82290_ < maxZ && sb.f_82293_ > minZ) {
                return false;
            }
        }
        return true;
    }

    public static boolean isNotInSmokeAnyEntity(Entity entity, double range) {
        if (entity == null) {
            return false;
        }
        Level level = entity.m_9236_();
        Buckets buckets = findBuckets(level);
        if (buckets == null || buckets.smokeEntities.isEmpty()) {
            return true;
        }
        AABB base = entity.m_20191_();
        double minX = base.f_82288_ - range;
        double minY = base.f_82289_ - range;
        double minZ = base.f_82290_ - range;
        double maxX = base.f_82291_ + range;
        double maxY = base.f_82292_ + range;
        double maxZ = base.f_82293_ + range;

        for (Entity smoke : buckets.smokeEntities) {
            if (!isActiveInLevel(smoke, level)) {
                buckets.smokeEntities.remove(smoke);
                continue;
            }
            AABB sb = smoke.m_20191_();
            if (sb.f_82288_ < maxX && sb.f_82291_ > minX
                    && sb.f_82289_ < maxY && sb.f_82292_ > minY
                    && sb.f_82290_ < maxZ && sb.f_82293_ > minZ) {
                return false;
            }
        }
        return true;
    }
}
