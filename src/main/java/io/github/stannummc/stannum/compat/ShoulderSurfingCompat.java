package io.github.stannummc.stannum.compat;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * Exact camera dynamic-offset acceleration for Shoulder Surfing Reloaded:
 * <ol>
 *   <li>Swept-frustum empty visual-shape broadphase: skips all 110-161 {@code level.clip} raycasts when
 *       no block with a non-empty visual shape overlaps the swept ray quad.</li>
 *   <li>Box-anchored coarse-to-fine {@code 1/32}-block solver in narrow spaces: combines exact per-voxel
 *       entry/exit {@code dz} anchors (preventing yawed corner grazes between coarse rays) with a
 *       {@code 6 * 0.03125 = 0.1875}-block coarse stride, early-exiting immediately at {@code (0, 0)}
 *       and refining every {@code 0.03125} sub-step around coarse minima.</li>
 * </ol>
 */
public final class ShoulderSurfingCompat {
    public static final double STEP_DZ = 0.03125D;
    public static final int COARSE_STRIDE = 6;

    /** Padding exceeding vanilla {@code BlockGetter.traverseBlocks}'s {@code 1.0E-7D} endpoint nudge. */
    private static final double BROADPHASE_EPSILON = 1.0E-5D;

    /** Maximum voxel count scanned by the broadphase before falling back directly to coarse-to-fine raycasting. */
    private static final int MAX_BROADPHASE_VOLUME = 512;

    /** Maximum {@code abs(offsetZ)} supported by the stack-allocated 256-step bitsets. */
    public static final double MAX_SUPPORTED_OFFSET_Z = 255.0D * STEP_DZ;

    private static final ThreadLocal<BlockPos.MutableBlockPos> MUTABLE_POS =
            ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);

    @FunctionalInterface
    public interface StepRayEvaluator {
        /**
         * Evaluates the ray at {@code dz} ({@code scale = dz / absOffsetZ}), returning the hit distance
         * {@code >= 0.0D} from {@code from(dz)}, or a negative value ({@code -1.0D}) on {@code MISS}.
         */
        double evaluateHitDistance(double dz, double scale);
    }

    @FunctionalInterface
    public interface ClipRayFunction {
        BlockHitResult clip(ClipContext context);
    }

    /**
     * Mutable stack/thread-local accumulator of step-index anchors derived from obstacle AABBs.
     */
    public static final class AnchorMask {
        long w0;
        long w1;
        long w2;
        long w3;
        int minStep = Integer.MAX_VALUE;
        int maxStep = -1;

        public void reset() {
            this.w0 = 0L;
            this.w1 = 0L;
            this.w2 = 0L;
            this.w3 = 0L;
            this.minStep = Integer.MAX_VALUE;
            this.maxStep = -1;
        }

        public boolean isEmpty() {
            return this.maxStep < this.minStep;
        }

        public void setBit(int k) {
            int word = k >>> 6;
            long bit = 1L << (k & 63);
            if (word == 0) this.w0 |= bit;
            else if (word == 1) this.w1 |= bit;
            else if (word == 2) this.w2 |= bit;
            else if (word == 3) this.w3 |= bit;
        }

        public boolean getBit(int k) {
            int word = k >>> 6;
            long bit = 1L << (k & 63);
            if (word == 0) return (this.w0 & bit) != 0L;
            if (word == 1) return (this.w1 & bit) != 0L;
            if (word == 2) return (this.w2 & bit) != 0L;
            return word == 3 && (this.w3 & bit) != 0L;
        }

        /**
         * Records exact {@code dz} entry/exit anchor steps where the swept segment {@code [from(dz), to(dz)]}
         * overlaps the AABB {@code [minX..maxX] x [minY..maxY] x [minZ..maxZ]}.
         */
        public boolean recordBox(
                double minX, double minY, double minZ,
                double maxX, double maxY, double maxZ,
                double from0X, double from0Y, double from0Z,
                double fromSlopeX, double fromSlopeY, double fromSlopeZ,
                double to0X, double to0Y, double to0Z,
                double toSlopeX, double toSlopeY, double toSlopeZ,
                double absOffsetZ, int maxStepIdx
        ) {
            double dzLo = 0.0D;
            double dzHi = absOffsetZ;

            // X axis overlap
            double xLo = axisOverlapMin(from0X, fromSlopeX, to0X, toSlopeX, minX - BROADPHASE_EPSILON, maxX + BROADPHASE_EPSILON, absOffsetZ);
            if (xLo < 0.0D) return false;
            double xHi = axisOverlapMax(from0X, fromSlopeX, to0X, toSlopeX, minX - BROADPHASE_EPSILON, maxX + BROADPHASE_EPSILON, absOffsetZ);
            if (xLo > dzLo) dzLo = xLo;
            if (xHi < dzHi) dzHi = xHi;
            if (dzLo > dzHi) return false;

            // Y axis overlap
            double yLo = axisOverlapMin(from0Y, fromSlopeY, to0Y, toSlopeY, minY - BROADPHASE_EPSILON, maxY + BROADPHASE_EPSILON, absOffsetZ);
            if (yLo < 0.0D) return false;
            double yHi = axisOverlapMax(from0Y, fromSlopeY, to0Y, toSlopeY, minY - BROADPHASE_EPSILON, maxY + BROADPHASE_EPSILON, absOffsetZ);
            if (yLo > dzLo) dzLo = yLo;
            if (yHi < dzHi) dzHi = yHi;
            if (dzLo > dzHi) return false;

            // Z axis overlap
            double zLo = axisOverlapMin(from0Z, fromSlopeZ, to0Z, toSlopeZ, minZ - BROADPHASE_EPSILON, maxZ + BROADPHASE_EPSILON, absOffsetZ);
            if (zLo < 0.0D) return false;
            double zHi = axisOverlapMax(from0Z, fromSlopeZ, to0Z, toSlopeZ, minZ - BROADPHASE_EPSILON, maxZ + BROADPHASE_EPSILON, absOffsetZ);
            if (zLo > dzLo) dzLo = zLo;
            if (zHi < dzHi) dzHi = zHi;
            if (dzLo > dzHi) return false;

            int kMin = Math.max(0, (int) Math.ceil((dzLo - 1.0E-7D) / STEP_DZ));
            int kMax = Math.min(maxStepIdx, fastFloor((dzHi + 1.0E-7D) / STEP_DZ));
            if (kMin > kMax) {
                return false;
            }
            if (kMin < this.minStep) this.minStep = kMin;
            if (kMax > this.maxStep) this.maxStep = kMax;

            if (kMax - kMin <= COARSE_STRIDE) {
                for (int k = kMin; k <= kMax; k++) {
                    setBit(k);
                }
                return true;
            }

            setBit(kMin);
            setBit((kMin + kMax) >>> 1);
            setBit(kMax);

            // 1. Exact dz breakpoints where from(dz) or to(dz) crosses an actual bounded face of the AABB.
            markPointFaceCrossing(minX, from0X, fromSlopeX, from0Y, fromSlopeY, minY, maxY, from0Z, fromSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(maxX, from0X, fromSlopeX, from0Y, fromSlopeY, minY, maxY, from0Z, fromSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(minY, from0Y, fromSlopeY, from0X, fromSlopeX, minX, maxX, from0Z, fromSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(maxY, from0Y, fromSlopeY, from0X, fromSlopeX, minX, maxX, from0Z, fromSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(minZ, from0Z, fromSlopeZ, from0X, fromSlopeX, minX, maxX, from0Y, fromSlopeY, minY, maxY, kMin, kMax);
            markPointFaceCrossing(maxZ, from0Z, fromSlopeZ, from0X, fromSlopeX, minX, maxX, from0Y, fromSlopeY, minY, maxY, kMin, kMax);

            markPointFaceCrossing(minX, to0X, toSlopeX, to0Y, toSlopeY, minY, maxY, to0Z, toSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(maxX, to0X, toSlopeX, to0Y, toSlopeY, minY, maxY, to0Z, toSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(minY, to0Y, toSlopeY, to0X, toSlopeX, minX, maxX, to0Z, toSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(maxY, to0Y, toSlopeY, to0X, toSlopeX, minX, maxX, to0Z, toSlopeZ, minZ, maxZ, kMin, kMax);
            markPointFaceCrossing(minZ, to0Z, toSlopeZ, to0X, toSlopeX, minX, maxX, to0Y, toSlopeY, minY, maxY, kMin, kMax);
            markPointFaceCrossing(maxZ, to0Z, toSlopeZ, to0X, toSlopeX, minX, maxX, to0Y, toSlopeY, minY, maxY, kMin, kMax);

            // 2. Exact dz breakpoints where the swept ray sheet slices through bounded AABB edges (yaw/pitch corners).
            double uX = to0X - from0X;
            double uY = to0Y - from0Y;
            double uZ = to0Z - from0Z;
            markEdgeCrossings(from0X, from0Z, from0Y, fromSlopeX, fromSlopeZ, fromSlopeY,
                    to0X, to0Z, toSlopeX, toSlopeZ, uX, uZ, uY,
                    minX, maxX, minZ, maxZ, minY, maxY, absOffsetZ, kMin, kMax);
            markEdgeCrossings(from0X, from0Y, from0Z, fromSlopeX, fromSlopeY, fromSlopeZ,
                    to0X, to0Y, toSlopeX, toSlopeY, uX, uY, uZ,
                    minX, maxX, minY, maxY, minZ, maxZ, absOffsetZ, kMin, kMax);
            markEdgeCrossings(from0Y, from0Z, from0X, fromSlopeY, fromSlopeZ, fromSlopeX,
                    to0Y, to0Z, toSlopeY, toSlopeZ, uY, uZ, uX,
                    minY, maxY, minZ, maxZ, minX, maxX, absOffsetZ, kMin, kMax);
            return true;
        }

        private void markPointFaceCrossing(
                double faceVal, double p0, double pSlope,
                double q0, double qSlope, double minQ, double maxQ,
                double r0, double rSlope, double minR, double maxR,
                int kMin, int kMax
        ) {
            if (Math.abs(pSlope) <= 1.0E-9D) {
                return;
            }
            double dz = (faceVal - p0) / pSlope;
            double q = q0 + qSlope * dz;
            if (q < minQ - BROADPHASE_EPSILON || q > maxQ + BROADPHASE_EPSILON) {
                return;
            }
            double r = r0 + rSlope * dz;
            if (r < minR - BROADPHASE_EPSILON || r > maxR + BROADPHASE_EPSILON) {
                return;
            }
            double kExact = dz / STEP_DZ;
            int kLo = fastFloor(kExact);
            if (kLo >= kMin && kLo <= kMax) setBit(kLo);
            int kHi = kLo + 1;
            if (kHi >= kMin && kHi <= kMax) setBit(kHi);
        }

        private void markEdgeCrossings(
                double fromA, double fromB, double fromC,
                double fromSlopeA, double fromSlopeB, double fromSlopeC,
                double toA, double toB, double slopeA, double slopeB,
                double uA, double uB, double uC,
                double minA, double maxA, double minB, double maxB, double minC, double maxC,
                double absOffsetZ, int kMin, int kMax
        ) {
            double denom = slopeA * uB - slopeB * uA;
            if (Math.abs(denom) <= 1.0E-9D) {
                return;
            }
            markEdgeCorner(fromA, fromB, fromC, fromSlopeA, fromSlopeB, fromSlopeC,
                    toA, toB, uA, uB, uC, denom, minA, minB, minC, maxC, absOffsetZ, kMin, kMax);
            markEdgeCorner(fromA, fromB, fromC, fromSlopeA, fromSlopeB, fromSlopeC,
                    toA, toB, uA, uB, uC, denom, minA, maxB, minC, maxC, absOffsetZ, kMin, kMax);
            markEdgeCorner(fromA, fromB, fromC, fromSlopeA, fromSlopeB, fromSlopeC,
                    toA, toB, uA, uB, uC, denom, maxA, minB, minC, maxC, absOffsetZ, kMin, kMax);
            markEdgeCorner(fromA, fromB, fromC, fromSlopeA, fromSlopeB, fromSlopeC,
                    toA, toB, uA, uB, uC, denom, maxA, maxB, minC, maxC, absOffsetZ, kMin, kMax);
        }

        private void markEdgeCorner(
                double fromA, double fromB, double fromC,
                double fromSlopeA, double fromSlopeB, double fromSlopeC,
                double toA, double toB, double uA, double uB, double uC, double denom,
                double cA, double cB, double minC, double maxC,
                double absOffsetZ, int kMin, int kMax
        ) {
            double dz = ((cA - toA) * uB - (cB - toB) * uA) / denom;
            if (dz < 0.0D || dz >= absOffsetZ) {
                return;
            }
            double rem = 1.0D - (dz / absOffsetZ);
            if (rem <= 1.0E-9D) {
                return;
            }
            double fA = fromA + fromSlopeA * dz;
            double fB = fromB + fromSlopeB * dz;
            double t;
            if (Math.abs(uA) >= Math.abs(uB)) {
                t = (cA - fA) / (uA * rem);
            } else {
                t = (cB - fB) / (uB * rem);
            }
            if (t < -1.0E-4D || t > 1.0001D) {
                return;
            }
            double cVal = (fromC + fromSlopeC * dz) + (uC * rem) * t;
            if (cVal < minC - BROADPHASE_EPSILON || cVal > maxC + BROADPHASE_EPSILON) {
                return;
            }
            double kExact = dz / STEP_DZ;
            int kLo = fastFloor(kExact);
            if (kLo >= kMin && kLo <= kMax) setBit(kLo);
            int kHi = kLo + 1;
            if (kHi >= kMin && kHi <= kMax) setBit(kHi);
        }
    }

    private static final ThreadLocal<AnchorMask> THREAD_ANCHORS = ThreadLocal.withInitial(AnchorMask::new);

    private ShoulderSurfingCompat() {}

    /**
     * Returns the lower bound in {@code [0, maxDz]} where {@code [min(f(dz), t(dz)), max(f(dz), t(dz))]}
     * can intersect {@code [boxMin, boxMax]}, or {@code -1.0D} if disjoint on the entire interval.
     */
    private static double axisOverlapMin(
            double f0, double fSlope, double t0, double tSlope,
            double boxMin, double boxMax, double maxDz
    ) {
        // Condition 1: min(f, t) <= boxMax  <=>  (f <= boxMax) OR (t <= boxMax)
        double leMin = Double.POSITIVE_INFINITY;
        double leMax = -1.0D;
        double fLeLo = linearLeMin(f0, fSlope, boxMax, maxDz);
        if (fLeLo >= 0.0D) {
            leMin = fLeLo;
            leMax = linearLeMax(f0, fSlope, boxMax, maxDz);
        }
        double tLeLo = linearLeMin(t0, tSlope, boxMax, maxDz);
        if (tLeLo >= 0.0D) {
            if (tLeLo < leMin) leMin = tLeLo;
            double tLeHi = linearLeMax(t0, tSlope, boxMax, maxDz);
            if (tLeHi > leMax) leMax = tLeHi;
        }
        if (leMax < 0.0D) {
            return -1.0D;
        }

        // Condition 2: max(f, t) >= boxMin  <=>  (f >= boxMin) OR (t >= boxMin)  <=>  (-f <= -boxMin) OR (-t <= -boxMin)
        double geMin = Double.POSITIVE_INFINITY;
        double geMax = -1.0D;
        double fGeLo = linearLeMin(-f0, -fSlope, -boxMin, maxDz);
        if (fGeLo >= 0.0D) {
            geMin = fGeLo;
            geMax = linearLeMax(-f0, -fSlope, -boxMin, maxDz);
        }
        double tGeLo = linearLeMin(-t0, -tSlope, -boxMin, maxDz);
        if (tGeLo >= 0.0D) {
            if (tGeLo < geMin) geMin = tGeLo;
            double tGeHi = linearLeMax(-t0, -tSlope, -boxMin, maxDz);
            if (tGeHi > geMax) geMax = tGeHi;
        }
        if (geMax < 0.0D) {
            return -1.0D;
        }

        double lo = Math.max(leMin, geMin);
        double hi = Math.min(leMax, geMax);
        return lo <= hi ? lo : -1.0D;
    }

    private static double axisOverlapMax(
            double f0, double fSlope, double t0, double tSlope,
            double boxMin, double boxMax, double maxDz
    ) {
        double leMax = -1.0D;
        if (linearLeMin(f0, fSlope, boxMax, maxDz) >= 0.0D) {
            leMax = linearLeMax(f0, fSlope, boxMax, maxDz);
        }
        if (linearLeMin(t0, tSlope, boxMax, maxDz) >= 0.0D) {
            double tLeHi = linearLeMax(t0, tSlope, boxMax, maxDz);
            if (tLeHi > leMax) leMax = tLeHi;
        }

        double geMax = -1.0D;
        if (linearLeMin(-f0, -fSlope, -boxMin, maxDz) >= 0.0D) {
            geMax = linearLeMax(-f0, -fSlope, -boxMin, maxDz);
        }
        if (linearLeMin(-t0, -tSlope, -boxMin, maxDz) >= 0.0D) {
            double tGeHi = linearLeMax(-t0, -tSlope, -boxMin, maxDz);
            if (tGeHi > geMax) geMax = tGeHi;
        }
        return Math.min(leMax, geMax);
    }

    /** Solves {@code v0 + slope * dz <= bound} on {@code [0, maxDz]}, returning min {@code dz} or {@code -1.0D}. */
    private static double linearLeMin(double v0, double slope, double bound, double maxDz) {
        double vEnd = v0 + slope * maxDz;
        if (v0 <= bound) {
            return 0.0D;
        }
        if (vEnd > bound) {
            return -1.0D;
        }
        // v0 > bound && vEnd <= bound => slope < 0
        double cross = (bound - v0) / slope;
        return Math.max(0.0D, Math.min(maxDz, cross));
    }

    /** Solves {@code v0 + slope * dz <= bound} on {@code [0, maxDz]}, assuming non-empty. */
    private static double linearLeMax(double v0, double slope, double bound, double maxDz) {
        double vEnd = v0 + slope * maxDz;
        if (vEnd <= bound) {
            return maxDz;
        }
        // v0 <= bound && vEnd > bound => slope > 0
        double cross = (bound - v0) / slope;
        return Math.max(0.0D, Math.min(maxDz, cross));
    }

    /**
     * Computes {@code ShoulderSurfingCamera.calcDynamicOffsets}, or returns {@code null} when unusual
     * inputs ({@code absOffsetZ == 0}, {@code NaN}, or extreme {@code offsetZ > 7.96875}) should fall
     * back to the upstream method.
     */
    public static Vec3 calcDynamicOffsetsOrNull(Camera camera, Entity cameraEntity, BlockGetter level, Vec3 offset) {
        if (camera == null || cameraEntity == null || level == null || offset == null) {
            return null;
        }
        double offsetX = offset.m_7096_();
        double offsetY = offset.m_7098_();
        double offsetZ = offset.m_7094_();
        double absOffsetX = Math.abs(offsetX);
        double absOffsetY = Math.abs(offsetY);
        double absOffsetZ = Math.abs(offsetZ);

        if (!Double.isFinite(absOffsetX) || !Double.isFinite(absOffsetY) || !Double.isFinite(absOffsetZ)
                || absOffsetZ <= 0.0D || absOffsetZ > MAX_SUPPORTED_OFFSET_Z) {
            return null;
        }

        if (absOffsetX == 0.0D && absOffsetY == 0.0D) {
            return unmodifiedResult(offsetX, offsetY, offsetZ, absOffsetX, absOffsetY);
        }

        Vector3f lookVec = camera.m_253058_();
        Vector3f upVec = camera.m_253028_();
        Vector3f leftVec = camera.m_252775_();
        Vec3 cameraPos = camera.m_90583_();

        double lookX = lookVec.x();
        double lookY = lookVec.y();
        double lookZ = lookVec.z();

        double worldXYOffsetX = (double) upVec.x() * offsetY + (double) leftVec.x() * offsetX;
        double worldXYOffsetY = (double) upVec.y() * offsetY + (double) leftVec.y() * offsetX;
        double worldXYOffsetZ = (double) upVec.z() * offsetY + (double) leftVec.z() * offsetX;

        double negOffsetZ = -offsetZ;
        double worldOffsetX = worldXYOffsetX + lookX * negOffsetZ;
        double worldOffsetY = worldXYOffsetY + lookY * negOffsetZ;
        double worldOffsetZ = worldXYOffsetZ + lookZ * negOffsetZ;

        double camX = cameraPos.m_7096_();
        double camY = cameraPos.m_7098_();
        double camZ = cameraPos.m_7094_();

        double baseToX = camX + worldXYOffsetX;
        double baseToY = camY + worldXYOffsetY;
        double baseToZ = camZ + worldXYOffsetZ;

        int maxStepIdx = fastFloor(absOffsetZ / STEP_DZ);
        AnchorMask anchors = THREAD_ANCHORS.get();
        int scanStatus = collectVisualObstacleAnchors(
                level, cameraEntity,
                camX, camY, camZ,
                worldOffsetX, worldOffsetY, worldOffsetZ,
                baseToX, baseToY, baseToZ,
                lookX, lookY, lookZ,
                absOffsetZ, maxStepIdx,
                anchors);

        if (scanStatus == 0) {
            // Swept ray quad overlaps zero non-empty visual shapes -> 0 raycasts!
            return unmodifiedResult(offsetX, offsetY, offsetZ, absOffsetX, absOffsetY);
        }

        double clearance = (double) cameraEntity.m_20205_() / 3.0D;
        AnchorMask activeAnchors = (scanStatus > 0) ? anchors : null;
        return solveDynamicOffsets(
                offsetX, offsetY, offsetZ,
                absOffsetX, absOffsetY, absOffsetZ,
                clearance,
                activeAnchors,
                (dz, scale) -> {
                    Vec3 from = new Vec3(
                            camX + worldOffsetX * scale,
                            camY + worldOffsetY * scale,
                            camZ + worldOffsetZ * scale);
                    double negDz = -dz;
                    Vec3 to = new Vec3(
                            baseToX + lookX * negDz,
                            baseToY + lookY * negDz,
                            baseToZ + lookZ * negDz);
                    ClipContext ctx = new ClipContext(
                            from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cameraEntity);
                    BlockHitResult hit = level.m_45547_(ctx);
                    if (hit.m_6662_() == HitResult.Type.MISS) {
                        return -1.0D;
                    }
                    return hit.m_82450_().m_82554_(from);
                });
    }

    /**
     * Computes Shoulder Surfing 5.x {@code DynamicOffsets.calcDynamicOffsets} using a
     * {@link ClipContext.Block#COLLIDER} swept-AABB broadphase (scanning {@code minBY - 1} to capture
     * 1.5-block-tall fences and walls) plus the exact {@code 3/16 -> 1/32} box-anchored solver.
     */
    public static Vec3 calcDynamicOffsetsColliderOrNull(
            Camera camera,
            Entity cameraEntity,
            BlockGetter level,
            Vec3 offset,
            ClipRayFunction rayClipper
    ) {
        if (camera == null || cameraEntity == null || level == null || offset == null || rayClipper == null) {
            return null;
        }
        double offsetX = offset.m_7096_();
        double offsetY = offset.m_7098_();
        double offsetZ = offset.m_7094_();
        double absOffsetX = Math.abs(offsetX);
        double absOffsetY = Math.abs(offsetY);
        double absOffsetZ = Math.abs(offsetZ);

        if (!Double.isFinite(absOffsetX) || !Double.isFinite(absOffsetY) || !Double.isFinite(absOffsetZ)
                || absOffsetZ <= 0.0D || absOffsetZ > MAX_SUPPORTED_OFFSET_Z) {
            return null;
        }

        if (absOffsetX == 0.0D && absOffsetY == 0.0D) {
            return unmodifiedResult(offsetX, offsetY, offsetZ, absOffsetX, absOffsetY);
        }

        Vector3f lookVec = camera.m_253058_();
        Vector3f upVec = camera.m_253028_();
        Vector3f leftVec = camera.m_252775_();
        Vec3 cameraPos = camera.m_90583_();

        double lookX = lookVec.x();
        double lookY = lookVec.y();
        double lookZ = lookVec.z();

        double worldXYOffsetX = (double) upVec.x() * offsetY + (double) leftVec.x() * offsetX;
        double worldXYOffsetY = (double) upVec.y() * offsetY + (double) leftVec.y() * offsetX;
        double worldXYOffsetZ = (double) upVec.z() * offsetY + (double) leftVec.z() * offsetX;

        double negOffsetZ = -offsetZ;
        double worldOffsetX = worldXYOffsetX + lookX * negOffsetZ;
        double worldOffsetY = worldXYOffsetY + lookY * negOffsetZ;
        double worldOffsetZ = worldXYOffsetZ + lookZ * negOffsetZ;

        double camX = cameraPos.m_7096_();
        double camY = cameraPos.m_7098_();
        double camZ = cameraPos.m_7094_();

        double baseToX = camX + worldXYOffsetX;
        double baseToY = camY + worldXYOffsetY;
        double baseToZ = camZ + worldXYOffsetZ;

        int maxStepIdx = fastFloor(absOffsetZ / STEP_DZ);
        AnchorMask anchors = THREAD_ANCHORS.get();
        int scanStatus = collectColliderObstacleAnchors(
                level, cameraEntity,
                camX, camY, camZ,
                worldOffsetX, worldOffsetY, worldOffsetZ,
                baseToX, baseToY, baseToZ,
                lookX, lookY, lookZ,
                absOffsetZ, maxStepIdx,
                anchors);

        if (scanStatus == 0) {
            return unmodifiedResult(offsetX, offsetY, offsetZ, absOffsetX, absOffsetY);
        }

        double clearance = (double) cameraEntity.m_20205_() / 3.0D;
        AnchorMask activeAnchors = (scanStatus > 0) ? anchors : null;
        return solveDynamicOffsets(
                offsetX, offsetY, offsetZ,
                absOffsetX, absOffsetY, absOffsetZ,
                clearance,
                activeAnchors,
                (dz, scale) -> {
                    Vec3 from = new Vec3(
                            camX + worldOffsetX * scale,
                            camY + worldOffsetY * scale,
                            camZ + worldOffsetZ * scale);
                    double negDz = -dz;
                    Vec3 to = new Vec3(
                            baseToX + lookX * negDz,
                            baseToY + lookY * negDz,
                            baseToZ + lookZ * negDz);
                    ClipContext ctx = new ClipContext(
                            from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, cameraEntity);
                    BlockHitResult hit = rayClipper.clip(ctx);
                    if (hit == null || hit.m_6662_() == HitResult.Type.MISS) {
                        return -1.0D;
                    }
                    return hit.m_82450_().m_82554_(from);
                });
    }

    private static int fastFloor(double value) {
        int truncated = (int) value;
        return value < (double) truncated ? truncated - 1 : truncated;
    }

    private static Vec3 unmodifiedResult(
            double offsetX, double offsetY, double offsetZ,
            double absOffsetX, double absOffsetY
    ) {
        return new Vec3(
                Math.signum(offsetX) * absOffsetX,
                Math.signum(offsetY) * absOffsetY,
                offsetZ);
    }

    /**
     * Scans the swept voxel box:
     * @return {@code 0} if visually empty, {@code 1} if obstacle anchors were collected into {@code anchors},
     *         or {@code -1} if box volume exceeded {@link #MAX_BROADPHASE_VOLUME}.
     */
    private static int collectVisualObstacleAnchors(
            BlockGetter level, Entity cameraEntity,
            double camX, double camY, double camZ,
            double worldOffsetX, double worldOffsetY, double worldOffsetZ,
            double baseToX, double baseToY, double baseToZ,
            double lookX, double lookY, double lookZ,
            double absOffsetZ, int maxStepIdx,
            AnchorMask anchors
    ) {
        double x1 = camX + worldOffsetX;
        double y1 = camY + worldOffsetY;
        double z1 = camZ + worldOffsetZ;
        double x3 = baseToX - lookX * absOffsetZ;
        double y3 = baseToY - lookY * absOffsetZ;
        double z3 = baseToZ - lookZ * absOffsetZ;

        double minX = Math.min(Math.min(camX, x1), Math.min(baseToX, x3)) - BROADPHASE_EPSILON;
        double maxX = Math.max(Math.max(camX, x1), Math.max(baseToX, x3)) + BROADPHASE_EPSILON;
        double minY = Math.min(Math.min(camY, y1), Math.min(baseToY, y3)) - BROADPHASE_EPSILON;
        double maxY = Math.max(Math.max(camY, y1), Math.max(baseToY, y3)) + BROADPHASE_EPSILON;
        double minZ = Math.min(Math.min(camZ, z1), Math.min(baseToZ, z3)) - BROADPHASE_EPSILON;
        double maxZ = Math.max(Math.max(camZ, z1), Math.max(baseToZ, z3)) + BROADPHASE_EPSILON;

        if (!Double.isFinite(minX) || !Double.isFinite(maxX)
                || !Double.isFinite(minY) || !Double.isFinite(maxY)
                || !Double.isFinite(minZ) || !Double.isFinite(maxZ)) {
            return -1;
        }

        int minBX = fastFloor(minX);
        int maxBX = fastFloor(maxX);
        int minBY = fastFloor(minY);
        int maxBY = fastFloor(maxY);
        int minBZ = fastFloor(minZ);
        int maxBZ = fastFloor(maxZ);

        long countX = (long) maxBX - (long) minBX + 1L;
        long countY = (long) maxBY - (long) minBY + 1L;
        long countZ = (long) maxBZ - (long) minBZ + 1L;
        if (countX <= 0L || countY <= 0L || countZ <= 0L
                || countX > MAX_BROADPHASE_VOLUME
                || countY > MAX_BROADPHASE_VOLUME
                || countZ > MAX_BROADPHASE_VOLUME
                || countX * countY * countZ > MAX_BROADPHASE_VOLUME) {
            return -1;
        }

        anchors.reset();
        double invAbsZ = 1.0D / absOffsetZ;
        double fromSlopeX = worldOffsetX * invAbsZ;
        double fromSlopeY = worldOffsetY * invAbsZ;
        double fromSlopeZ = worldOffsetZ * invAbsZ;
        double toSlopeX = -lookX;
        double toSlopeY = -lookY;
        double toSlopeZ = -lookZ;

        BlockPos.MutableBlockPos pos = MUTABLE_POS.get();
        CollisionContext collisionContext = null;
        boolean anyOverlap = false;

        for (int by = minBY; by <= maxBY; by++) {
            for (int bz = minBZ; bz <= maxBZ; bz++) {
                for (int bx = minBX; bx <= maxBX; bx++) {
                    pos.m_122178_(bx, by, bz);
                    BlockState state = level.m_8055_(pos);
                    if (state != null && !state.m_60795_()) {
                        if (collisionContext == null) {
                            collisionContext = CollisionContext.m_82750_(cameraEntity);
                        }
                        if (!state.m_60771_(level, pos, collisionContext).m_83281_()) {
                            if (anchors.recordBox(
                                    bx, by, bz, bx + 1.0D, by + 1.0D, bz + 1.0D,
                                    camX, camY, camZ, fromSlopeX, fromSlopeY, fromSlopeZ,
                                    baseToX, baseToY, baseToZ, toSlopeX, toSlopeY, toSlopeZ,
                                    absOffsetZ, maxStepIdx)) {
                                anyOverlap = true;
                            }
                        }
                    }
                }
            }
        }
        return anyOverlap ? 1 : 0;
    }

    private static int collectColliderObstacleAnchors(
            BlockGetter level, Entity cameraEntity,
            double camX, double camY, double camZ,
            double worldOffsetX, double worldOffsetY, double worldOffsetZ,
            double baseToX, double baseToY, double baseToZ,
            double lookX, double lookY, double lookZ,
            double absOffsetZ, int maxStepIdx,
            AnchorMask anchors
    ) {
        double x1 = camX + worldOffsetX;
        double y1 = camY + worldOffsetY;
        double z1 = camZ + worldOffsetZ;
        double x3 = baseToX - lookX * absOffsetZ;
        double y3 = baseToY - lookY * absOffsetZ;
        double z3 = baseToZ - lookZ * absOffsetZ;

        double minX = Math.min(Math.min(camX, x1), Math.min(baseToX, x3)) - BROADPHASE_EPSILON;
        double maxX = Math.max(Math.max(camX, x1), Math.max(baseToX, x3)) + BROADPHASE_EPSILON;
        double minY = Math.min(Math.min(camY, y1), Math.min(baseToY, y3)) - BROADPHASE_EPSILON;
        double maxY = Math.max(Math.max(camY, y1), Math.max(baseToY, y3)) + BROADPHASE_EPSILON;
        double minZ = Math.min(Math.min(camZ, z1), Math.min(baseToZ, z3)) - BROADPHASE_EPSILON;
        double maxZ = Math.max(Math.max(camZ, z1), Math.max(baseToZ, z3)) + BROADPHASE_EPSILON;

        if (!Double.isFinite(minX) || !Double.isFinite(maxX)
                || !Double.isFinite(minY) || !Double.isFinite(maxY)
                || !Double.isFinite(minZ) || !Double.isFinite(maxZ)) {
            return -1;
        }

        int minBX = fastFloor(minX);
        int maxBX = fastFloor(maxX);
        int scanMinBY = fastFloor(minY) - 1;
        int maxBY = fastFloor(maxY);
        int minBZ = fastFloor(minZ);
        int maxBZ = fastFloor(maxZ);

        long countX = (long) maxBX - (long) minBX + 1L;
        long countY = (long) maxBY - (long) scanMinBY + 1L;
        long countZ = (long) maxBZ - (long) minBZ + 1L;
        if (countX <= 0L || countY <= 0L || countZ <= 0L
                || countX > MAX_BROADPHASE_VOLUME
                || countY > MAX_BROADPHASE_VOLUME
                || countZ > MAX_BROADPHASE_VOLUME
                || countX * countY * countZ > MAX_BROADPHASE_VOLUME) {
            return -1;
        }

        anchors.reset();
        double invAbsZ = 1.0D / absOffsetZ;
        double fromSlopeX = worldOffsetX * invAbsZ;
        double fromSlopeY = worldOffsetY * invAbsZ;
        double fromSlopeZ = worldOffsetZ * invAbsZ;
        double toSlopeX = -lookX;
        double toSlopeY = -lookY;
        double toSlopeZ = -lookZ;

        BlockPos.MutableBlockPos pos = MUTABLE_POS.get();
        CollisionContext collisionContext = null;
        boolean anyOverlap = false;

        for (int by = scanMinBY; by <= maxBY; by++) {
            for (int bz = minBZ; bz <= maxBZ; bz++) {
                for (int bx = minBX; bx <= maxBX; bx++) {
                    pos.m_122178_(bx, by, bz);
                    BlockState state = level.m_8055_(pos);
                    if (state != null && !state.m_60795_()) {
                        if (collisionContext == null) {
                            collisionContext = CollisionContext.m_82750_(cameraEntity);
                        }
                        VoxelShape shape = state.m_60742_(level, pos, collisionContext);
                        if (!shape.m_83281_()) {
                            double botY = (double) by + Math.min(0.0D, shape.m_83288_(Direction.Axis.Y));
                            double topY = (double) by + Math.max(1.0D, shape.m_83297_(Direction.Axis.Y));
                            if (anchors.recordBox(
                                    bx, botY, bz, bx + 1.0D, topY, bz + 1.0D,
                                    camX, camY, camZ, fromSlopeX, fromSlopeY, fromSlopeZ,
                                    baseToX, baseToY, baseToZ, toSlopeX, toSlopeY, toSlopeZ,
                                    absOffsetZ, maxStepIdx)) {
                                anyOverlap = true;
                            }
                        }
                    }
                }
            }
        }
        return anyOverlap ? 1 : 0;
    }

    public static Vec3 solveDynamicOffsets(
            double offsetX, double offsetY, double offsetZ,
            double absOffsetX, double absOffsetY, double absOffsetZ,
            double clearance,
            StepRayEvaluator evaluator
    ) {
        return solveDynamicOffsets(offsetX, offsetY, offsetZ, absOffsetX, absOffsetY, absOffsetZ, clearance, null, evaluator);
    }

    /**
     * Pure mathematical coarse-to-fine dynamic offset solver over {@code dz = k * 0.03125D <= absOffsetZ}.
     */
    public static Vec3 solveDynamicOffsets(
            double offsetX, double offsetY, double offsetZ,
            double absOffsetX, double absOffsetY, double absOffsetZ,
            double clearance,
            AnchorMask anchors,
            StepRayEvaluator evaluator
    ) {
        int maxStepIdx = fastFloor(absOffsetZ / STEP_DZ);
        if (anchors != null && anchors.isEmpty()) {
            return unmodifiedResult(offsetX, offsetY, offsetZ, absOffsetX, absOffsetY);
        }

        int rangeStart = (anchors != null) ? Math.max(0, anchors.minStep) : 0;
        int rangeEnd = (anchors != null) ? Math.min(maxStepIdx, anchors.maxStep) : maxStepIdx;

        double targetX = absOffsetX;
        double targetY = absOffsetY;

        if (offsetZ < 0.0D || rangeEnd - rangeStart <= 18) {
            for (int k = rangeStart; k <= rangeEnd; k++) {
                double dz = (double) k * STEP_DZ;
                double scale = dz / absOffsetZ;
                double dist = evaluator.evaluateHitDistance(dz, scale);
                if (dist >= 0.0D) {
                    double candX = Math.max(dist + absOffsetX * scale - clearance, 0.0D);
                    if (candX < targetX) targetX = candX;
                    double candY = Math.max(dist + absOffsetY * scale - clearance, 0.0D);
                    if (candY < targetY) targetY = candY;
                    if (targetX == 0.0D && targetY == 0.0D) {
                        break;
                    }
                }
            }
            return new Vec3(Math.signum(offsetX) * targetX, Math.signum(offsetY) * targetY, offsetZ);
        }

        // Stack-allocated 256-bit visited mask (zero heap allocation).
        long visited0 = 0L;
        long visited1 = 0L;
        long visited2 = 0L;
        long visited3 = 0L;

        double bestCoarseX = Double.POSITIVE_INFINITY;
        int bestXFirstK = -1;
        int bestXLastK = -1;

        double bestCoarseY = Double.POSITIVE_INFINITY;
        int bestYFirstK = -1;
        int bestYLastK = -1;

        for (int k = rangeStart; k <= rangeEnd; k++) {
            boolean isCoarse = (k == rangeStart)
                    || (k == rangeEnd)
                    || ((k % COARSE_STRIDE) == 0)
                    || (anchors != null && anchors.getBit(k));
            if (!isCoarse) {
                continue;
            }

            int word = k >>> 6;
            long bit = 1L << (k & 63);
            if (word == 0) visited0 |= bit;
            else if (word == 1) visited1 |= bit;
            else if (word == 2) visited2 |= bit;
            else visited3 |= bit;

            double dz = (double) k * STEP_DZ;
            double scale = dz / absOffsetZ;
            double dist = evaluator.evaluateHitDistance(dz, scale);
            if (dist >= 0.0D) {
                double candX = Math.max(dist + absOffsetX * scale - clearance, 0.0D);
                if (candX < targetX) {
                    targetX = candX;
                }
                if (candX < bestCoarseX) {
                    bestCoarseX = candX;
                    bestXFirstK = k;
                    bestXLastK = k;
                } else if (candX == bestCoarseX) {
                    bestXLastK = k;
                }

                double candY = Math.max(dist + absOffsetY * scale - clearance, 0.0D);
                if (candY < targetY) {
                    targetY = candY;
                }
                if (candY < bestCoarseY) {
                    bestCoarseY = candY;
                    bestYFirstK = k;
                    bestYLastK = k;
                } else if (candY == bestCoarseY) {
                    bestYLastK = k;
                }

                if (targetX == 0.0D && targetY == 0.0D) {
                    return new Vec3(Math.signum(offsetX) * targetX, Math.signum(offsetY) * targetY, offsetZ);
                }
            }
        }

        int[] centers = {
                targetX > 0.0D ? bestXFirstK : -1,
                (targetX > 0.0D && bestXLastK != bestXFirstK) ? bestXLastK : -1,
                targetY > 0.0D ? bestYFirstK : -1,
                (targetY > 0.0D && bestYLastK != bestYFirstK) ? bestYLastK : -1
        };

        for (int ci = 0; ci < centers.length; ci++) {
            int centerK = centers[ci];
            if (centerK < 0) {
                continue;
            }
            int startK = Math.max(rangeStart, centerK - COARSE_STRIDE);
            int endK = Math.min(rangeEnd, centerK + COARSE_STRIDE);
            for (int k = startK; k <= endK; k++) {
                int word = k >>> 6;
                long bit = 1L << (k & 63);
                boolean seen;
                if (word == 0) {
                    seen = (visited0 & bit) != 0L;
                    visited0 |= bit;
                } else if (word == 1) {
                    seen = (visited1 & bit) != 0L;
                    visited1 |= bit;
                } else if (word == 2) {
                    seen = (visited2 & bit) != 0L;
                    visited2 |= bit;
                } else {
                    seen = (visited3 & bit) != 0L;
                    visited3 |= bit;
                }
                if (seen) {
                    continue;
                }

                double dz = (double) k * STEP_DZ;
                double scale = dz / absOffsetZ;
                double dist = evaluator.evaluateHitDistance(dz, scale);
                if (dist >= 0.0D) {
                    double candX = Math.max(dist + absOffsetX * scale - clearance, 0.0D);
                    if (candX < targetX) {
                        targetX = candX;
                    }
                    double candY = Math.max(dist + absOffsetY * scale - clearance, 0.0D);
                    if (candY < targetY) {
                        targetY = candY;
                    }
                    if (targetX == 0.0D && targetY == 0.0D) {
                        return new Vec3(Math.signum(offsetX) * targetX, Math.signum(offsetY) * targetY, offsetZ);
                    }
                }
            }
        }

        return new Vec3(Math.signum(offsetX) * targetX, Math.signum(offsetY) * targetY, offsetZ);
    }

    /**
     * Exact reference loop mirroring upstream {@code ShoulderSurfingCamera.calcDynamicOffsets} for parity testing.
     */
    public static Vec3 referenceDynamicOffsets(
            double offsetX, double offsetY, double offsetZ,
            double absOffsetX, double absOffsetY, double absOffsetZ,
            double clearance,
            StepRayEvaluator evaluator
    ) {
        double targetX = absOffsetX;
        double targetY = absOffsetY;
        for (double dz = 0.0D; dz <= absOffsetZ; dz += STEP_DZ) {
            double scale = dz / absOffsetZ;
            double dist = evaluator.evaluateHitDistance(dz, scale);
            if (dist >= 0.0D) {
                double candX = Math.max(dist + absOffsetX * scale - clearance, 0.0D);
                if (candX < targetX) {
                    targetX = candX;
                }
                double candY = Math.max(dist + absOffsetY * scale - clearance, 0.0D);
                if (candY < targetY) {
                    targetY = candY;
                }
            }
        }
        return new Vec3(Math.signum(offsetX) * targetX, Math.signum(offsetY) * targetY, offsetZ);
    }

    private static volatile PatternListCache<Block> nonCollidableBlockCache;
    private static volatile PatternListCache<Item> adaptiveItemCacheA;
    private static volatile PatternListCache<Item> adaptiveItemCacheB;
    private static volatile PropertyListCache adaptivePropCacheA;
    private static volatile PropertyListCache adaptivePropCacheB;

    public static void resetCaches() {
        nonCollidableBlockCache = null;
        adaptiveItemCacheA = null;
        adaptiveItemCacheB = null;
        adaptivePropCacheA = null;
        adaptivePropCacheB = null;
    }

    /**
     * Exact match to Shoulder Surfing 5.x {@code Util.expressionToMatchPredicate(String)}.
     */
    public static Predicate<String> compileExpressionPredicate(String expression) {
        try {
            return Pattern.compile(expression).asMatchPredicate();
        } catch (Exception invalidPattern) {
            Objects.requireNonNull(expression);
            return expression::equals;
        }
    }

    /**
     * Accelerates Shoulder Surfing 5.x {@code ShoulderSurfingCamera.hasNoCollision}:
     * fast-exits empty collision shapes (skipping both regex evaluation and caller pillar checks on air),
     * fast-exits in O(1) when {@code nonCollidableBlocks} is empty, preserves dynamic full-block checks,
     * and caches {@code Block -> Boolean} regex matches until the config list changes.
     */
    public static boolean hasNoCollision5(
            BlockState state,
            BlockGetter level,
            BlockPos pos,
            List<? extends String> nonCollidableBlocks
    ) {
        if (state == null) {
            return false;
        }
        if (level != null && pos != null && (state.m_60795_() || state.m_60812_(level, pos).m_83281_())) {
            return true;
        }
        if (nonCollidableBlocks == null || nonCollidableBlocks.isEmpty()) {
            return false;
        }
        if (level != null && pos != null && state.m_60815_() && state.m_60838_(level, pos)) {
            return false;
        }
        Block block = state.m_60734_();
        if (block == null) {
            return false;
        }
        PatternListCache<Block> cache = nonCollidableBlockCache;
        if (cache == null || !cache.matchesSource(nonCollidableBlocks)) {
            cache = PatternListCache.compile(nonCollidableBlocks);
            if (cache == null) {
                return false;
            }
            nonCollidableBlockCache = cache;
        }
        Boolean cachedResult = cache.results.get(block);
        if (cachedResult != null) {
            return cachedResult;
        }
        String blockId = BuiltInRegistries.f_256975_.m_7981_(block).toString();
        boolean matched = cache.matchesId(blockId);
        cache.results.put(block, matched);
        return matched;
    }

    /**
     * Accelerates Shoulder Surfing 5.x {@code ComputePlayerAimStateEventHandlerImpl.isAdaptiveItemStack}:
     * caches compiled regex matches per {@link Item} across {@code useItems} and {@code holdItems} without
     * thrashing, and evaluates pre-parsed {@link ResourceLocation} {@link ItemProperties} without per-frame
     * {@code Stream}, {@code Pattern}, or {@code ResourceLocation} allocations.
     *
     * @return {@code Boolean.TRUE} / {@code Boolean.FALSE}, or {@code null} to fall back to upstream on
     *         malformed inputs so exact exception semantics are preserved.
     */
    public static Boolean isAdaptiveItemStackOrNull(
            ItemStack stack,
            List<? extends String> items,
            List<? extends String> itemProperties
    ) {
        if (stack == null || items == null || itemProperties == null) {
            return null;
        }
        Item item = stack.m_41720_();
        if (item == null) {
            return null;
        }
        if (!items.isEmpty()) {
            PatternListCache<Item> itemCache = resolveItemPatternCache(items);
            if (itemCache == null) {
                return null;
            }
            Boolean matched = itemCache.results.get(item);
            if (matched == null) {
                String itemId = BuiltInRegistries.f_257033_.m_7981_(item).toString();
                matched = itemCache.matchesId(itemId);
                itemCache.results.put(item, matched);
            }
            if (matched) {
                return Boolean.TRUE;
            }
        }
        if (!itemProperties.isEmpty()) {
            PropertyListCache propCache = resolvePropertyListCache(itemProperties);
            if (propCache == null) {
                return null;
            }
            ResourceLocation[] locations = propCache.locations;
            for (int i = 0; i < locations.length; i++) {
                if (ItemProperties.m_117829_(item, locations[i]) != null) {
                    return Boolean.TRUE;
                }
            }
        }
        return Boolean.FALSE;
    }

    private static PatternListCache<Item> resolveItemPatternCache(List<? extends String> items) {
        PatternListCache<Item> a = adaptiveItemCacheA;
        if (a != null && a.matchesSource(items)) {
            return a;
        }
        PatternListCache<Item> b = adaptiveItemCacheB;
        if (b != null && b.matchesSource(items)) {
            return b;
        }
        PatternListCache<Item> compiled = PatternListCache.compile(items);
        if (compiled != null) {
            adaptiveItemCacheB = a;
            adaptiveItemCacheA = compiled;
        }
        return compiled;
    }

    private static PropertyListCache resolvePropertyListCache(List<? extends String> props) {
        PropertyListCache a = adaptivePropCacheA;
        if (a != null && a.matchesSource(props)) {
            return a;
        }
        PropertyListCache b = adaptivePropCacheB;
        if (b != null && b.matchesSource(props)) {
            return b;
        }
        PropertyListCache compiled = PropertyListCache.compile(props);
        if (compiled != null) {
            adaptivePropCacheB = a;
            adaptivePropCacheA = compiled;
        }
        return compiled;
    }

    private static final class PatternListCache<K> {
        final List<String> snapshot;
        final Predicate<String>[] predicates;
        final ConcurrentHashMap<K, Boolean> results;

        private PatternListCache(List<String> snapshot, Predicate<String>[] predicates) {
            this.snapshot = snapshot;
            this.predicates = predicates;
            this.results = new ConcurrentHashMap<>(64);
        }

        @SuppressWarnings("unchecked")
        static <K> PatternListCache<K> compile(List<? extends String> source) {
            int size = source.size();
            List<String> copy = new ArrayList<>(size);
            Predicate<String>[] compiled = (Predicate<String>[]) new Predicate<?>[size];
            for (int i = 0; i < size; i++) {
                String expr = source.get(i);
                if (expr == null) {
                    return null;
                }
                copy.add(expr);
                compiled[i] = compileExpressionPredicate(expr);
            }
            return new PatternListCache<>(Collections.unmodifiableList(copy), compiled);
        }

        boolean matchesSource(List<? extends String> other) {
            return this.snapshot.equals(other);
        }

        boolean matchesId(String registryId) {
            Predicate<String>[] preds = this.predicates;
            for (int i = 0; i < preds.length; i++) {
                if (preds[i].test(registryId)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class PropertyListCache {
        final List<String> snapshot;
        final ResourceLocation[] locations;

        private PropertyListCache(List<String> snapshot, ResourceLocation[] locations) {
            this.snapshot = snapshot;
            this.locations = locations;
        }

        static PropertyListCache compile(List<? extends String> source) {
            int size = source.size();
            List<String> copy = new ArrayList<>(size);
            ResourceLocation[] locs = new ResourceLocation[size];
            for (int i = 0; i < size; i++) {
                String raw = source.get(i);
                if (raw == null) {
                    return null;
                }
                ResourceLocation parsed = ResourceLocation.m_135820_(raw);
                if (parsed == null) {
                    return null;
                }
                copy.add(raw);
                locs[i] = parsed;
            }
            return new PropertyListCache(Collections.unmodifiableList(copy), locs);
        }

        boolean matchesSource(List<? extends String> other) {
            return this.snapshot.equals(other);
        }
    }
}
