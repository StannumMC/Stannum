package io.github.stannummc.stannum.compat.goety.common;

import com.Polarice3.Goety.common.capabilities.misc.IMisc;
import com.Polarice3.Goety.common.capabilities.misc.MiscImp;
import com.Polarice3.Goety.common.capabilities.misc.MiscProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingEvent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Per-thread single-entity {@link IMisc} lookup cache scoped to
 * {@code com.Polarice3.Goety.common.events.ModEvents#LivingEffects(LivingEvent.LivingTickEvent)}.
 *
 * <p>Collapses 5–13 back-to-back {@code MiscCapHelper} capability queries per entity per tick
 * down to at most 1 {@code entity.getCapability(MiscProvider.CAPABILITY)} lookup with zero
 * {@code CallbackInfoReturnable} or {@code LazyOptional} allocations across both Goety
 * {@code 2.5.49.3} and {@code 2.5.60.6}.
 */
public final class GoetyLivingTickCache {
    private static final List<Slot> REGISTERED_SLOTS = new CopyOnWriteArrayList<>();
    private static final ThreadLocal<Slot> CURRENT = ThreadLocal.withInitial(() -> {
        Slot slot = new Slot();
        REGISTERED_SLOTS.add(slot);
        return slot;
    });

    static {
        GoetyLevelCleanup.register(level -> clearAll(), GoetyLivingTickCache::clearAll);
    }

    static final class VersionHandles {
        static final MethodHandle IMISC_ENCHANTER_TIME;
        static final MethodHandle IMISC_SUNSCREEN;

        static {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle enchanterTime = null;
            MethodHandle sunscreen = null;
            try {
                enchanterTime = lookup.findVirtual(
                        IMisc.class, "getEnchanterTime", MethodType.methodType(int.class));
            } catch (Throwable ignored) {
            }
            try {
                sunscreen = lookup.findVirtual(
                        IMisc.class, "getSunscreen", MethodType.methodType(int.class));
            } catch (Throwable ignored) {
            }
            IMISC_ENCHANTER_TIME = enchanterTime;
            IMISC_SUNSCREEN = sunscreen;
        }

        private VersionHandles() {}
    }

    private static final class Slot {
        LivingEntity entity;
        IMisc misc;

        void clear() {
            this.entity = null;
            this.misc = null;
        }
    }

    private GoetyLivingTickCache() {}

    public static void clearAll() {
        for (Slot slot : REGISTERED_SLOTS) {
            slot.clear();
        }
    }

    public static LivingEntity beginLivingEffects(LivingEvent.LivingTickEvent event) {
        CURRENT.get().clear();
        return event.getEntity();
    }

    public static IMisc peek(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        Slot slot = CURRENT.get();
        return slot.entity == entity ? slot.misc : null;
    }

    public static IMisc resolve(LivingEntity entity) {
        if (entity == null) {
            return new MiscImp();
        }
        Slot slot = CURRENT.get();
        if (slot.entity == entity && slot.misc != null) {
            return slot.misc;
        }
        IMisc cap = entity.getCapability(MiscProvider.CAPABILITY).orElse(null);
        IMisc resolved = cap != null ? cap : new MiscImp();
        slot.entity = entity;
        slot.misc = resolved;
        return resolved;
    }

    public static int getClientTargetID(LivingEntity entity) {
        return resolve(entity).getClientTargetID();
    }

    public static int getEnchanterTime(LivingEntity entity) {
        MethodHandle mh = VersionHandles.IMISC_ENCHANTER_TIME;
        if (mh == null) {
            return 0;
        }
        try {
            return (int) mh.invokeExact(resolve(entity));
        } catch (RuntimeException | Error unchecked) {
            throw unchecked;
        } catch (Throwable checked) {
            throw new RuntimeException(checked);
        }
    }

    public static int getShields(LivingEntity entity) {
        return resolve(entity).shieldsLeft();
    }

    public static int getShieldTime(LivingEntity entity) {
        return resolve(entity).shieldTime();
    }

    public static int getShieldCool(LivingEntity entity) {
        return resolve(entity).shieldCool();
    }

    public static int getShakeTime(LivingEntity entity) {
        int value = resolve(entity).getShakeTime();
        if (VersionHandles.IMISC_SUNSCREEN == null && value <= 0) {
            CURRENT.get().clear();
        }
        return value;
    }

    public static int getSunscreen(LivingEntity entity) {
        MethodHandle mh = VersionHandles.IMISC_SUNSCREEN;
        if (mh == null) {
            CURRENT.get().clear();
            return 0;
        }
        try {
            int value = (int) mh.invokeExact(resolve(entity));
            if (value <= 0) {
                CURRENT.get().clear();
            }
            return value;
        } catch (RuntimeException | Error unchecked) {
            throw unchecked;
        } catch (Throwable checked) {
            throw new RuntimeException(checked);
        }
    }
}
