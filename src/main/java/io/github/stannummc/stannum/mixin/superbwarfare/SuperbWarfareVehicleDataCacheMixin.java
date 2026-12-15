package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.data.vehicle.DefaultVehicleData;
import com.atsuishio.superbwarfare.data.vehicle.VehicleData;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Eliminates {@code VehicleData.getDefault} / {@code VehicleData.compute} server- and client-thread
 * thrashing on {@code Entity.getBoundingBox()} and {@code Entity.getEyeY()} across Superb Warfare
 * {@code 0.8.8} (Java) through {@code 0.8.9.2+} (Kotlin):
 * <ul>
 *   <li>Caches {@code EntityType -> registryId} without repeated {@code ResourceLocation.toString()} allocations.</li>
 *   <li>Uses the live {@code CustomData.VEHICLE_DATA} map for loaded defaults and preserves
 *       upstream creation of a fresh default when no data is loaded for the id.</li>
 *   <li>Caches per-{@link VehicleEntity} computed {@link DefaultVehicleData} in a weak-keyed map with
 *       zero back-references to {@link VehicleEntity} (fixing {@code dataCache}'s {@code .weakValues()}
 *       GC eviction and {@code 0.8.8}/{@code 0.8.9}'s per-tick {@code onSyncedDataUpdated} cache wipes),
 *       invalidating immediately whenever {@code CustomData.VEHICLE_DATA} reloads/syncs or {@code OVERRIDE} changes.</li>
 * </ul>
 *
 * <p>Note: deliberately avoids inner classes or lambdas inside this {@code @Mixin} class so Mixin's
 * {@code InnerClassGenerator} does not synthesize helper classes into SBW's package.
 */
@Pseudo
@Mixin(value = VehicleData.class, remap = false)
public abstract class SuperbWarfareVehicleDataCacheMixin {
    @Unique
    private static final boolean STANNUM_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.sbwVehicleDataCache", "true"));

    @Unique
    private static final ConcurrentHashMap<EntityType<?>, String> STANNUM_REGISTRY_IDS =
            new ConcurrentHashMap<>(64);

    // Value layout: Object[]{ DefaultVehicleData sourceDefaultRef, String appliedOverride, DefaultVehicleData computed }
    // Zero back-references to VehicleEntity or VehicleData so WeakHashMap keys collect cleanly on entity removal.
    @Unique
    private static final Map<VehicleEntity, Object[]> STANNUM_COMPUTED_BY_VEHICLE =
            Collections.synchronizedMap(new WeakHashMap<>(64));

    // Thread-local 2-slot MRU: Object[]{ WeakReference<VehicleEntity> k0, Object[] v0, WeakReference<VehicleEntity> k1, Object[] v1 }
    @Unique
    private static final ThreadLocal<Object[]> STANNUM_COMPUTED_MRU = new ThreadLocal<>();

    @Unique
    private static volatile Map<String, ?> stannum$vehicleDataMap;
    @Unique
    private static volatile boolean stannum$vehicleDataMapResolved;

    @Unique
    private static volatile EntityDataAccessor<String> stannum$overrideAccessor;
    @Unique
    private static volatile MethodHandle stannum$isInitializedHandle;
    @Unique
    private static volatile int stannum$vehicleHandlesState; // 0 = unresolved, 1 = ready, -1 = unavailable

    @Shadow
    @Final
    public VehicleEntity vehicle;

    @Shadow
    private DefaultVehicleData cache;

    @Inject(
            method = "getRegistryId(Lnet/minecraft/world/entity/EntityType;)Ljava/lang/String;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastGetRegistryId(EntityType<?> type, CallbackInfoReturnable<String> cir) {
        if (!STANNUM_ENABLED || type == null) {
            return;
        }
        String cached = STANNUM_REGISTRY_IDS.get(type);
        if (cached != null) {
            cir.setReturnValue(cached);
            return;
        }
        ResourceLocation key = EntityType.m_20613_(type);
        if (key != null) {
            String resolved = key.toString();
            STANNUM_REGISTRY_IDS.putIfAbsent(type, resolved);
            cir.setReturnValue(resolved);
        }
    }

    @Inject(
            method = "getDefault(Ljava/lang/String;)Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastGetDefaultHead(String id, CallbackInfoReturnable<DefaultVehicleData> cir) {
        if (!STANNUM_ENABLED || id == null) {
            return;
        }
        Map<String, ?> map = stannum$getVehicleDataMap();
        if (map == null) {
            return;
        }
        Object entry = map.get(id);
        if (entry instanceof DefaultVehicleData data) {
            data.isDefaultData = false;
            cir.setReturnValue(data);
            return;
        }
    }

    @Inject(
            method = "compute(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;)Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastStaticCompute(VehicleEntity entity, CallbackInfoReturnable<DefaultVehicleData> cir) {
        if (!STANNUM_ENABLED || entity == null) {
            return;
        }
        DefaultVehicleData hit = stannum$lookupComputed(entity);
        if (hit != null) {
            cir.setReturnValue(hit);
        }
    }

    @Inject(
            method = "compute()Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$fastInstanceComputeHead(CallbackInfoReturnable<DefaultVehicleData> cir) {
        if (!STANNUM_ENABLED || this.vehicle == null) {
            return;
        }
        DefaultVehicleData hit = stannum$lookupComputed(this.vehicle);
        if (hit != null) {
            this.cache = hit;
            cir.setReturnValue(hit);
        } else if (this.cache != null && STANNUM_COMPUTED_BY_VEHICLE.containsKey(this.vehicle)) {
            // Drop a previously optimized result before upstream recomputes it.
            this.cache = null;
        }
    }

    @Inject(
            method = "compute()Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;",
            at = @At("RETURN"),
            remap = false
    )
    private void stannum$fastInstanceComputeReturn(CallbackInfoReturnable<DefaultVehicleData> cir) {
        if (!STANNUM_ENABLED || this.vehicle == null) {
            return;
        }
        DefaultVehicleData computed = cir.getReturnValue();
        if (computed != null) {
            stannum$storeComputed(this.vehicle, computed);
        }
    }

    @Unique
    private static DefaultVehicleData stannum$lookupComputed(VehicleEntity entity) {
        if (!stannum$ensureVehicleHandles()) {
            return null;
        }
        DefaultVehicleData currentDefault = stannum$getMappedDefault(entity);
        if (currentDefault == null) {
            return null;
        }
        String currentOverride = stannum$readEffectiveOverride(entity);
        if (currentOverride == null) {
            return null;
        }

        Object[] mru = STANNUM_COMPUTED_MRU.get();
        if (mru != null) {
            WeakReference<?> ref0 = (WeakReference<?>) mru[0];
            if (ref0 != null && ref0.get() == entity) {
                Object[] slot0 = (Object[]) mru[1];
                if (slot0 != null && slot0[0] == currentDefault && Objects.equals(slot0[1], currentOverride)) {
                    return (DefaultVehicleData) slot0[2];
                }
            }
            WeakReference<?> ref1 = (WeakReference<?>) mru[2];
            if (ref1 != null && ref1.get() == entity) {
                Object[] slot1 = (Object[]) mru[3];
                if (slot1 != null && slot1[0] == currentDefault && Objects.equals(slot1[1], currentOverride)) {
                    mru[2] = mru[0];
                    mru[3] = mru[1];
                    mru[0] = ref1;
                    mru[1] = slot1;
                    return (DefaultVehicleData) slot1[2];
                }
            }
        }

        Object[] slot = STANNUM_COMPUTED_BY_VEHICLE.get(entity);
        if (slot != null && slot[0] == currentDefault && Objects.equals(slot[1], currentOverride)) {
            stannum$promoteMru(entity, slot);
            return (DefaultVehicleData) slot[2];
        }
        return null;
    }

    @Unique
    private static void stannum$storeComputed(VehicleEntity entity, DefaultVehicleData computed) {
        if (!stannum$ensureVehicleHandles()) {
            return;
        }
        DefaultVehicleData currentDefault = stannum$getMappedDefault(entity);
        String currentOverride = stannum$readEffectiveOverride(entity);
        if (currentDefault == null || currentOverride == null) {
            STANNUM_COMPUTED_BY_VEHICLE.remove(entity);
            return;
        }
        Object[] slot = new Object[]{currentDefault, currentOverride, computed};
        STANNUM_COMPUTED_BY_VEHICLE.put(entity, slot);
        stannum$promoteMru(entity, slot);
    }

    @Unique
    private static void stannum$promoteMru(VehicleEntity entity, Object[] slot) {
        Object[] mru = STANNUM_COMPUTED_MRU.get();
        if (mru == null) {
            mru = new Object[4];
            STANNUM_COMPUTED_MRU.set(mru);
        }
        WeakReference<?> ref0 = (WeakReference<?>) mru[0];
        if (ref0 != null && ref0.get() == entity) {
            mru[1] = slot;
            return;
        }
        mru[2] = mru[0];
        mru[3] = mru[1];
        mru[0] = new WeakReference<>(entity);
        mru[1] = slot;
    }

    @Unique
    private static String stannum$readEffectiveOverride(VehicleEntity entity) {
        try {
            boolean init = (boolean) stannum$isInitializedHandle.invokeExact(entity);
            if (!init) {
                return "";
            }
            String raw = entity.m_20088_().m_135370_(stannum$overrideAccessor);
            return raw == null ? "" : raw;
        } catch (Throwable error) {
            return null;
        }
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static boolean stannum$ensureVehicleHandles() {
        int state = stannum$vehicleHandlesState;
        if (state != 0) {
            return state > 0;
        }
        try {
            Field overrideField = VehicleEntity.class.getField("OVERRIDE");
            Object acc = overrideField.get(null);
            if (!(acc instanceof EntityDataAccessor<?>)) {
                stannum$vehicleHandlesState = -1;
                return false;
            }
            MethodHandle initMh = MethodHandles.publicLookup().findVirtual(
                    VehicleEntity.class, "isInitialized", MethodType.methodType(boolean.class));
            stannum$overrideAccessor = (EntityDataAccessor<String>) acc;
            stannum$isInitializedHandle = initMh;
            stannum$vehicleHandlesState = 1;
            return true;
        } catch (Throwable error) {
            stannum$vehicleHandlesState = -1;
            return false;
        }
    }

    @Unique
    private static DefaultVehicleData stannum$getMappedDefault(VehicleEntity entity) {
        Map<String, ?> map = stannum$getVehicleDataMap();
        if (map != null && map.get(VehicleData.getRegistryId(entity.m_6095_())) instanceof DefaultVehicleData data) {
            return data;
        }
        return null;
    }

    @Unique
    @SuppressWarnings("unchecked")
    private static Map<String, ?> stannum$getVehicleDataMap() {
        if (stannum$vehicleDataMapResolved) {
            return stannum$vehicleDataMap;
        }
        try {
            Class<?> customDataClass = Class.forName(
                    "com.atsuishio.superbwarfare.data.CustomData",
                    true,
                    VehicleData.class.getClassLoader());
            Field field = customDataClass.getField("VEHICLE_DATA");
            if (Modifier.isFinal(field.getModifiers()) && field.get(null) instanceof Map<?, ?> map) {
                stannum$vehicleDataMap = (Map<String, ?>) map;
            }
        } catch (ReflectiveOperationException | SecurityException | LinkageError unavailable) {
            // Leave data lookups to SBW when its public data holder is unavailable.
        }
        stannum$vehicleDataMapResolved = true;
        return stannum$vehicleDataMap;
    }
}
