package io.github.stannummc.stannum.compat.xaero;

import io.github.stannummc.stannum.compat.OptimizationWarnings;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.scores.Team;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;

/**
 * Render-thread and radar helpers for Xaero's World Map (1.39.4-1.47.0+)
 * and Xaero's Minimap (25.2.0-26.6.0+).
 */
public final class XaeroRenderRadarCompat {
    public static final boolean GLOW_CACHE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.xaeroFastGlowCache", "true"));
    public static final boolean FAST_PALETTE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.xaeroFastPalette", "true"));
    public static final boolean FAST_RADAR_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.xaeroFastRadar", "true"));

    // 4-way set-associative identity cache (1024 sets * 4 ways = 4096 entries per thread).
    static final int GLOW_SET_BITS = 10;
    static final int GLOW_WAYS = 4;
    static final int GLOW_CAPACITY = (1 << GLOW_SET_BITS) * GLOW_WAYS;
    private static final int GLOW_SET_MASK = (1 << GLOW_SET_BITS) - 1;

    private static final AtomicInteger GLOW_EPOCH = new AtomicInteger(1);
    private static final ThreadLocal<GlowCache> GLOW_CACHE = ThreadLocal.withInitial(GlowCache::new);
    private static final ThreadLocal<RadarTickState> RADAR_TICK = ThreadLocal.withInitial(RadarTickState::new);
    private static volatile boolean glowCacheDisabled;

    private static final boolean BASE_ENTITY_SHORT_CIRCUIT_SAFE = detectBaseEntityShortCircuitSafe();
    private static final ClassValue<Boolean> OVERRIDES_IS_INVISIBLE_TO = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return detectOverridesIsInvisibleTo(type);
        }
    };

    private XaeroRenderRadarCompat() {}

    @SuppressWarnings("deprecation")
    public static int getCachedLightEmission(BlockState state) {
        if (!GLOW_CACHE_ENABLED || glowCacheDisabled || state == null) {
            return state.m_60791_();
        }
        try {
            return GLOW_CACHE.get().getOrComputeLightEmission(state);
        } catch (Throwable failure) {
            glowCacheDisabled = true;
            OptimizationWarnings.fallback("XaeroRenderRadarCompat.glowCache", "BlockState.getLightEmission", failure);
            return state.m_60791_();
        }
    }

    public static int getCachedIntByIdentity(Object key, IntSupplier computer) {
        if (key == null) {
            return computer.getAsInt();
        }
        return GLOW_CACHE.get().getOrCompute(key, computer);
    }

    public static void invalidateGlowCache() {
        GLOW_EPOCH.incrementAndGet();
    }

    static void resetGlowCacheForTest() {
        glowCacheDisabled = false;
        GLOW_EPOCH.incrementAndGet();
    }

    static boolean isGlowCacheDisabledForTest() {
        return glowCacheDisabled;
    }

    public static void beginRadarTick() {
        RadarTickState tick = RADAR_TICK.get();
        tick.active = true;
        tick.ringSuppressesInvisibility = -1;
    }

    public static void endRadarTick() {
        RadarTickState tick = RADAR_TICK.get();
        tick.active = false;
        tick.ringSuppressesInvisibility = -1;
    }

    public static boolean isEntityInvisibleToPlayer(Entity entity, Player player) {
        if (!FAST_RADAR_ENABLED || entity == null || player == null) {
            return entity.m_20177_(player);
        }
        if (!BASE_ENTITY_SHORT_CIRCUIT_SAFE || OVERRIDES_IS_INVISIBLE_TO.get(entity.getClass())) {
            return entity.m_20177_(player);
        }
        // Vanilla Entity.m_20177_(Player) (and Iron's Spellbooks EntityMixin.isInvisibleTo)
        // always evaluates to false when !entity.isInvisible() (m_20145_()).
        if (!entity.m_20145_()) {
            return false;
        }
        if (player.m_5833_()) {
            return false;
        }
        RadarTickState tick = RADAR_TICK.get();
        if (tick.active) {
            if (tick.ringSuppressesInvisibility == 1) {
                return false;
            }
            Team team = entity.m_5647_();
            if (tick.ringSuppressesInvisibility == 0) {
                return !(team != null && player.m_5647_() == team && team.m_6259_());
            }
            boolean result = entity.m_20177_(player);
            if (team == null) {
                // Non-spectator player + invisible teamless base-method entity:
                // vanilla returns true unless suppressed (e.g. Iron's Spellbooks Invisibility Ring).
                tick.ringSuppressesInvisibility = (byte) (result ? 0 : 1);
            }
            return result;
        }
        return entity.m_20177_(player);
    }

    public static boolean overridesIsInvisibleTo(Class<?> entityClass) {
        return OVERRIDES_IS_INVISIBLE_TO.get(entityClass);
    }

    public static boolean isBaseEntityShortCircuitSafe() {
        return BASE_ENTITY_SHORT_CIRCUIT_SAFE;
    }

    static boolean detectOverridesIsInvisibleTo(Class<?> entityClass) {
        if (entityClass == Entity.class) {
            return false;
        }
        try {
            Method m = entityClass.getMethod("m_20177_", Player.class);
            return m.getDeclaringClass() != Entity.class;
        } catch (NoSuchMethodException ignored) {
            try {
                Method m = entityClass.getMethod("isInvisibleTo", Player.class);
                return m.getDeclaringClass() != Entity.class;
            } catch (NoSuchMethodException ignoredAgain) {
                return true;
            }
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean detectBaseEntityShortCircuitSafe() {
        try {
            boolean ironsMixinPresent = isClassPresent("io.redspace.ironsspellbooks.mixin.EntityMixin");
            int knownIronsHandlers = 0;
            for (Method method : Entity.class.getDeclaredMethods()) {
                String name = method.getName();
                if (name.indexOf('$') < 0) {
                    continue;
                }
                Class<?>[] params = method.getParameterTypes();
                boolean mentionsTarget = name.contains("$m_20177_") || name.contains("$isInvisibleTo")
                        || name.endsWith("$m_20177_") || name.endsWith("$isInvisibleTo");
                boolean playerCirSignature = params.length >= 2
                        && params[0] == Player.class
                        && params[1] == CallbackInfoReturnable.class;
                if (!mentionsTarget && !playerCirSignature) {
                    continue;
                }
                if (ironsMixinPresent
                        && params.length == 2
                        && playerCirSignature
                        && name.startsWith("handler$")
                        && name.endsWith("$isInvisibleTo")
                        && knownIronsHandlers == 0) {
                    knownIronsHandlers++;
                    continue;
                }
                return false;
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isClassPresent(String binaryName) {
        String resource = binaryName.replace('.', '/') + ".class";
        ClassLoader loader = XaeroRenderRadarCompat.class.getClassLoader();
        return loader != null && loader.getResource(resource) != null;
    }

    static int smearIdentity(int hash) {
        int h = hash * 0x9E3779B9;
        return h ^ (h >>> 16);
    }

    private static final class GlowCache {
        private final Object[] keys = new Object[GLOW_CAPACITY];
        private final int[] values = new int[GLOW_CAPACITY];
        private int epoch = GLOW_EPOCH.get();
        private int replaceCursor;

        @SuppressWarnings("deprecation")
        int getOrComputeLightEmission(BlockState state) {
            int currentEpoch = GLOW_EPOCH.get();
            if (epoch != currentEpoch) {
                Arrays.fill(keys, null);
                epoch = currentEpoch;
            }
            int base = (smearIdentity(System.identityHashCode(state)) & GLOW_SET_MASK) << 2;
            if (keys[base] == state) {
                return values[base];
            }
            if (keys[base + 1] == state) {
                return values[base + 1];
            }
            if (keys[base + 2] == state) {
                return values[base + 2];
            }
            if (keys[base + 3] == state) {
                return values[base + 3];
            }

            int computed = state.m_60791_();
            for (int way = 0; way < GLOW_WAYS; way++) {
                int slot = base + way;
                if (keys[slot] == null) {
                    keys[slot] = state;
                    values[slot] = computed;
                    return computed;
                }
            }
            int victim = base + (replaceCursor++ & (GLOW_WAYS - 1));
            keys[victim] = state;
            values[victim] = computed;
            return computed;
        }

        int getOrCompute(Object key, IntSupplier computer) {
            int currentEpoch = GLOW_EPOCH.get();
            if (epoch != currentEpoch) {
                Arrays.fill(keys, null);
                epoch = currentEpoch;
            }
            int base = (smearIdentity(System.identityHashCode(key)) & GLOW_SET_MASK) << 2;
            if (keys[base] == key) {
                return values[base];
            }
            if (keys[base + 1] == key) {
                return values[base + 1];
            }
            if (keys[base + 2] == key) {
                return values[base + 2];
            }
            if (keys[base + 3] == key) {
                return values[base + 3];
            }

            int computed = computer.getAsInt();
            for (int way = 0; way < GLOW_WAYS; way++) {
                int slot = base + way;
                if (keys[slot] == null) {
                    keys[slot] = key;
                    values[slot] = computed;
                    return computed;
                }
            }
            int victim = base + (replaceCursor++ & (GLOW_WAYS - 1));
            keys[victim] = key;
            values[victim] = computed;
            return computed;
        }
    }

    private static final class RadarTickState {
        // Primitive-only fields: never retains Entity, Player, Team, or Level references.
        boolean active;
        byte ringSuppressesInvisibility = -1;
    }
}
