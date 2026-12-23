package io.github.stannummc.stannum.compat.goety.render;

import com.Polarice3.Goety.client.particles.LightningEffect;
import com.Polarice3.Goety.common.blocks.entities.BrewCauldronBlockEntity;
import com.Polarice3.Goety.common.entities.hostile.Wight;
import com.Polarice3.Goety.common.entities.util.CameraShake;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.level.LevelEvent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Per-{@link Level} live tracker for {@link Wight} and {@link CameraShake}, 20 TPS particle gate
 * for {@link BrewCauldronBlockEntity}, {@code ClassValue} Goety lineage check, {@link LightningEffect}
 * idle/unload helper, and zero-allocation {@code Entity.persistentData} peek for {@code PlinthHooks}.
 */
public final class GoetyEntityRenderTracker {
    public static final boolean ENTITY_TRACKER_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyEntityTracker", "true"));
    public static final boolean CAULDRON_GATE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyCauldronGate", "true"));
    public static final boolean LIGHTNING_IDLE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyLightningIdle", "true"));
    public static final boolean PLINTH_PEEK_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.goetyPlinthPeek", "true"));

    private static final int MAX_CAULDRON_ENTRIES = 4096;

    private record CachedSlot<E>(WeakReference<Level> levelRef, CopyOnWriteArrayList<WeakReference<E>> list) {}

    private static final Map<Level, CopyOnWriteArrayList<WeakReference<Wight>>> WIGHTS_BY_LEVEL =
            new WeakHashMap<>(4);
    private static volatile CachedSlot<Wight> cachedClientWights;

    private static final Map<Level, CopyOnWriteArrayList<WeakReference<CameraShake>>> SHAKES_BY_LEVEL =
            new WeakHashMap<>(4);
    private static volatile CachedSlot<CameraShake> cachedClientShakes;

    // Render-thread-only BrewCauldron 20 TPS gate
    private static final Long2LongOpenHashMap CAULDRON_LAST_TICK = createCauldronMap();
    private static WeakReference<Level> cauldronLevelRef = new WeakReference<>(null);

    private static final ClassValue<Boolean> GOETY_LINEAGE = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
                if (c.getName().startsWith("com.Polarice3.Goety.")) {
                    return Boolean.TRUE;
                }
            }
            return Boolean.FALSE;
        }
    };

    private static final MethodHandle ENTITY_PERSISTENT_DATA_GETTER = resolveEntityPersistentDataGetter();
    private static final MethodHandle LIGHTNING_EMITTERS_GETTER = resolveLightningEmittersGetter();

    private GoetyEntityRenderTracker() {}

    private static Long2LongOpenHashMap createCauldronMap() {
        Long2LongOpenHashMap map = new Long2LongOpenHashMap(64);
        map.defaultReturnValue(Long.MIN_VALUE);
        return map;
    }

    private static MethodHandle resolveEntityPersistentDataGetter() {
        try {
            Field f = Entity.class.getDeclaredField("persistentData");
            if (f.getType() != CompoundTag.class) {
                return null;
            }
            f.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(f);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static MethodHandle resolveLightningEmittersGetter() {
        try {
            Field f = LightningEffect.class.getDeclaredField("boltEmitters");
            if (!List.class.isAssignableFrom(f.getType())) {
                return null;
            }
            f.setAccessible(true);
            return MethodHandles.lookup().unreflectGetter(f);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean canPeekPersistentData() {
        return PLINTH_PEEK_ENABLED && ENTITY_PERSISTENT_DATA_GETTER != null;
    }

    public static CompoundTag peekPersistentData(Entity entity) {
        if (entity == null || ENTITY_PERSISTENT_DATA_GETTER == null) {
            return null;
        }
        try {
            return (CompoundTag) ENTITY_PERSISTENT_DATA_GETTER.invokeExact(entity);
        } catch (Throwable ignored) {
            return entity.getPersistentData();
        }
    }

    public static boolean hasGoetyLineage(Class<?> entityClass) {
        return entityClass != null && GOETY_LINEAGE.get(entityClass);
    }

    public static boolean isLightningEmpty() {
        if (!LIGHTNING_IDLE_ENABLED || LIGHTNING_EMITTERS_GETTER == null) {
            return false;
        }
        try {
            List<?> list = (List<?>) LIGHTNING_EMITTERS_GETTER.invoke(LightningEffect.INSTANCE);
            return list == null || list.isEmpty();
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void clearLightningBolts() {
        if (LIGHTNING_EMITTERS_GETTER == null) {
            return;
        }
        try {
            List<?> list = (List<?>) LIGHTNING_EMITTERS_GETTER.invoke(LightningEffect.INSTANCE);
            if (list != null && !list.isEmpty()) {
                list.clear();
            }
        } catch (Throwable ignored) {
        }
    }

    public static void onEntityAdded(Entity entity) {
        if (entity == null) {
            return;
        }
        if (entity instanceof Wight wight) {
            Level level = wight.m_9236_();
            if (level != null) {
                trackEntity(WIGHTS_BY_LEVEL, level, wight, true);
            }
        } else if (entity instanceof CameraShake shake) {
            Level level = shake.m_9236_();
            if (level != null && level.f_46443_) {
                trackEntity(SHAKES_BY_LEVEL, level, shake, false);
            }
        }
    }

    public static void onEntityRemoved(Entity entity) {
        if (entity == null) {
            return;
        }
        if (entity instanceof Wight wight) {
            Level level = wight.m_9236_();
            if (level != null) {
                untrackEntity(WIGHTS_BY_LEVEL, level, wight, true);
            }
        } else if (entity instanceof CameraShake shake) {
            Level level = shake.m_9236_();
            if (level != null) {
                untrackEntity(SHAKES_BY_LEVEL, level, shake, false);
            }
        }
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof Level level)) {
            return;
        }
        synchronized (WIGHTS_BY_LEVEL) {
            WIGHTS_BY_LEVEL.remove(level);
            CachedSlot<Wight> slot = cachedClientWights;
            if (slot != null) {
                Level ref = slot.levelRef.get();
                if (ref == null || ref == level) {
                    cachedClientWights = null;
                }
            }
        }
        synchronized (SHAKES_BY_LEVEL) {
            SHAKES_BY_LEVEL.remove(level);
            CachedSlot<CameraShake> slot = cachedClientShakes;
            if (slot != null) {
                Level ref = slot.levelRef.get();
                if (ref == null || ref == level) {
                    cachedClientShakes = null;
                }
            }
        }
        if (level.f_46443_) {
            if (RenderSystem.isOnRenderThread()) {
                CAULDRON_LAST_TICK.clear();
                cauldronLevelRef = new WeakReference<>(null);
                clearLightningBolts();
                GoetyRenderFrameCache.clearAll();
            }
        }
    }

    public static boolean hasActiveWights(Level level) {
        CopyOnWriteArrayList<WeakReference<Wight>> list = findList(WIGHTS_BY_LEVEL, level, true);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (WeakReference<Wight> ref : list) {
            Wight w = ref.get();
            if (w != null && isActiveInLevel(w, level)) {
                return true;
            }
            if (w == null || w.m_213877_() || w.m_9236_() != level) {
                list.remove(ref);
            }
        }
        return false;
    }

    public static Wight findWight(Entity entity, Predicate<Wight> predicate) {
        if (entity == null || predicate == null) {
            return null;
        }
        Level level = entity.m_9236_();
        if (level == null) {
            return null;
        }
        CopyOnWriteArrayList<WeakReference<Wight>> list = findList(WIGHTS_BY_LEVEL, level, true);
        if (list == null || list.isEmpty()) {
            return null;
        }
        AABB searchBox = null;
        Wight result = null;
        for (WeakReference<Wight> ref : list) {
            Wight candidate = ref.get();
            if (candidate == null || candidate.m_213877_() || candidate.m_9236_() != level) {
                list.remove(ref);
                continue;
            }
            if (!candidate.isAddedToWorld() || candidate.isHallucination()) {
                continue;
            }
            if (searchBox == null) {
                searchBox = entity.m_20191_().m_82400_(64.0D);
            }
            if (candidate.m_20191_().m_82381_(searchBox) && predicate.test(candidate)) {
                result = candidate;
            }
        }
        return result;
    }

    public static boolean hasActiveCameraShakes(Level level) {
        if (level == null) {
            return false;
        }
        CopyOnWriteArrayList<WeakReference<CameraShake>> list = findList(SHAKES_BY_LEVEL, level, false);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (WeakReference<CameraShake> ref : list) {
            CameraShake shake = ref.get();
            if (shake != null && isActiveInLevel(shake, level)) {
                return true;
            }
            if (shake == null || shake.m_213877_() || shake.m_9236_() != level) {
                list.remove(ref);
            }
        }
        return false;
    }

    public static boolean allowCauldronParticleThisTick(BrewCauldronBlockEntity be) {
        if (!CAULDRON_GATE_ENABLED || be == null || !RenderSystem.isOnRenderThread()) {
            return true;
        }
        Level level = be.m_58904_();
        if (level == null) {
            return false;
        }
        if (cauldronLevelRef.get() != level || CAULDRON_LAST_TICK.size() >= MAX_CAULDRON_ENTRIES) {
            CAULDRON_LAST_TICK.clear();
            cauldronLevelRef = new WeakReference<>(level);
        }
        long posKey = be.m_58899_().m_121878_();
        long gameTime = level.m_46467_();
        long prev = CAULDRON_LAST_TICK.put(posKey, gameTime);
        return prev != gameTime;
    }

    private static boolean isActiveInLevel(Entity entity, Level level) {
        return !entity.m_213877_() && entity.isAddedToWorld() && entity.m_9236_() == level;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <E extends Entity> CopyOnWriteArrayList<WeakReference<E>> findList(
            Map<Level, CopyOnWriteArrayList<WeakReference<E>>> map, Level level, boolean isWightMap) {
        if (level == null) {
            return null;
        }
        if (level.f_46443_) {
            CachedSlot<?> slot = isWightMap ? cachedClientWights : cachedClientShakes;
            if (slot != null && slot.levelRef.get() == level) {
                return (CopyOnWriteArrayList<WeakReference<E>>) (CopyOnWriteArrayList) slot.list;
            }
        }
        synchronized (map) {
            CopyOnWriteArrayList<WeakReference<E>> list = map.get(level);
            if (list != null && level.f_46443_) {
                if (isWightMap) {
                    cachedClientWights = new CachedSlot<>(
                            new WeakReference<>(level),
                            (CopyOnWriteArrayList<WeakReference<Wight>>) (CopyOnWriteArrayList) list);
                } else {
                    cachedClientShakes = new CachedSlot<>(
                            new WeakReference<>(level),
                            (CopyOnWriteArrayList<WeakReference<CameraShake>>) (CopyOnWriteArrayList) list);
                }
            }
            return list;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <E extends Entity> void trackEntity(
            Map<Level, CopyOnWriteArrayList<WeakReference<E>>> map, Level level, E entity, boolean isWightMap) {
        CopyOnWriteArrayList<WeakReference<E>> list;
        synchronized (map) {
            list = map.computeIfAbsent(level, k -> new CopyOnWriteArrayList<>());
            if (level.f_46443_) {
                if (isWightMap) {
                    cachedClientWights = new CachedSlot<>(
                            new WeakReference<>(level),
                            (CopyOnWriteArrayList<WeakReference<Wight>>) (CopyOnWriteArrayList) list);
                } else {
                    cachedClientShakes = new CachedSlot<>(
                            new WeakReference<>(level),
                            (CopyOnWriteArrayList<WeakReference<CameraShake>>) (CopyOnWriteArrayList) list);
                }
            }
        }
        for (WeakReference<E> ref : list) {
            E existing = ref.get();
            if (existing == entity) {
                return;
            }
            if (existing == null) {
                list.remove(ref);
            }
        }
        list.add(new WeakReference<>(entity));
    }

    private static <E extends Entity> void untrackEntity(
            Map<Level, CopyOnWriteArrayList<WeakReference<E>>> map, Level level, E entity, boolean isWightMap) {
        CopyOnWriteArrayList<WeakReference<E>> list = findList(map, level, isWightMap);
        if (list == null) {
            return;
        }
        for (WeakReference<E> ref : list) {
            E existing = ref.get();
            if (existing == null || existing == entity) {
                list.remove(ref);
            }
        }
    }
}
