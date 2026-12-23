package io.github.stannummc.stannum.compat.goety.addons;

import com.Polarice3.Goety.client.render.block.ModBlockLayer;
import com.Polarice3.Goety.client.render.model.RedstoneGolemSkullModel;
import com.Polarice3.Goety.utils.MobUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.model.SkullModelBase;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.entity.PartEntity;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Predicate;

/**
 * Render-thread skull model cache (keyed by {@link EntityModelSet} and its internal roots map so
 * resource reloads and EMF re-bakes automatically invalidate) and zero-allocation target scanners
 * for {@code Goety_Cataclysm} ({@code 1.6.4} - {@code 1.9.3}).
 */
public final class GoetyCataclysmCompat {
    private static final Field ENTITY_MODEL_SET_ROOTS_FIELD = resolveRootsField();

    private static WeakReference<EntityModelSet> cachedEnderModelSetRef;
    private static WeakReference<Object> cachedEnderRootsRef;
    private static RedstoneGolemSkullModel cachedEnderSkullModel;

    private static WeakReference<EntityModelSet> cachedNmModelSetRef;
    private static WeakReference<Object> cachedNmRootsRef;
    private static SkullModelBase cachedNmSkullModel;

    private static volatile boolean nmReflectionResolved;
    private static ModelLayerLocation nmHeadLayerLocation;
    private static MethodHandle nmHeadModelConstructor;

    private GoetyCataclysmCompat() {
    }

    private static Field resolveRootsField() {
        try {
            Field f = EntityModelSet.class.getDeclaredField("roots");
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            for (Field f : EntityModelSet.class.getDeclaredFields()) {
                if (java.util.Map.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return f;
                }
            }
            return null;
        }
    }

    private static Object getRootsIdentity(EntityModelSet modelSet) {
        if (ENTITY_MODEL_SET_ROOTS_FIELD == null || modelSet == null) {
            return modelSet;
        }
        try {
            Object roots = ENTITY_MODEL_SET_ROOTS_FIELD.get(modelSet);
            return roots != null ? roots : modelSet;
        } catch (Throwable ignored) {
            return modelSet;
        }
    }

    public static RedstoneGolemSkullModel getOrBakeEnderSkullModel(EntityModelSet modelSet) {
        if (modelSet == null) {
            return null;
        }
        if (!RenderSystem.isOnRenderThread()) {
            return new RedstoneGolemSkullModel(modelSet.bakeLayer(ModBlockLayer.REDSTONE_GOLEM_SKULL));
        }
        Object roots = getRootsIdentity(modelSet);
        RedstoneGolemSkullModel existing = cachedEnderSkullModel;
        if (existing != null
                && cachedEnderModelSetRef != null && cachedEnderModelSetRef.get() == modelSet
                && cachedEnderRootsRef != null && cachedEnderRootsRef.get() == roots) {
            return existing;
        }
        RedstoneGolemSkullModel baked = new RedstoneGolemSkullModel(modelSet.bakeLayer(ModBlockLayer.REDSTONE_GOLEM_SKULL));
        cachedEnderModelSetRef = new WeakReference<>(modelSet);
        cachedEnderRootsRef = new WeakReference<>(roots);
        cachedEnderSkullModel = baked;
        return baked;
    }

    /**
     * Resolves {@code GCBlockLayer.NM_HEAD} and {@code NMHeadModel(ModelPart)} lazily via
     * {@link MethodHandle} so {@code Goety_Cataclysm 1.6.4} never loads {@code 1.9.3}-only classes.
     */
    public static SkullModelBase getOrBakeNmHeadModel(EntityModelSet modelSet) {
        if (modelSet == null || !RenderSystem.isOnRenderThread()) {
            return null;
        }
        if (!ensureNmHandlesResolved()) {
            return null;
        }
        Object roots = getRootsIdentity(modelSet);
        SkullModelBase existing = cachedNmSkullModel;
        if (existing != null
                && cachedNmModelSetRef != null && cachedNmModelSetRef.get() == modelSet
                && cachedNmRootsRef != null && cachedNmRootsRef.get() == roots) {
            return existing;
        }
        try {
            ModelPart bakedPart = modelSet.bakeLayer(nmHeadLayerLocation);
            SkullModelBase baked = (SkullModelBase) nmHeadModelConstructor.invoke(bakedPart);
            cachedNmModelSetRef = new WeakReference<>(modelSet);
            cachedNmRootsRef = new WeakReference<>(roots);
            cachedNmSkullModel = baked;
            return baked;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean ensureNmHandlesResolved() {
        if (nmReflectionResolved) {
            return nmHeadLayerLocation != null && nmHeadModelConstructor != null;
        }
        synchronized (GoetyCataclysmCompat.class) {
            if (!nmReflectionResolved) {
                try {
                    ClassLoader cl = GoetyCataclysmCompat.class.getClassLoader();
                    Class<?> layerClass = Class.forName(
                            "com.Polarice3.goety_cataclysm.client.render.block.GCBlockLayer", false, cl);
                    Field nmHeadField = layerClass.getDeclaredField("NM_HEAD");
                    nmHeadField.setAccessible(true);
                    nmHeadLayerLocation = (ModelLayerLocation) nmHeadField.get(null);

                    Class<?> modelClass = Class.forName(
                            "com.Polarice3.goety_cataclysm.client.render.model.NMHeadModel", false, cl);
                    nmHeadModelConstructor = MethodHandles.publicLookup().findConstructor(
                            modelClass, MethodType.methodType(void.class, ModelPart.class));
                } catch (Throwable ignored) {
                    nmHeadLayerLocation = null;
                    nmHeadModelConstructor = null;
                } finally {
                    nmReflectionResolved = true;
                }
            }
        }
        return nmHeadLayerLocation != null && nmHeadModelConstructor != null;
    }

    /**
     * Zero-allocation closest target lookup matching {@code WitherHomingMissile}, {@code AbyssOrb},
     * and {@code StormSerpent} semantics ({@link PartEntity} parent unwrapping + {@code MobUtil.ownedPredicate}
     * + optional {@code canHit} filter). Uses {@code distanceToSqr} (monotonic with {@code distanceTo}).
     */
    public static LivingEntity findClosestOwnedTarget(
            Level level, AABB searchBox, Entity seeker, Predicate<LivingEntity> extraFilter) {
        List<Entity> candidates = level.getEntitiesOfClass(Entity.class, searchBox);
        if (candidates.isEmpty()) {
            return null;
        }
        Predicate<LivingEntity> ownedFilter = MobUtil.ownedPredicate(seeker);
        LivingEntity best = null;
        double bestDistSqr = Double.MAX_VALUE;
        for (int i = 0, size = candidates.size(); i < size; i++) {
            Entity candidate = candidates.get(i);
            LivingEntity living = unwrapLiving(candidate);
            if (living == null) {
                continue;
            }
            if (!ownedFilter.test(living)) {
                continue;
            }
            if (extraFilter != null && !extraFilter.test(living)) {
                continue;
            }
            double distSqr = seeker.distanceToSqr(living);
            if (distSqr < bestDistSqr) {
                bestDistSqr = distSqr;
                best = living;
            }
        }
        return best;
    }

    /**
     * Zero-allocation target lookup matching {@code AbyssMark}'s exact iteration semantics
     * (last matching {@code ownedPredicate} {@link LivingEntity} in {@code getEntitiesOfClass}).
     */
    public static LivingEntity findLastOwnedTarget(Level level, AABB searchBox, Entity seeker) {
        List<Entity> candidates = level.getEntitiesOfClass(Entity.class, searchBox);
        if (candidates.isEmpty()) {
            return null;
        }
        Predicate<LivingEntity> ownedFilter = MobUtil.ownedPredicate(seeker);
        LivingEntity match = null;
        for (int i = 0, size = candidates.size(); i < size; i++) {
            LivingEntity living = unwrapLiving(candidates.get(i));
            if (living != null && ownedFilter.test(living)) {
                match = living;
            }
        }
        return match;
    }

    private static LivingEntity unwrapLiving(Entity candidate) {
        if (candidate instanceof PartEntity<?> part && part.getParent() instanceof LivingEntity parentLiving) {
            return parentLiving;
        }
        if (candidate instanceof LivingEntity living) {
            return living;
        }
        return null;
    }

    public static void clearRenderCaches() {
        cachedEnderSkullModel = null;
        cachedEnderModelSetRef = null;
        cachedEnderRootsRef = null;
        cachedNmSkullModel = null;
        cachedNmModelSetRef = null;
        cachedNmRootsRef = null;
    }
}
