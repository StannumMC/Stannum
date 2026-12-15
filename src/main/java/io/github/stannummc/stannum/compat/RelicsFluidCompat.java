package io.github.stannummc.stannum.compat;

import it.hurts.sskirillss.relics.api.events.common.FluidCollisionEvent;
import it.hurts.sskirillss.relics.init.ItemRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.EventBus;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.EventListenerHelper;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventListener;
import net.minecraftforge.items.IItemHandlerModifiable;
import io.github.stannummc.stannum.engine.MergedMixinTargetSelector;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;

import javax.annotation.processing.Messager;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntPredicate;

/**
 * Zero-allocation fluid collision helper and exact {@code @MixinMerged} dynamic selector
 * for {@code Relics} ({@code it.hurts.sskirillss.relics.mixin.EntityMixin#fluidCollision}).
 */
public final class RelicsFluidCompat {
    public static final boolean FAST_FLUID_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.relicsFastFluid", "true"));

    public static final String RELICS_ENTITY_MIXIN = "it.hurts.sskirillss.relics.mixin.EntityMixin";
    public static final String FLUID_COLLISION_DESC =
            "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;";

    private static final String AQUA_WALKER_CLASS =
            "it.hurts.sskirillss.relics.items.relics.feet.AquaWalkerItem";
    private static final String MAGMA_WALKER_CLASS =
            "it.hurts.sskirillss.relics.items.relics.feet.MagmaWalkerItem";

    public enum ListenerMode {
        NONE,
        BUILTIN_WALKERS_ONLY,
        EXTERNAL
    }

    /**
     * Exact 12 integer block offsets allocated in {@code it.hurts.sskirillss.relics.mixin.EntityMixin#fluidCollision}
     * ({@code int[12][3]}), preserved in upstream iteration order.
     * Note: unlike LionfishAPI/RevelationFix ({@code double[12][3]} with {@code 0.5/-0.5}), Relics uses integer
     * offsets {@code {1, 0, -1}}, producing 12 distinct block coordinates that we cull via AABB X/Z overlap before
     * querying {@link Level#m_6425_(BlockPos)}.
     */
    public static final int[][] RELICS_FLUID_OFFSETS = {
            {1, 0, 1},
            {1, 0, 0},
            {1, -1, 0},
            {1, 0, -1},
            {0, 0, 1},
            {0, 0, 0},
            {0, -1, 0},
            {0, 0, -1},
            {-1, 0, 1},
            {-1, 0, 0},
            {-1, -1, 0},
            {-1, 0, -1}
    };

    private static final int[] FLAT_OFFSETS = {
            1, 0, 1,
            1, 0, 0,
            1, -1, 0,
            1, 0, -1,
            0, 0, 1,
            0, 0, 0,
            0, -1, 0,
            0, 0, -1,
            -1, 0, 1,
            -1, 0, 0,
            -1, -1, 0,
            -1, 0, -1
    };

    private static final double SHAPE_EPSILON = 1.0E-7D;

    private static final ThreadLocal<BlockPos.MutableBlockPos> FLUID_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    private static final AtomicBoolean SELECTOR_REGISTERED = new AtomicBoolean(false);
    private static final int FORGE_BUS_ID = resolveForgeBusId();
    private static volatile CachedListenerSnapshot fluidListenerSnapshot;

    private RelicsFluidCompat() {
    }

    /**
     * Registers {@code @stannum:merged(<mixinClass>#<methodName><methodDesc>)} once with SpongePowered Mixin.
     * Safe to invoke both during {@code IMixinConfigPlugin.getMixins()} and inside offline unit tests where
     * ModLauncher's {@code MixinService} is not active.
     */
    public static void ensureMergedSelectorRegistered() {
        MergedMixinTargetSelector.ensureRegistered();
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

    public static ListenerMode classifyListenerDescriptions(String[] listenerDescriptions) {
        if (listenerDescriptions == null || listenerDescriptions.length == 0) {
            return ListenerMode.NONE;
        }
        int realCount = 0;
        for (String desc : listenerDescriptions) {
            if (desc == null || desc.isEmpty()) {
                continue;
            }
            realCount++;
            if (!desc.contains(AQUA_WALKER_CLASS) && !desc.contains(MAGMA_WALKER_CLASS)) {
                return ListenerMode.EXTERNAL;
            }
        }
        return realCount == 0 ? ListenerMode.NONE : ListenerMode.BUILTIN_WALKERS_ONLY;
    }

    public static ListenerMode getFluidCollisionListenerMode() {
        return RelicsBridge.getListenerMode(FORGE_BUS_ID);
    }

    /**
     * Pure geometric & height evaluator matching {@code Relics} {@code EntityMixin.fluidCollision} bit-for-bit,
     * exposed for deterministic offline parity verification without requiring a live {@link Level}.
     *
     * @param fluidHeightAt returns fluid height in {@code [0, 1]} for index {@code 0..11}, or {@code < 0} if empty
     * @return index of winning offset in {@code 0..11}, or {@code -1} if no fluid surface exceeds {@code originalY}
     */
    public static int evaluateHighestFluidOffset(
            int sourceX, int sourceY, int sourceZ,
            double entityY, AABB entityBb, double originalY,
            IntToFloatFunction fluidHeightAt, double[] outHighestValue) {
        double infMinX = entityBb.f_82288_ - 0.5D;
        double infMinY = entityBb.f_82289_ - 0.5D;
        double infMinZ = entityBb.f_82290_ - 0.5D;
        double infMaxX = entityBb.f_82291_ + 0.5D;
        double infMaxY = entityBb.f_82292_ + 0.5D;
        double infMaxZ = entityBb.f_82293_ + 0.5D;

        if (!(infMaxX - infMinX > SHAPE_EPSILON
                && infMaxY - infMinY > SHAPE_EPSILON
                && infMaxZ - infMinZ > SHAPE_EPSILON)) {
            return -1;
        }

        double highestValue = originalY;
        int winningIdx = -1;
        for (int idx = 0, flat = 0; idx < 12; idx++, flat += 3) {
            int px = sourceX + FLAT_OFFSETS[flat];
            int py = sourceY + FLAT_OFFSETS[flat + 1];
            int pz = sourceZ + FLAT_OFFSETS[flat + 2];

            double sMinX = px;
            double sMaxX = sMinX + 1.0D;
            if (!(sMaxX - infMinX > SHAPE_EPSILON && infMaxX - sMinX > SHAPE_EPSILON)) {
                continue;
            }
            double sMinZ = pz;
            double sMaxZ = sMinZ + 1.0D;
            if (!(sMaxZ - infMinZ > SHAPE_EPSILON && infMaxZ - sMinZ > SHAPE_EPSILON)) {
                continue;
            }

            float ownHeight = fluidHeightAt.applyAsFloat(idx);
            if (ownHeight < 0.0F) {
                continue;
            }

            double sMinY = (double) ((float) py + ownHeight);
            double sMaxY = sMinY + 1.0D;
            if (!(sMaxY - infMinY > SHAPE_EPSILON && infMaxY - sMinY > SHAPE_EPSILON)) {
                continue;
            }

            double height = sMaxY - entityY - 1.0D;
            if (highestValue < height) {
                highestValue = height;
                winningIdx = idx;
            }
        }
        if (winningIdx >= 0 && outHighestValue != null && outHighestValue.length > 0) {
            outHighestValue[0] = highestValue;
        }
        return winningIdx;
    }

    @FunctionalInterface
    public interface IntToFloatFunction {
        float applyAsFloat(int index);
    }

    public static boolean isBuiltinEligible(Entity self, boolean isPlayer, boolean isShiftKeyDown,
                                            IntPredicate hasWalkerRelicPredicate) {
        if (!(self instanceof LivingEntity) && !isPlayer) {
            return false;
        }
        if (!isPlayer || isShiftKeyDown) {
            return false;
        }
        return hasWalkerRelicPredicate == null || hasWalkerRelicPredicate.test(0);
    }

    public static Vec3 resolveFluidCollision(Entity self, Vec3 original) {
        if (original == null || !(self instanceof LivingEntity living) || original.f_82480_ > 0.0D) {
            return original;
        }
        ListenerMode mode = RelicsBridge.getListenerMode(FORGE_BUS_ID);
        if (mode == ListenerMode.NONE) {
            return original;
        }
        if (mode == ListenerMode.BUILTIN_WALKERS_ONLY) {
            if (!(living instanceof Player player) || player.m_6144_() || !CuriosBridge.hasFluidWalkingRelic(player)) {
                return original;
            }
        }

        Level level = living.m_20193_();
        if (level == null) {
            return original;
        }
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
        if (!(infMaxX - infMinX > SHAPE_EPSILON
                && infMaxY - infMinY > SHAPE_EPSILON
                && infMaxZ - infMinZ > SHAPE_EPSILON)) {
            return original;
        }

        double entityY = living.m_20186_();
        BlockPos.MutableBlockPos cursor = FLUID_POS.get();
        double highestValue = original.f_82480_;
        FluidState highestFluid = null;

        for (int i = 0; i < FLAT_OFFSETS.length; i += 3) {
            int px = sx + FLAT_OFFSETS[i];
            int py = sy + FLAT_OFFSETS[i + 1];
            int pz = sz + FLAT_OFFSETS[i + 2];

            double sMinX = px;
            double sMaxX = sMinX + 1.0D;
            if (!(sMaxX - infMinX > SHAPE_EPSILON && infMaxX - sMinX > SHAPE_EPSILON)) {
                continue;
            }
            double sMinZ = pz;
            double sMaxZ = sMinZ + 1.0D;
            if (!(sMaxZ - infMinZ > SHAPE_EPSILON && infMaxZ - sMinZ > SHAPE_EPSILON)) {
                continue;
            }

            cursor.m_122178_(px, py, pz);
            FluidState fluidState = level.m_6425_(cursor);
            if (fluidState.m_76178_()) {
                continue;
            }

            double sMinY = (double) ((float) py + fluidState.m_76182_());
            double sMaxY = sMinY + 1.0D;
            if (!(sMaxY - infMinY > SHAPE_EPSILON && infMaxY - sMinY > SHAPE_EPSILON)) {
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
        if (RelicsBridge.postFluidCollision(living, highestFluid)) {
            living.f_19789_ = 0.0F;
            living.m_6853_(true);
            return new Vec3(original.f_82479_, highestValue, original.f_82481_);
        }
        return original;
    }

    private record CachedListenerSnapshot(IEventListener[] listeners, ListenerMode mode) {
    }

    private static final class RelicsBridge {
        static ListenerMode getListenerMode(int busId) {
            if (busId < 0) {
                return ListenerMode.EXTERNAL;
            }
            try {
                ListenerList list = EventListenerHelper.getListenerList(FluidCollisionEvent.class);
                IEventListener[] listeners = list.getListeners(busId);
                CachedListenerSnapshot snap = fluidListenerSnapshot;
                if (snap != null && snap.listeners == listeners) {
                    return snap.mode;
                }
                ListenerMode computed = classify(listeners);
                fluidListenerSnapshot = new CachedListenerSnapshot(listeners, computed);
                return computed;
            } catch (Throwable ignored) {
                return ListenerMode.EXTERNAL;
            }
        }

        private static ListenerMode classify(IEventListener[] listeners) {
            if (listeners == null || listeners.length == 0) {
                return ListenerMode.NONE;
            }
            int realCount = 0;
            for (IEventListener listener : listeners) {
                if (listener == null || listener instanceof EventPriority) {
                    continue;
                }
                realCount++;
                String desc = String.valueOf(listener);
                String className = listener.getClass().getName();
                if (!desc.contains(AQUA_WALKER_CLASS)
                        && !desc.contains(MAGMA_WALKER_CLASS)
                        && !className.startsWith(AQUA_WALKER_CLASS)
                        && !className.startsWith(MAGMA_WALKER_CLASS)) {
                    return ListenerMode.EXTERNAL;
                }
            }
            return realCount == 0 ? ListenerMode.NONE : ListenerMode.BUILTIN_WALKERS_ONLY;
        }

        static boolean postFluidCollision(LivingEntity living, FluidState fluid) {
            FluidCollisionEvent event = new FluidCollisionEvent(living, fluid);
            MinecraftForge.EVENT_BUS.post(event);
            return event.isCanceled();
        }
    }

    private static final class CuriosBridge {
        static boolean hasFluidWalkingRelic(Player player) {
            try {
                Item aqua = ItemRegistry.AQUA_WALKER != null && ItemRegistry.AQUA_WALKER.isPresent()
                        ? ItemRegistry.AQUA_WALKER.get()
                        : null;
                Item magma = ItemRegistry.MAGMA_WALKER != null && ItemRegistry.MAGMA_WALKER.isPresent()
                        ? ItemRegistry.MAGMA_WALKER.get()
                        : null;
                if (aqua == null && magma == null) {
                    return false;
                }
                ICuriosItemHandler handler = CuriosApi.getCuriosInventory(player).orElse(null);
                if (handler == null) {
                    return false;
                }
                IItemHandlerModifiable equipped = handler.getEquippedCurios();
                if (equipped == null) {
                    return false;
                }
                int slots = equipped.getSlots();
                for (int i = 0; i < slots; i++) {
                    ItemStack stack = equipped.getStackInSlot(i);
                    if (!stack.m_41619_()) {
                        Item item = stack.m_41720_();
                        if (item == aqua || item == magma) {
                            return true;
                        }
                    }
                }
                return false;
            } catch (Throwable fallback) {
                return true;
            }
        }
    }
}
