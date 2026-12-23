package io.github.stannummc.stannum.compat.goety.addons;

import com.mega.revelationfix.api.event.entity.LivingHurtByTargetGoalEvent;
import com.mega.revelationfix.api.event.entity.StandOnFluidEvent;
import com.mega.revelationfix.client.renderer.VFRBuilders;
import com.mega.revelationfix.common.config.ClientConfig;
import com.mega.revelationfix.common.event.handler.ClientEventHandler;
import com.mega.revelationfix.common.item.armor.ModArmorMaterials;
import com.mega.revelationfix.mixin.SyncEntityDataAccessor;
import com.mega.revelationfix.util.entity.EntityActuallyHurt;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventListener;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shared runtime helpers and caches for {@code RevelationFix} ({@code 4.0} - {@code 4.9}) and
 * its cross-mod interactions with {@code GoetyRevelation}.
 */
public final class RevelationFixCompat {
    public enum ListenerMode {
        NONE,
        BUILTIN_ONLY,
        EXTERNAL
    }

    private static final int FORGE_BUS_ID = resolveForgeBusId();

    /**
     * Exact deduplicated integer offsets corresponding to {@code EntityMixin.fluidCollision}'s
     * 12 {@code {0.5/0.0/-0.5, 0.0/-1.0, 0.5/0.0/-0.5}} offsets under {@code BlockPos.containing},
     * preserving first-seen evaluation order.
     */
    private static final int[][] FLUID_OFFSETS = {
            {0, 0, 0},
            {0, -1, 0},
            {0, 0, -1},
            {-1, 0, 0},
            {-1, -1, 0},
            {-1, 0, -1}
    };
    private static final double SHAPE_EPSILON = 1.0E-7D;

    private static final ThreadLocal<BlockPos.MutableBlockPos> FLUID_POS_SCRATCH =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private static volatile CachedListenerSnapshot fluidListenerSnapshot;
    private static volatile CachedListenerSnapshot hurtByTargetListenerSnapshot;

    private static final EntityDataAccessor<Float> VANILLA_LIVING_HEALTH_ACCESSOR = resolveVanillaHealthAccessor();
    private static final ClassValue<List<EntityDataAccessor<?>>> SUBCLASS_HEALTH_ACCESSORS = new ClassValue<>() {
        @Override
        protected List<EntityDataAccessor<?>> computeValue(Class<?> type) {
            if (!LivingEntity.class.isAssignableFrom(type) || type == LivingEntity.class) {
                return Collections.emptyList();
            }
            ArrayList<EntityDataAccessor<?>> found = new ArrayList<>(2);
            for (Class<?> c = type; c != null && c != LivingEntity.class && c != Object.class; c = c.getSuperclass()) {
                try {
                    for (Field f : c.getDeclaredFields()) {
                        if (!Modifier.isStatic(f.getModifiers())
                                || !EntityDataAccessor.class.isAssignableFrom(f.getType())) {
                            continue;
                        }
                        String upper = f.getName().toUpperCase(Locale.ROOT);
                        if (!upper.contains("HEALTH") || upper.contains("MAX_HEALTH") || upper.contains("MAXHEALTH")) {
                            continue;
                        }
                        f.setAccessible(true);
                        Object val = f.get(null);
                        if (val instanceof EntityDataAccessor<?> accessor) {
                            found.add(accessor);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            return found.isEmpty() ? Collections.emptyList() : List.copyOf(found);
        }
    };
    private static final ConcurrentHashMap<Class<?>, Optional<EntityActuallyHurt.IndexAndType>> RESOLVED_HEALTH_DATA =
            new ConcurrentHashMap<>();

    private static final ClassValue<byte[]> SPELL_GOAL_CACHE = new ClassValue<>() {
        @Override
        protected byte[] computeValue(Class<?> type) {
            return new byte[1]; // 0 = unknown, 1 = false, 2 = true
        }
    };

    private static volatile List<?> cachedVanillaItemsRef;
    private static volatile Object[] cachedVanillaItemsArray = new Object[0];
    private static volatile Set<?> cachedPuzzleKeysRef;
    private static volatile Object[] cachedPuzzleKeysArray = new Object[0];

    private static volatile boolean deadListenersUnregistered;

    private RevelationFixCompat() {
    }

    private static int resolveForgeBusId() {
        try {
            if (MinecraftForge.EVENT_BUS instanceof EventBus bus) {
                Field f = EventBus.class.getDeclaredField("busID");
                f.setAccessible(true);
                return f.getInt(bus);
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    @SuppressWarnings("unchecked")
    private static EntityDataAccessor<Float> resolveVanillaHealthAccessor() {
        for (String name : new String[]{"f_20961_", "DATA_HEALTH_ID"}) {
            try {
                Field f = LivingEntity.class.getDeclaredField(name);
                f.setAccessible(true);
                Object val = f.get(null);
                if (val instanceof EntityDataAccessor<?> accessor) {
                    return (EntityDataAccessor<Float>) accessor;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public static ListenerMode getStandOnFluidListenerMode() {
        if (FORGE_BUS_ID < 0) {
            return ListenerMode.EXTERNAL;
        }
        try {
            ListenerList list = EventListenerHelper.getListenerList(StandOnFluidEvent.class);
            IEventListener[] listeners = list.getListeners(FORGE_BUS_ID);
            CachedListenerSnapshot snap = fluidListenerSnapshot;
            if (snap != null && snap.listeners == listeners) {
                return snap.mode;
            }
            ListenerMode computed = classifyListeners(listeners);
            fluidListenerSnapshot = new CachedListenerSnapshot(listeners, computed);
            return computed;
        } catch (Throwable ignored) {
            return ListenerMode.EXTERNAL;
        }
    }

    public static ListenerMode getHurtByTargetListenerMode() {
        if (FORGE_BUS_ID < 0) {
            return ListenerMode.EXTERNAL;
        }
        try {
            ListenerList list = EventListenerHelper.getListenerList(LivingHurtByTargetGoalEvent.CanUse.class);
            IEventListener[] listeners = list.getListeners(FORGE_BUS_ID);
            CachedListenerSnapshot snap = hurtByTargetListenerSnapshot;
            if (snap != null && snap.listeners == listeners) {
                return snap.mode;
            }
            ListenerMode computed = classifyListeners(listeners);
            hurtByTargetListenerSnapshot = new CachedListenerSnapshot(listeners, computed);
            return computed;
        } catch (Throwable ignored) {
            return ListenerMode.EXTERNAL;
        }
    }

    private static ListenerMode classifyListeners(IEventListener[] listeners) {
        if (listeners == null || listeners.length == 0) {
            return ListenerMode.NONE;
        }
        IEventListener only = null;
        int count = 0;
        for (IEventListener listener : listeners) {
            if (listener == null || listener instanceof EventPriority) {
                continue;
            }
            count++;
            if (count > 1) {
                return ListenerMode.EXTERNAL;
            }
            only = listener;
        }
        if (count == 0) {
            return ListenerMode.NONE;
        }
        String desc = String.valueOf(only);
        if (desc.contains("com.mega.revelationfix.")
                || only.getClass().getName().startsWith("com.mega.revelationfix.")) {
            return ListenerMode.BUILTIN_ONLY;
        }
        return ListenerMode.EXTERNAL;
    }

    public static boolean canBuiltinStandOnFluidCancel(LivingEntity entity) {
        if (!(entity instanceof Player player) || entity.m_6144_()) {
            return false;
        }
        ItemStack feet = player.m_6844_(EquipmentSlot.FEET);
        return !feet.m_41619_()
                && feet.m_41720_() instanceof ArmorItem armor
                && armor.m_40401_() == ModArmorMaterials.APOCALYPTIUM;
    }

    /**
     * Exact zero-allocation replacement for {@code EntityMixin#fluidCollision(Vec3)}.
     */
    public static Vec3 evaluateFluidCollision(Entity self, Vec3 original) {
        if (original == null || original.f_82480_ > 0.0D || !(self instanceof LivingEntity living)) {
            return original;
        }
        ListenerMode mode = getStandOnFluidListenerMode();
        if (mode == ListenerMode.NONE) {
            return original;
        }
        if (mode == ListenerMode.BUILTIN_ONLY && !canBuiltinStandOnFluidCancel(living)) {
            return original;
        }

        Level level = living.m_20193_();
        BlockPos sourcePos = living.m_20183_();
        int sx = sourcePos.m_123341_();
        int sy = sourcePos.m_123342_();
        int sz = sourcePos.m_123343_();

        AABB bb = living.m_20191_();
        double infMinX = bb.f_82288_ - 0.5D;
        double infMinY = bb.f_82289_ - 0.5D;
        double infMinZ = bb.f_82290_ - 0.5D;
        double infMaxX = bb.f_82291_ + 0.5D;
        double infMaxY = bb.f_82292_ + 0.5D;
        double infMaxZ = bb.f_82293_ + 0.5D;
        double entityY = living.m_20186_();

        BlockPos.MutableBlockPos mutablePos = FLUID_POS_SCRATCH.get();
        double highestValue = original.f_82480_;
        FluidState highestFluid = null;

        for (int[] offset : FLUID_OFFSETS) {
            int px = sx + offset[0];
            int py = sy + offset[1];
            int pz = sz + offset[2];
            double sMinX = px;
            double sMaxX = sMinX + 1.0D;
            if (sMaxX - infMinX <= SHAPE_EPSILON || infMaxX - sMinX <= SHAPE_EPSILON) {
                continue;
            }
            double sMinZ = pz;
            double sMaxZ = sMinZ + 1.0D;
            if (sMaxZ - infMinZ <= SHAPE_EPSILON || infMaxZ - sMinZ <= SHAPE_EPSILON) {
                continue;
            }
            mutablePos.m_122178_(px, py, pz);
            FluidState fluidState = level.m_6425_(mutablePos);
            if (fluidState.m_76178_()) {
                continue;
            }
            double sMinY = (double) ((float) py + fluidState.m_76182_());
            double sMaxY = sMinY + 1.0D;
            if (sMaxY - infMinY <= SHAPE_EPSILON || infMaxY - sMinY <= SHAPE_EPSILON) {
                continue;
            }
            double height = sMaxY - entityY - 1.0D;
            if (highestValue < height) {
                highestValue = height;
                highestFluid = fluidState;
            }
        }

        if (highestFluid == null) {
            return original;
        }
        StandOnFluidEvent event = new StandOnFluidEvent(living, highestFluid);
        MinecraftForge.EVENT_BUS.post(event);
        if (event.isCanceled()) {
            living.f_19789_ = 0.0F;
            living.m_6853_(true);
            return new Vec3(original.f_82479_, highestValue, original.f_82481_);
        }
        return original;
    }

    /**
     * Thread-safe, strictly read-only replacement for {@code RF 4.0}'s {@code EntityActuallyHurt.checkAndSave}.
     * Never mutates live entity health and synchronizes writes to {@code entityHealthData}.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static EntityActuallyHurt.IndexAndType resolveHealthDataReadOnly(LivingEntity living) {
        if (living == null) {
            return EntityActuallyHurt.NULL_DATA;
        }
        Class<?> klass = living.getClass();
        Optional<EntityActuallyHurt.IndexAndType> existing = RESOLVED_HEALTH_DATA.get(klass);
        if (existing != null) {
            return existing.orElse(EntityActuallyHurt.NULL_DATA);
        }

        EntityActuallyHurt.IndexAndType resolved = computeHealthDataForInstance(living, klass);
        Optional<EntityActuallyHurt.IndexAndType> wrapped = Optional.ofNullable(resolved);
        RESOLVED_HEALTH_DATA.putIfAbsent(klass, wrapped);

        String className = klass.getName();
        synchronized (EntityActuallyHurt.entityHealthData) {
            if (!EntityActuallyHurt.entityHealthData.containsKey(className) && resolved != null) {
                EntityActuallyHurt.entityHealthData.put(className, resolved);
            }
        }
        return resolved != null ? resolved : EntityActuallyHurt.NULL_DATA;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static EntityActuallyHurt.IndexAndType computeHealthDataForInstance(LivingEntity living, Class<?> klass) {
        String className = klass.getName();
        if ((living instanceof Player || className.startsWith("net.minecraft."))
                && VANILLA_LIVING_HEALTH_ACCESSOR != null) {
            return new EntityActuallyHurt.IndexAndType(VANILLA_LIVING_HEALTH_ACCESSOR.m_135015_(), true);
        }

        SynchedEntityData synchedData = living.m_20088_();
        if (synchedData instanceof SyncEntityDataAccessor syncAccessor) {
            List<EntityDataAccessor<?>> customAccessors = SUBCLASS_HEALTH_ACCESSORS.get(klass);
            for (EntityDataAccessor<?> acc : customAccessors) {
                try {
                    SynchedEntityData.DataItem<?> item =
                            EntityActuallyHurt.getItem(syncAccessor, (EntityDataAccessor) acc);
                    if (item != null) {
                        Object val = item.m_135403_();
                        if (val instanceof Float) {
                            return new EntityActuallyHurt.IndexAndType(acc.m_135015_(), true);
                        }
                        if (val instanceof Double) {
                            return new EntityActuallyHurt.IndexAndType(acc.m_135015_(), false);
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            if (VANILLA_LIVING_HEALTH_ACCESSOR != null) {
                try {
                    SynchedEntityData.DataItem<Float> vanillaItem =
                            EntityActuallyHurt.getItem(syncAccessor, VANILLA_LIVING_HEALTH_ACCESSOR);
                    if (vanillaItem != null) {
                        return new EntityActuallyHurt.IndexAndType(VANILLA_LIVING_HEALTH_ACCESSOR.m_135015_(), true);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return VANILLA_LIVING_HEALTH_ACCESSOR != null
                ? new EntityActuallyHurt.IndexAndType(VANILLA_LIVING_HEALTH_ACCESSOR.m_135015_(), true)
                : EntityActuallyHurt.NULL_DATA;
    }

    /**
     * Handles {@code RF 4.0}'s {@code ClientEventHandler.drawTrails}: skips {@code new PoseStack()}
     * and {@code new Transformation(...)} ({@code MatrixUtil.svdDecompose}) whenever trails are
     * disabled or empty, and copies {@code Matrix4f}/{@code Matrix3f} directly when non-empty.
     *
     * @return {@code true} if handled and original method should be cancelled; {@code false} to run
     *         upstream {@code AFTER_LEVEL} trail flush when tasks are queued.
     */
    public static boolean handleRf40DrawTrails(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            if (!ClientConfig.enableTrailRenderer
                    || ClientEventHandler.normalStarTrailsBuilder == null
                    || ClientEventHandler.normalStarTrailsBuilder.toRender.isEmpty()) {
                return true;
            }
            PoseStack dst = ClientEventHandler.afterParticlePoseStack;
            if (dst == null) {
                dst = new PoseStack();
                ClientEventHandler.afterParticlePoseStack = dst;
            } else {
                while (!dst.m_85851_()) {
                    dst.m_85849_();
                }
                dst.m_166856_();
            }
            dst.m_85836_();
            PoseStack.Pose srcPose = event.getPoseStack().m_85850_();
            PoseStack.Pose dstPose = dst.m_85850_();
            dstPose.m_252922_().set(srcPose.m_252922_());
            dstPose.m_252943_().set(srcPose.m_252943_());
            return true;
        }
        if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            if (!ClientConfig.enableTrailRenderer) {
                return true;
            }
            if (ClientEventHandler.normalStarTrailsBuilder == null) {
                ClientEventHandler.normalStarTrailsBuilder = VFRBuilders.WorldVFRTrailBuilder.create();
            }
            if (ClientEventHandler.normalStarTrailsBuilder.toRender.isEmpty()
                    || ClientEventHandler.afterParticlePoseStack == null) {
                PoseStack dst = ClientEventHandler.afterParticlePoseStack;
                if (dst != null && !dst.m_85851_()) {
                    dst.m_85849_();
                }
                return true;
            }
            return false;
        }
        return true;
    }

    public static Object[] cachedListToArray(List<?> list) {
        if (list == null || list.isEmpty()) {
            return new Object[0];
        }
        Object[] snap = cachedVanillaItemsArray;
        if (list == cachedVanillaItemsRef && snap.length == list.size()) {
            return snap;
        }
        Object[] fresh = list.toArray();
        cachedVanillaItemsRef = list;
        cachedVanillaItemsArray = fresh;
        return fresh;
    }

    public static Object[] cachedSetToArray(Set<?> set) {
        if (set == null || set.isEmpty()) {
            return new Object[0];
        }
        Object[] snap = cachedPuzzleKeysArray;
        if (set == cachedPuzzleKeysRef && snap.length == set.size()) {
            return snap;
        }
        Object[] fresh = set.toArray();
        cachedPuzzleKeysRef = set;
        cachedPuzzleKeysArray = fresh;
        return fresh;
    }

    public static byte getSpellGoalCachedState(Class<?> goalClass) {
        return SPELL_GOAL_CACHE.get(goalClass)[0];
    }

    public static void putSpellGoalCachedState(Class<?> goalClass, boolean isSpellGoal) {
        SPELL_GOAL_CACHE.get(goalClass)[0] = isSpellGoal ? (byte) 2 : (byte) 1;
    }

    /**
     * Unregisters {@code GoetyRevelation}'s dead {@code ClientHandler} and {@code LivingDeathListener}
     * from {@code MinecraftForge.EVENT_BUS} after {@code @Mod.EventBusSubscriber} registration completes
     * when {@code RevelationFix} is loaded (both classes contain only handlers unconditionally cancelled
     * by {@code RevelationFix}).
     */
    public static void unregisterSupersededGoetyRevelationListeners() {
        if (deadListenersUnregistered) {
            return;
        }
        deadListenersUnregistered = true;
        try {
            ModList modList = ModList.get();
            if (modList == null || !modList.isLoaded("revelationfix") || !modList.isLoaded("goety_revelation")) {
                return;
            }
            ClassLoader cl = RevelationFixCompat.class.getClassLoader();
            unregisterStaticSubscriberClass("z1gned.goetyrevelation.event.LivingDeathListener", cl);
            if (FMLEnvironment.dist == Dist.CLIENT) {
                unregisterStaticSubscriberClass("z1gned.goetyrevelation.client.event.ClientHandler", cl);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void unregisterStaticSubscriberClass(String className, ClassLoader cl) {
        try {
            Class<?> targetClass = Class.forName(className, false, cl);
            MinecraftForge.EVENT_BUS.unregister(targetClass);
        } catch (Throwable ignored) {
        }
    }

    private record CachedListenerSnapshot(IEventListener[] listeners, ListenerMode mode) {
    }
}
