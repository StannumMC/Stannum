package io.github.stannummc.stannum.compat.alexscaves;

import com.github.alexmodguy.alexscaves.server.misc.ACTagRegistry;
import com.github.alexmodguy.alexscaves.server.potion.ACEffectRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Bounds Alex's Caves magnet POI queries to sections that can intersect the search sphere. */
public final class AlexsCavesMagnetCompat {
    public static final boolean FAST_MAGNETISM_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.alexsCavesFastMagnetism", "true"));

    public static final int MAGNET_POI_RANGE = 5;

    private static final EquipmentSlot[] EQUIPMENT_SLOTS = EquipmentSlot.values();

    private static final MethodHandle SECTION_GET_OR_LOAD = findSectionGetter();

    private AlexsCavesMagnetCompat() {
    }

    public static boolean arePoiHandlesReady() {
        return SECTION_GET_OR_LOAD != null;
    }

    private static MethodHandle findSectionGetter() {
        for (String name : new String[]{"m_63823_", "getOrLoad"}) {
            try {
                Method method = SectionStorage.class.getDeclaredMethod(name, long.class);
                return method.trySetAccessible() ? MethodHandles.lookup().unreflect(method) : null;
            } catch (NoSuchMethodException ignored) {
                // Try the mapped name next.
            } catch (IllegalAccessException | SecurityException unavailable) {
                return null;
            }
        }
        return null;
    }

    /**
     * Computes the exact inclusive section coordinate window {@code [minCx, maxCx, minSy, maxSy, minCz, maxCz]}
     * that can contain any {@link BlockPos} within {@code distSqr <= range * range} of {@code (ox, oy, oz)}.
     *
     * <p>Exposed as a pure static helper for offline parity testing against vanilla {@link PoiManager}.
     */
    public static int[] computePoiSectionBounds(int ox, int oy, int oz, int range,
                                                int minSection, int maxSectionExclusive) {
        int minCx = (ox - range) >> 4;
        int maxCx = (ox + range) >> 4;
        int minSy = Math.max(minSection, (oy - range) >> 4);
        int maxSy = Math.min(maxSectionExclusive - 1, (oy + range) >> 4);
        int minCz = (oz - range) >> 4;
        int maxCz = (oz + range) >> 4;
        return new int[]{minCx, maxCx, minSy, maxSy, minCz, maxCz};
    }

    /**
     * Pure magnetic delta step matching {@code MagnetUtil.tickMagnetism} lambdas bit-for-bit.
     */
    public static Vec3 stepMagneticDelta(Vec3 currentDelta, Vec3 entityPos, BlockPos magnetPos,
                                         int range, boolean attracting) {
        Vec3 center = Vec3.m_82512_(magnetPos);
        double distSq = entityPos.m_82557_(center);
        double distNorm = Mth.m_14008_(Math.sqrt(distSq) / (double) range, 0.0D, 1.0D);
        Vec3 diff = attracting ? center.m_82546_(entityPos) : entityPos.m_82546_(center);
        Vec3 pull = diff.m_82553_() < 1.0D ? diff : diff.m_82541_();
        Vec3 pullScaled = pull.m_82490_((1.0D - distNorm) * 0.25D);
        Vec3 next = currentDelta.m_82490_(0.9D).m_82549_(pullScaled);
        // Match setEntityMagneticDelta -> getEntityMagneticDelta float round-trip on SynchedEntityData!
        float fx = (float) next.f_82479_;
        float fy = (float) next.f_82480_;
        float fz = (float) next.f_82481_;
        if ((double) fx == 0.0D && (double) fy == 0.0D && (double) fz == 0.0D) {
            return Vec3.f_82478_;
        }
        return new Vec3(fx, fy, fz);
    }

    public static boolean isPulledByMagnets(Entity entity) {
        if (entity instanceof ItemEntity item) {
            ItemStack stack = item.m_32055_();
            if (stack == null) {
                return false;
            }
            if (stack.m_41619_() && !isAirItemMagnetic()) {
                return false;
            }
            return stack.m_204117_(ACTagRegistry.MAGNETIC_ITEMS);
        }
        if (entity instanceof LivingEntity living) {
            if (!(entity instanceof Player player && player.m_5833_())
                    && isDynamicallyMagneticFast(living, false)) {
                return true;
            }
        }
        if (entity instanceof FallingBlockEntity falling) {
            BlockState state = falling.m_31980_();
            return state != null && state.m_204336_(ACTagRegistry.MAGNETIC_BLOCKS);
        }
        return entity.m_6095_().m_204039_(ACTagRegistry.MAGNETIC_ENTITIES);
    }

    public static boolean attachesToMagnets(Entity entity) {
        if (entity instanceof LivingEntity living) {
            if (!living.m_6144_() && isDynamicallyMagneticFast(living, true)) {
                return true;
            }
        }
        return entity.m_6095_().m_204039_(ACTagRegistry.MAGNETIC_ENTITIES);
    }

    private static boolean isDynamicallyMagneticFast(LivingEntity living, boolean feetOnly) {
        if (!living.m_21221_().isEmpty()) {
            MobEffect magnetizing = ACEffectRegistry.MAGNETIZING.get();
            if (magnetizing != null && living.m_21023_(magnetizing)) {
                return true;
            }
        }
        boolean airMagnetic = isAirItemMagnetic();
        if (feetOnly) {
            ItemStack feet = living.m_6844_(EquipmentSlot.FEET);
            if (feet.m_41619_() && !airMagnetic) {
                return false;
            }
            return feet.m_204117_(ACTagRegistry.MAGNETIC_ITEMS);
        }
        for (EquipmentSlot slot : EQUIPMENT_SLOTS) {
            ItemStack stack = living.m_6844_(slot);
            if (stack.m_41619_() && !airMagnetic) {
                continue;
            }
            if (stack.m_204117_(ACTagRegistry.MAGNETIC_ITEMS)) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private static boolean isAirItemMagnetic() {
        return Items.f_41852_.m_204114_().m_203656_(ACTagRegistry.MAGNETIC_ITEMS);
    }

    public static Stream<BlockPos> findNearbyMagnets(PoiManager manager, Predicate<Holder<PoiType>> type,
                                                      Predicate<BlockPos> position, BlockPos origin, int range,
                                                      PoiManager.Occupancy occupancy, ServerLevel level) {
        if (!FAST_MAGNETISM_ENABLED || SECTION_GET_OR_LOAD == null || manager.getClass() != PoiManager.class
                || range != MAGNET_POI_RANGE || origin == null || type == null || position == null
                || occupancy == null || level == null) {
            return manager.m_27138_(type, position, origin, range, occupancy);
        }
        int[] bounds = computePoiSectionBounds(origin.m_123341_(), origin.m_123342_(), origin.m_123343_(),
                range, level.m_151560_(), level.m_151561_());
        int maxDistanceSquared = range * range;
        return IntStream.rangeClosed(bounds[4], bounds[5]).boxed().flatMap(cz ->
                IntStream.rangeClosed(bounds[0], bounds[1]).boxed().flatMap(cx ->
                        IntStream.rangeClosed(bounds[2], bounds[3]).mapToObj(sy -> SectionPos.m_123209_(cx, sy, cz))))
                .flatMap(key -> getSection(manager, key).stream())
                .flatMap(section -> section.m_27304_(type, occupancy))
                .map(PoiRecord::m_27257_)
                .filter(pos -> pos.m_123331_(origin) <= maxDistanceSquared)
                .filter(position);
    }

    @SuppressWarnings("unchecked")
    private static Optional<PoiSection> getSection(PoiManager manager, long key) {
        try {
            return (Optional<PoiSection>) SECTION_GET_OR_LOAD.invokeExact((SectionStorage<?>) manager, key);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Could not load magnet POI section", failure);
        }
    }
}
