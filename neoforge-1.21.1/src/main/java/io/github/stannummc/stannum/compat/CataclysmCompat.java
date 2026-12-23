package io.github.stannummc.stannum.compat;

import com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Per-tick particle/audio budgets, reusable mutable positions, and per-{@link Level}
 * {@code ScreenShake_Entity} live index for L_Ender's Cataclysm.
 *
 * Uses {@link WeakReference} for both cached level slots and tracked entities so values never
 * strongly retain {@link Level} keys across world switches or disconnects.
 */
public final class CataclysmCompat {
    public static int rendererGeneration;
    public static final boolean VOID_RUNE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastVoidRune", "true"));
    public static final boolean VOID_FORGE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastVoidForge", "true"));
    public static final boolean SCREEN_SHAKE_INDEX_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmScreenShakeIndex", "true"));
    public static final boolean FAST_ITEM_RENDERER_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cataclysmFastItemRenderer", "true"));

    public static final int PRIMARY_RUNE_DEBRIS = 40;
    public static final int SECONDARY_RUNE_DEBRIS = 12;
    public static final int PRIMARY_RUNES_PER_TICK = 2;
    public static final int MAX_DEBRIS_PER_TICK = 240;
    public static final int MAX_RISING_SOUNDS_PER_TICK = 4;

    public static final class MutablePosPair {
        public final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        public final BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
    }

    private record CachedLevelSlot(
            WeakReference<Object> levelRef,
            CopyOnWriteArrayList<WeakReference<Object>> entities
    ) {}

    private static final Object BUDGET_LOCK = new Object();
    private static long debrisGameTime = Long.MIN_VALUE;
    private static int debrisRunesInTick;
    private static int debrisEmittedInTick;

    private static long soundGameTime = Long.MIN_VALUE;
    private static int soundsEmittedInTick;

    private static final Map<Object, CopyOnWriteArrayList<WeakReference<Object>>> SHAKES_BY_LEVEL =
            new WeakHashMap<>(4);
    private static volatile CachedLevelSlot cachedClientSlot;

    private static final ThreadLocal<MutablePosPair> POS_PAIR =
            ThreadLocal.withInitial(MutablePosPair::new);

    private CataclysmCompat() {}

    public static MutablePosPair borrowPosPair() {
        return POS_PAIR.get();
    }

    public static int acquireVoidRuneDebrisBudget(long gameTime) {
        synchronized (BUDGET_LOCK) {
            if (gameTime != debrisGameTime) {
                debrisGameTime = gameTime;
                debrisRunesInTick = 0;
                debrisEmittedInTick = 0;
            }
            int runeIndex = debrisRunesInTick++;
            int remaining = MAX_DEBRIS_PER_TICK - debrisEmittedInTick;
            if (remaining <= 0) {
                return 0;
            }
            int desired = runeIndex < PRIMARY_RUNES_PER_TICK
                    ? PRIMARY_RUNE_DEBRIS
                    : SECONDARY_RUNE_DEBRIS;
            int granted = Math.min(desired, remaining);
            debrisEmittedInTick += granted;
            return granted;
        }
    }

    public static boolean acquireVoidRuneSoundSlot(long gameTime) {
        synchronized (BUDGET_LOCK) {
            if (gameTime != soundGameTime) {
                soundGameTime = gameTime;
                soundsEmittedInTick = 0;
            }
            if (soundsEmittedInTick >= MAX_RISING_SOUNDS_PER_TICK) {
                return false;
            }
            soundsEmittedInTick++;
            return true;
        }
    }

    public static void resetBudgets() {
        synchronized (BUDGET_LOCK) {
            debrisGameTime = Long.MIN_VALUE;
            debrisRunesInTick = 0;
            debrisEmittedInTick = 0;
            soundGameTime = Long.MIN_VALUE;
            soundsEmittedInTick = 0;
        }
    }

    public static void onEntityAdded(Entity entity) {
        if (entity == null || !ScreenShakeBridge.isScreenShake(entity)) {
            return;
        }
        Level level = entity.level();
        if (level == null || !level.isClientSide) {
            return;
        }
        trackForLevelKey(level, entity, true);
    }

    public static void onEntityRemoved(Entity entity) {
        if (entity == null || !ScreenShakeBridge.isScreenShake(entity)) {
            return;
        }
        Level level = entity.level();
        if (level == null) {
            return;
        }
        untrackForLevelKey(level, entity);
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof Level level)) {
            return;
        }
        unloadLevelKey(level);
        if (level.isClientSide) {
            resetBudgets();
        }
    }

    public static boolean hasActiveScreenShakes(Level level) {
        if (level == null) {
            return false;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(level, level.isClientSide);
        if (list == null || list.isEmpty()) {
            return false;
        }
        for (WeakReference<Object> ref : list) {
            Object raw = ref.get();
            if (raw instanceof Entity entity && isActiveInLevel(entity, level)) {
                return true;
            }
            list.remove(ref);
        }
        return false;
    }

    public static float computeScreenShakeAmount(Player player, float delta) {
        if (player == null) {
            return 0.0F;
        }
        Level level = player.level();
        if (level == null) {
            return 0.0F;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(level, level.isClientSide);
        if (list == null || list.isEmpty()) {
            return 0.0F;
        }
        return ScreenShakeBridge.computeAmount(list, level, player, delta);
    }

    // Package-private lifecycle hooks for deterministic unit testing without full Level bootstrap.
    static void trackForLevelKey(Object levelKey, Object entityObj, boolean cacheSlot) {
        if (levelKey == null || entityObj == null) {
            return;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = getOrCreateList(levelKey, cacheSlot);
        for (WeakReference<Object> ref : list) {
            Object existing = ref.get();
            if (existing == entityObj) {
                return;
            }
            if (existing == null) {
                list.remove(ref);
            }
        }
        list.add(new WeakReference<>(entityObj));
    }

    static void untrackForLevelKey(Object levelKey, Object entityObj) {
        if (levelKey == null || entityObj == null) {
            return;
        }
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(levelKey, true);
        if (list == null) {
            return;
        }
        for (WeakReference<Object> ref : list) {
            Object existing = ref.get();
            if (existing == null || existing == entityObj) {
                list.remove(ref);
            }
        }
    }

    static void unloadLevelKey(Object levelKey) {
        if (levelKey == null) {
            return;
        }
        synchronized (SHAKES_BY_LEVEL) {
            SHAKES_BY_LEVEL.remove(levelKey);
            CachedLevelSlot slot = cachedClientSlot;
            if (slot != null) {
                Object cached = slot.levelRef.get();
                if (cached == null || cached == levelKey) {
                    cachedClientSlot = null;
                }
            }
        }
    }

    static int countLiveTrackedForKey(Object levelKey) {
        CopyOnWriteArrayList<WeakReference<Object>> list = findList(levelKey, true);
        if (list == null || list.isEmpty()) {
            return 0;
        }
        int live = 0;
        for (WeakReference<Object> ref : list) {
            if (ref.get() != null) {
                live++;
            } else {
                list.remove(ref);
            }
        }
        return live;
    }

    private static CopyOnWriteArrayList<WeakReference<Object>> findList(Object levelKey, boolean checkClientCache) {
        if (levelKey == null) {
            return null;
        }
        if (checkClientCache) {
            CachedLevelSlot slot = cachedClientSlot;
            if (slot != null && slot.levelRef.get() == levelKey) {
                return slot.entities;
            }
        }
        synchronized (SHAKES_BY_LEVEL) {
            CopyOnWriteArrayList<WeakReference<Object>> list = SHAKES_BY_LEVEL.get(levelKey);
            if (list != null && checkClientCache) {
                cachedClientSlot = new CachedLevelSlot(new WeakReference<>(levelKey), list);
            }
            return list;
        }
    }

    private static CopyOnWriteArrayList<WeakReference<Object>> getOrCreateList(
            Object levelKey, boolean updateClientCache) {
        CopyOnWriteArrayList<WeakReference<Object>> existing = findList(levelKey, updateClientCache);
        if (existing != null) {
            return existing;
        }
        synchronized (SHAKES_BY_LEVEL) {
            CopyOnWriteArrayList<WeakReference<Object>> list = SHAKES_BY_LEVEL.computeIfAbsent(
                    levelKey, k -> new CopyOnWriteArrayList<>());
            if (updateClientCache) {
                cachedClientSlot = new CachedLevelSlot(new WeakReference<>(levelKey), list);
            }
            return list;
        }
    }

    static boolean isActiveInLevel(Entity entity, Level level) {
        return entity.isAlive() && !entity.isRemoved() && entity.isAddedToLevel() && entity.level() == level;
    }

    private static final class ScreenShakeBridge {
        static boolean isScreenShake(Entity entity) {
            return entity instanceof ScreenShake_Entity;
        }

        static float computeAmount(List<WeakReference<Object>> refs, Level level, Player player, float delta) {
            float shakeAmount = 0.0F;
            AABB searchBox = null;
            for (WeakReference<Object> ref : refs) {
                Object raw = ref.get();
                if (!(raw instanceof ScreenShake_Entity shake) || !isActiveInLevel(shake, level)) {
                    refs.remove(ref);
                    continue;
                }
                if (searchBox == null) {
                    searchBox = player.getBoundingBox().inflate(48.0D, 48.0D, 48.0D);
                }
                if (shake.getBoundingBox().intersects(searchBox) && shake.distanceTo(player) < shake.getRadius()) {
                    shakeAmount += shake.getShakeAmount(player, delta);
                }
            }
            return shakeAmount > 1.0F ? 1.0F : shakeAmount;
        }
    }
}
