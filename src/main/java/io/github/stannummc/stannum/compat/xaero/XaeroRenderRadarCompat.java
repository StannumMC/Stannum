package io.github.stannummc.stannum.compat.xaero;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Team;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * Render-thread and radar helpers for Xaero's World Map (1.39.4-1.47.0+)
 * and Xaero's Minimap (25.2.0-26.6.0+).
 */
public final class XaeroRenderRadarCompat {
    public static final boolean FAST_PALETTE_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.xaeroFastPalette", "true"));
    public static final boolean FAST_RADAR_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.xaeroFastRadar", "true"));

    private static final ThreadLocal<RadarTickState> RADAR_TICK = ThreadLocal.withInitial(RadarTickState::new);

    private static final boolean BASE_ENTITY_SHORT_CIRCUIT_SAFE = detectBaseEntityShortCircuitSafe();
    private static final ClassValue<Boolean> OVERRIDES_IS_INVISIBLE_TO = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return detectOverridesIsInvisibleTo(type);
        }
    };

    private XaeroRenderRadarCompat() {}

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

    private static final class RadarTickState {
        // Primitive-only fields: never retains Entity, Player, Team, or Level references.
        boolean active;
        byte ringSuppressesInvisibility = -1;
    }
}
