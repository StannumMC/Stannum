package io.github.stannummc.stannum.compat.superbwarfare;

import com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.atsuishio.superbwarfare.init.ModTags;
import com.atsuishio.superbwarfare.tools.OBB;
import com.atsuishio.superbwarfare.tools.SeekTool;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Intersectiond;
import org.joml.Quaterniond;
import org.joml.Vector2d;
import org.joml.Vector3d;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

public final class SuperbWarfareCompat {
    public static final Predicate<Entity> FAST_NOT_IN_SMOKE =
            entity -> SuperbWarfareEntityIndex.isNotInSmoke(entity, 8.0);
    public static final BiPredicate<Entity, Double> FAST_NOT_IN_SMOKE_RANGE =
            (entity, range) -> range != null && SuperbWarfareEntityIndex.isNotInSmokeAnyEntity(entity, range);

    private static final class Scratch {
        final Vector3d[] axes = {new Vector3d(), new Vector3d(), new Vector3d()};
        final Quaterniond invRot = new Quaterniond();
        final Vector3d tmpA = new Vector3d();
        final Vector3d tmpB = new Vector3d();
        final Vector2d rayHit = new Vector2d();
    }

    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    public static final class LightSnapshot {
        public static final LightSnapshot EMPTY = new LightSnapshot(new long[0], new long[0], 0, 0L);

        private final long[] keys;
        private final long[] values;
        private final int mask;
        private final long tickMask;

        private LightSnapshot(long[] keys, long[] values, int mask, long tickMask) {
            this.keys = keys;
            this.values = values;
            this.mask = mask;
            this.tickMask = tickMask;
        }

        public boolean isEmpty() {
            return this.values.length == 0;
        }

        public int getLevel(long pos) {
            long[] vals = this.values;
            if (vals.length == 0) {
                return -1;
            }
            long[] ks = this.keys;
            int m = this.mask;
            int idx = (int) HashCommon.mix(pos) & m;
            while (true) {
                long packed = vals[idx];
                if (packed == 0L) {
                    return -1;
                }
                if (ks[idx] == pos) {
                    return computeSparkLevel(packed, this.tickMask);
                }
                idx = (idx + 1) & m;
            }
        }

        public static LightSnapshot fromMap(Long2LongOpenHashMap sparks, long currentTick) {
            int size = sparks.size();
            if (size == 0) {
                return EMPTY;
            }
            int cap = Math.max(4, HashCommon.nextPowerOfTwo(size * 2 + 1));
            int mask = cap - 1;
            long[] keys = new long[cap];
            long[] values = new long[cap];
            for (Long2LongMap.Entry entry : sparks.long2LongEntrySet()) {
                long packed = entry.getLongValue();
                if (packed == 0L) {
                    continue;
                }
                long key = entry.getLongKey();
                int idx = (int) HashCommon.mix(key) & mask;
                while (values[idx] != 0L) {
                    idx = (idx + 1) & mask;
                }
                keys[idx] = key;
                values[idx] = packed;
            }
            return new LightSnapshot(keys, values, mask, currentTick & 0xFFFFL);
        }

        public static int computeSparkLevel(long packed, long now) {
            int maxLv = (int) (packed >>> 48);
            int minLv = (int) ((packed >>> 32) & 0xFFL);
            long start = (packed >>> 16) & 0xFFFFL;
            long end = packed & 0xFFFFL;
            long total = (end - start) & 0xFFFFL;
            long elapsed = (now - start) & 0xFFFFL;
            if (elapsed > total) {
                return -1;
            }
            if (total == 0L) {
                return maxLv;
            }
            double t = (double) elapsed / (double) total;
            double ease = 1.0 - t * t;
            int raw = minLv + (int) ((maxLv - minLv) * ease);
            return Math.max(1, Math.min(15, raw));
        }
    }

    public static void clearLevel(Level level) {
        synchronized (DUMMY_PROJECTILES) {
            DUMMY_PROJECTILES.remove(level);
        }
    }

    // Weak-keyed Level -> (projectileTypeId -> cached dummy Entity for GeoVehicleRenderer)
    private static final Map<Level, Map<String, Optional<Entity>>> DUMMY_PROJECTILES =
            Collections.synchronizedMap(new WeakHashMap<>(4));
    private static final String[][][] DUMMY_BONE_NAMES = buildDummyBoneNameTable(8, 8, 32);
    private static final double TRACE_SEGMENT_LENGTH = 64.0;
    private static final MethodHandle FAST_PROJECTILE_SET_SYNCED_TICK = findSetSyncedTick();
    private static final MethodHandle CLIENT_EVENT_IS_NACELLE_CAM = findIsNacelleCam();

    private SuperbWarfareCompat() {}

    private static MethodHandle findSetSyncedTick() {
        try {
            return MethodHandles.publicLookup().findVirtual(
                    FastThrowableProjectile.class, "setSyncedTick", MethodType.methodType(void.class, int.class));
        } catch (Throwable absent) {
            return null;
        }
    }

    private static MethodHandle findIsNacelleCam() {
        try {
            return MethodHandles.publicLookup().findStatic(
                    ClientEventHandler.class, "isNacelleCam", MethodType.methodType(boolean.class, Player.class));
        } catch (Throwable absent) {
            return null;
        }
    }

    public static boolean isNacelleCam(Player player) {
        if (CLIENT_EVENT_IS_NACELLE_CAM == null || player == null) {
            return false;
        }
        try {
            return (boolean) CLIENT_EVENT_IS_NACELLE_CAM.invokeExact(player);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String[][][] buildDummyBoneNameTable(int seats, int weapons, int slots) {
        String[][][] table = new String[seats][weapons][slots];
        for (int i = 0; i < seats; i++) {
            for (int k = 0; k < weapons; k++) {
                for (int j = 0; j < slots; j++) {
                    table[i][k][j] = "dummy_" + i + "_" + k + "_" + (j + 1);
                }
            }
        }
        return table;
    }

    public static String dummyBoneName(int seatIdx, int weaponIdx, int slotIdx) {
        if (seatIdx >= 0 && seatIdx < DUMMY_BONE_NAMES.length
                && weaponIdx >= 0 && weaponIdx < DUMMY_BONE_NAMES[0].length
                && slotIdx >= 0 && slotIdx < DUMMY_BONE_NAMES[0][0].length) {
            return DUMMY_BONE_NAMES[seatIdx][weaponIdx][slotIdx];
        }
        return "dummy_" + seatIdx + "_" + weaponIdx + "_" + (slotIdx + 1);
    }

    public static Entity getOrCreateDummyProjectile(Level level, String projectileTypeId) {
        if (level == null || projectileTypeId == null || projectileTypeId.isEmpty()) {
            return null;
        }
        Map<String, Optional<Entity>> perType;
        synchronized (DUMMY_PROJECTILES) {
            perType = DUMMY_PROJECTILES.computeIfAbsent(level, k -> new HashMap<>(16));
        }
        Optional<Entity> cached = perType.get(projectileTypeId);
        if (cached != null) {
            return cached.orElse(null);
        }
        Entity created = null;
        Optional<EntityType<?>> optType = EntityType.byString(projectileTypeId);
        if (optType.isPresent()) {
            created = optType.get().create(level);
            if (created != null) {
                created.tickCount = 1;
                if (FAST_PROJECTILE_SET_SYNCED_TICK != null && created instanceof FastThrowableProjectile fast) {
                    try {
                        FAST_PROJECTILE_SET_SYNCED_TICK.invokeExact(fast, 1);
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
        perType.put(projectileTypeId, Optional.ofNullable(created));
        return created;
    }

    public static Entity cameraFindLookingEntitySegment(Player player, Vec3 viewPos, Vec3 viewVec,
                                                        double startRange, double endRange, double colliderDistSqr) {
        if (player == null || viewPos == null || viewVec == null || endRange <= startRange) {
            return null;
        }
        double vecLen = viewVec.length();
        if (vecLen < 1.0e-6) {
            return null;
        }
        double startScaled = startRange * vecLen;
        double endScaled = endRange * vecLen;
        double maxRangeSqr = endScaled * endScaled;
        double limitSqr = Math.min(colliderDistSqr, maxRangeSqr);
        if (limitSqr <= startScaled * startScaled) {
            return null;
        }

        Entity ridden = player.getVehicle();
        Predicate<Entity> filter = entity -> !entity.isSpectator()
                && entity.isAlive()
                && !(entity instanceof Projectile)
                && SeekTool.BASIC_FILTER.test(entity)
                && !entity.getType().is(ModTags.EntityTypes.DECOY)
                && SeekTool.NOT_IN_SMOKE.test(entity)
                && entity != player
                && entity != ridden;

        double step = TRACE_SEGMENT_LENGTH / Math.max(1.0, vecLen);
        AABB playerBox = player.getBoundingBox();
        for (double s0 = startRange; s0 < endRange; s0 += step) {
            double s1 = Math.min(endRange, s0 + step);
            double s1Scaled = s1 * vecLen;
            double segMaxDistSqr = Math.min(limitSqr, s1Scaled * s1Scaled);
            Vec3 segEnd = viewPos.add(
                    viewVec.x * s1,
                    viewVec.y * s1,
                    viewVec.z * s1
            );
            AABB segBox;
            if (s0 <= 0.0) {
                double minX = Math.min(playerBox.minX, Math.min(viewPos.x, segEnd.x)) - 1.5;
                double minY = Math.min(playerBox.minY, Math.min(viewPos.y, segEnd.y)) - 1.5;
                double minZ = Math.min(playerBox.minZ, Math.min(viewPos.z, segEnd.z)) - 1.5;
                double maxX = Math.max(playerBox.maxX, Math.max(viewPos.x, segEnd.x)) + 1.5;
                double maxY = Math.max(playerBox.maxY, Math.max(viewPos.y, segEnd.y)) + 1.5;
                double maxZ = Math.max(playerBox.maxZ, Math.max(viewPos.z, segEnd.z)) + 1.5;
                segBox = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
            } else {
                double overlap = Math.max(0.0, s0 - 2.0);
                Vec3 segStart = viewPos.add(
                        viewVec.x * overlap,
                        viewVec.y * overlap,
                        viewVec.z * overlap
                );
                segBox = new AABB(segStart, segEnd).inflate(1.5);
            }
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, viewPos, segEnd, segBox, filter, segMaxDistSqr);
            if (hit != null) {
                double hitDistSqr = viewPos.distanceToSqr(hit.getLocation());
                if (hitDistSqr < limitSqr && hitDistSqr <= maxRangeSqr) {
                    return hit.getEntity();
                }
            }
            if (s1Scaled * s1Scaled >= limitSqr) {
                break;
            }
        }
        return null;
    }

    private static Vector3d[] computeAxes(Quaterniond rotation, Scratch s) {
        Vector3d[] out = s.axes;
        out[0].set(1.0, 0.0, 0.0);
        rotation.transform(out[0]);
        out[1].set(0.0, 1.0, 0.0);
        rotation.transform(out[1]);
        out[2].set(0.0, 0.0, 1.0);
        rotation.transform(out[2]);
        return out;
    }

    public static boolean isObbCollidingAabb(OBB obb, AABB aabb) {
        if (!((Object) obb instanceof ObbAccess acc)) {
            return false;
        }
        Vector3d c = acc.stannum$center();
        Vector3d e = acc.stannum$extents();
        Quaterniond r = acc.stannum$rotation();

        double acx = (aabb.minX + aabb.maxX) * 0.5;
        double acy = (aabb.minY + aabb.maxY) * 0.5;
        double acz = (aabb.minZ + aabb.maxZ) * 0.5;
        double ahx = (aabb.maxX - aabb.minX) * 0.5;
        double ahy = (aabb.maxY - aabb.minY) * 0.5;
        double ahz = (aabb.maxZ - aabb.minZ) * 0.5;

        double maxReach = Math.abs(e.x) + Math.abs(e.y) + Math.abs(e.z) + 1.0e-6;
        if (Math.abs(c.x - acx) > maxReach + ahx
                || Math.abs(c.y - acy) > maxReach + ahy
                || Math.abs(c.z - acz) > maxReach + ahz) {
            return false;
        }

        Scratch s = SCRATCH.get();
        Vector3d[] axes = computeAxes(r, s);
        return Intersectiond.testObOb(
                c.x, c.y, c.z,
                axes[0].x, axes[0].y, axes[0].z,
                axes[1].x, axes[1].y, axes[1].z,
                axes[2].x, axes[2].y, axes[2].z,
                e.x, e.y, e.z,
                acx, acy, acz,
                1.0, 0.0, 0.0,
                0.0, 1.0, 0.0,
                0.0, 0.0, 1.0,
                ahx, ahy, ahz
        );
    }

    public static boolean obbContains(Vector3d c, Vector3d e, Quaterniond r, Vec3 vec3) {
        double rx = vec3.x - c.x;
        double ry = vec3.y - c.y;
        double rz = vec3.z - c.z;
        double maxReach = Math.abs(e.x) + Math.abs(e.y) + Math.abs(e.z) + 1.0e-6;
        if (Math.abs(rx) > maxReach || Math.abs(ry) > maxReach || Math.abs(rz) > maxReach) {
            return false;
        }
        Vector3d[] axes = computeAxes(r, SCRATCH.get());
        double projX = Math.abs(rx * axes[0].x + ry * axes[0].y + rz * axes[0].z);
        if (projX > e.x) return false;
        double projY = Math.abs(rx * axes[1].x + ry * axes[1].y + rz * axes[1].z);
        if (projY > e.y) return false;
        double projZ = Math.abs(rx * axes[2].x + ry * axes[2].y + rz * axes[2].z);
        return projZ <= e.z;
    }

    public static int obbEmbeddingFace(Vector3d c, Vector3d e, Quaterniond r, Vec3 vec3) {
        Vector3d[] axes = computeAxes(r, SCRATCH.get());
        double rx = vec3.x - c.x;
        double ry = vec3.y - c.y;
        double rz = vec3.z - c.z;

        double dot0 = rx * axes[0].x + ry * axes[0].y + rz * axes[0].z;
        double dot1 = rx * axes[1].x + ry * axes[1].y + rz * axes[1].z;
        double dot2 = rx * axes[2].x + ry * axes[2].y + rz * axes[2].z;

        double dx = e.x - Math.abs(dot0);
        double dy = e.y - Math.abs(dot1);
        double dz = e.z - Math.abs(dot2);

        double min = dx;
        int index = 1;
        double chosenDot = dot0;
        if (dy < min) {
            min = dy;
            index = 2;
            chosenDot = dot1;
        }
        if (dz < min) {
            index = 3;
            chosenDot = dot2;
        }
        return chosenDot < 0.0 ? -index : index;
    }

    public static double obbEmbeddingDepth(Vector3d c, Vector3d e, Quaterniond r, Vec3 vec3) {
        Vector3d[] axes = computeAxes(r, SCRATCH.get());
        double rx = vec3.x - c.x;
        double ry = vec3.y - c.y;
        double rz = vec3.z - c.z;

        double dx = e.x - Math.abs(rx * axes[0].x + ry * axes[0].y + rz * axes[0].z);
        double dy = e.y - Math.abs(rx * axes[1].x + ry * axes[1].y + rz * axes[1].z);
        double dz = e.z - Math.abs(rx * axes[2].x + ry * axes[2].y + rz * axes[2].z);

        double minDepth = dx;
        if (Math.abs(dy) < Math.abs(minDepth)) minDepth = dy;
        if (Math.abs(dz) < Math.abs(minDepth)) minDepth = dz;
        return minDepth;
    }

    public static Optional<Vector3d> obbClip(Vector3d c, Vector3d e, Quaterniond r,
                                             Vector3d pFrom, Vector3d pTo) {
        Vector3d[] axes = computeAxes(r, SCRATCH.get());
        double fx = pFrom.x - c.x, fy = pFrom.y - c.y, fz = pFrom.z - c.z;
        double tx = pTo.x - c.x, ty = pTo.y - c.y, tz = pTo.z - c.z;

        double lf0 = fx * axes[0].x + fy * axes[0].y + fz * axes[0].z;
        double lf1 = fx * axes[1].x + fy * axes[1].y + fz * axes[1].z;
        double lf2 = fx * axes[2].x + fy * axes[2].y + fz * axes[2].z;

        double lt0 = tx * axes[0].x + ty * axes[0].y + tz * axes[0].z;
        double lt1 = tx * axes[1].x + ty * axes[1].y + tz * axes[1].z;
        double lt2 = tx * axes[2].x + ty * axes[2].y + tz * axes[2].z;

        double d0 = lt0 - lf0;
        double d1 = lt1 - lf1;
        double d2 = lt2 - lf2;

        double tEnter = 0.0;
        double tExit = 1.0;

        // Slab X
        if (Math.abs(d0) < 1.0e-7f) {
            if (lf0 < -e.x || lf0 > e.x) return Optional.empty();
        } else {
            double inv = 1.0 / d0;
            double t1 = (-e.x - lf0) * inv;
            double t2 = (e.x - lf0) * inv;
            double tNear = Math.min(t1, t2);
            double tFar = Math.max(t1, t2);
            if (tNear > tEnter) tEnter = tNear;
            if (tFar < tExit) tExit = tFar;
            if (tEnter > tExit) return Optional.empty();
        }

        // Slab Y
        if (Math.abs(d1) < 1.0e-7f) {
            if (lf1 < -e.y || lf1 > e.y) return Optional.empty();
        } else {
            double inv = 1.0 / d1;
            double t1 = (-e.y - lf1) * inv;
            double t2 = (e.y - lf1) * inv;
            double tNear = Math.min(t1, t2);
            double tFar = Math.max(t1, t2);
            if (tNear > tEnter) tEnter = tNear;
            if (tFar < tExit) tExit = tFar;
            if (tEnter > tExit) return Optional.empty();
        }

        // Slab Z
        if (Math.abs(d2) < 1.0e-7f) {
            if (lf2 < -e.z || lf2 > e.z) return Optional.empty();
        } else {
            double inv = 1.0 / d2;
            double t1 = (-e.z - lf2) * inv;
            double t2 = (e.z - lf2) * inv;
            double tNear = Math.min(t1, t2);
            double tFar = Math.max(t1, t2);
            if (tNear > tEnter) tEnter = tNear;
            if (tFar < tExit) tExit = tFar;
            if (tEnter > tExit) return Optional.empty();
        }

        double hit0 = lf0 + d0 * tEnter;
        double hit1 = lf1 + d1 * tEnter;
        double hit2 = lf2 + d2 * tEnter;
        return Optional.of(new Vector3d(
                c.x + axes[0].x * hit0 + axes[1].x * hit1 + axes[2].x * hit2,
                c.y + axes[0].y * hit0 + axes[1].y * hit1 + axes[2].y * hit2,
                c.z + axes[0].z * hit0 + axes[1].z * hit1 + axes[2].z * hit2
        ));
    }

    public static Vec3 obbRayIntersect(OBB obb, Vec3 start, Vec3 end) {
        if (!((Object) obb instanceof ObbAccess acc)) {
            return null;
        }
        Vector3d c = acc.stannum$center();
        Vector3d e = acc.stannum$extents();
        Quaterniond r = acc.stannum$rotation();

        Scratch s = SCRATCH.get();
        s.invRot.set(r).conjugate();
        s.tmpA.set(start.x - c.x, start.y - c.y, start.z - c.z);
        s.invRot.transform(s.tmpA);

        s.tmpB.set(end.x - c.x, end.y - c.y, end.z - c.z);
        s.invRot.transform(s.tmpB);

        double dx = s.tmpB.x - s.tmpA.x;
        double dy = s.tmpB.y - s.tmpA.y;
        double dz = s.tmpB.z - s.tmpA.z;

        boolean intersects = Intersectiond.intersectRayAab(
                s.tmpA.x, s.tmpA.y, s.tmpA.z,
                dx, dy, dz,
                -e.x, -e.y, -e.z,
                e.x, e.y, e.z,
                s.rayHit
        );
        if (!intersects) {
            return null;
        }
        double clampedT = Math.max(0.0, Math.min(1.0, s.rayHit.x));
        s.tmpA.set(
                s.tmpA.x + clampedT * dx,
                s.tmpA.y + clampedT * dy,
                s.tmpA.z + clampedT * dz
        );
        r.transform(s.tmpA);
        return new Vec3(s.tmpA.x + c.x, s.tmpA.y + c.y, s.tmpA.z + c.z);
    }
}
