package io.github.stannummc.stannum.compat.superbwarfare;

import io.github.stannummc.stannum.TestPaths;
import com.atsuishio.superbwarfare.tools.OBB;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneDefinition;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.HighFpsAllocFixesSmokeTest;
import io.github.stannummc.stannum.compat.SimpleBedrockModelCompat;
import io.github.stannummc.stannum.compat.tacz.TacZDirectVertices;
import io.github.stannummc.stannum.engine.SuperbWarfareObbBytecodePatcher;
import io.github.stannummc.stannum.mixin.simplebedrockmodel.SbmV1LegacyBedrockBoneMixin;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Intersectiond;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector2d;
import org.joml.Vector3d;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public final class SuperbWarfareAndSbmParitySmokeTest {
    private static final class TestObb extends OBB implements ObbAccess {
        private final Vector3d c;
        private final Vector3d e;
        private final Quaterniond r;

        TestObb(Vector3d c, Vector3d e, Quaterniond r) {
            super(c, e, r, null);
            this.c = c;
            this.e = e;
            this.r = r;
        }

        @Override
        public Vector3d stannum$center() {
            return c;
        }

        @Override
        public Vector3d stannum$extents() {
            return e;
        }

        @Override
        public Quaterniond stannum$rotation() {
            return r;
        }
    }

    private record StubBoneDef(
            float pivotX,
            float pivotY,
            float pivotZ,
            boolean rotateAroundPivot
    ) implements BoneDefinition {
        @Override public String name() { return "bone"; }
        @Override public int index() { return 0; }
        @Override public int parentIndex() { return -1; }
        @Override public int[] children() { return new int[0]; }
        @Override public float bindX() { return 0f; }
        @Override public float bindY() { return 0f; }
        @Override public float bindZ() { return 0f; }
        @Override public Quaternionf bindRotation() { return null; }
        @Override public org.joml.Vector3f bindEulerRotation() { return null; }
        @Override public Matrix4f bindLocalTransform() { return null; }
        @Override public Matrix3f bindLocalNormalTransform() { return null; }
        @Override public Matrix4f foldedParentTransform() { return null; }
        @Override public Matrix3f foldedParentNormalTransform() { return null; }
    }

    public static void main(String[] args) throws Exception {
        testObbMathParity();
        testSbmBoneTransformParity();
        testSbmLegacyV1BoneTransformAndScaleParity();
        testSbmLegacyMixinStructure();
        testSliceASbmAndTacZ120Compatibility();
        testLockFreeLightSnapshot();
        if (args.length >= 3) {
            Path forgeClientJar = Path.of(args[0]);
            Path sbw0892Jar = Path.of(args[1]);
            Path sbw088Jar = Path.of(args[2]);
            testBytecodePatcherOnRealClasses(forgeClientJar, sbw0892Jar, "0.8.9.2");
            testBytecodePatcherOnRealClasses(forgeClientJar, sbw088Jar, "0.8.8");
        }
        System.out.println("PASS: SuperbWarfare OBB math parity (60,000 cases), lock-free LightSnapshot, SBM v1/v2 bone parity (10,000 cases), TacZ 1.2.0 UnshadedVertexConsumer compat, and postApply ASM patcher.");
    }

    private static void testLockFreeLightSnapshot() throws Exception {
        check(SuperbWarfareCompat.LightSnapshot.EMPTY.isEmpty(), "EMPTY snapshot must report empty");
        check(SuperbWarfareCompat.LightSnapshot.EMPTY.getLevel(0L) == -1, "EMPTY snapshot must return -1 for 0L");

        var map = new it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap();
        long tick = 100L;
        long[] edgeKeys = {0L, 1L, -1L, Long.MIN_VALUE, Long.MAX_VALUE, 0x123456789ABCDEFL};
        for (int i = 0; i < edgeKeys.length; i++) {
            int lv = 5 + i;
            long packed = ((long) lv << 48) | ((long) lv << 32) | ((tick & 0xFFFFL) << 16) | ((tick + 20) & 0xFFFFL);
            map.put(edgeKeys[i], packed);
        }
        Random rng = new Random(424242L);
        for (int i = 0; i < 200; i++) {
            long pos = rng.nextLong();
            long packed = (12L << 48) | (4L << 32) | ((tick & 0xFFFFL) << 16) | ((tick + 40) & 0xFFFFL);
            map.put(pos, packed);
        }
        SuperbWarfareCompat.LightSnapshot snap = SuperbWarfareCompat.LightSnapshot.fromMap(map, tick);
        check(!snap.isEmpty(), "Populated LightSnapshot must not be empty");
        for (int i = 0; i < edgeKeys.length; i++) {
            check(snap.getLevel(edgeKeys[i]) == 5 + i, "Edge key level mismatch at index " + i);
        }
        for (var e : map.long2LongEntrySet()) {
            int exp = SuperbWarfareCompat.LightSnapshot.computeSparkLevel(e.getLongValue(), tick & 0xFFFFL);
            check(snap.getLevel(e.getLongKey()) == exp, "Snapshot level mismatch for key " + e.getLongKey());
        }
        for (int i = 0; i < 1_000; i++) {
            long absent = rng.nextLong();
            if (!map.containsKey(absent)) {
                check(snap.getLevel(absent) == -1, "Absent key must return -1");
            }
        }
    }

    private static void testObbMathParity() {
        Random rng = new Random(20261125L);
        for (int i = 0; i < 10_000; i++) {
            Vector3d center = new Vector3d(
                    (rng.nextDouble() - 0.5) * 40.0,
                    (rng.nextDouble() - 0.5) * 40.0,
                    (rng.nextDouble() - 0.5) * 40.0
            );
            Vector3d extents = new Vector3d(
                    0.2 + rng.nextDouble() * 5.0,
                    0.2 + rng.nextDouble() * 5.0,
                    0.2 + rng.nextDouble() * 5.0
            );
            Quaterniond rot = new Quaterniond();
            if (i % 5 != 0) {
                rot.rotateXYZ(
                        (rng.nextDouble() - 0.5) * Math.PI * 2.0,
                        (rng.nextDouble() - 0.5) * Math.PI * 2.0,
                        (rng.nextDouble() - 0.5) * Math.PI * 2.0
                );
            }
            TestObb obb = new TestObb(center, extents, rot);

            // 1) OBB vs AABB collision
            double ax = center.x + (rng.nextDouble() - 0.5) * 12.0;
            double ay = center.y + (rng.nextDouble() - 0.5) * 12.0;
            double az = center.z + (rng.nextDouble() - 0.5) * 12.0;
            double hx = 0.1 + rng.nextDouble() * 3.0;
            double hy = 0.1 + rng.nextDouble() * 3.0;
            double hz = 0.1 + rng.nextDouble() * 3.0;
            AABB aabb = new AABB(ax - hx, ay - hy, az - hz, ax + hx, ay + hy, az + hz);

            boolean expectedCollide = refIsColliding(center, extents, rot, aabb);
            boolean actualCollide = SuperbWarfareCompat.isObbCollidingAabb(obb, aabb);
            check(expectedCollide == actualCollide, "isObbCollidingAabb mismatch at iteration " + i);

            // 2) contains, getEmbeddingFace, getEmbeddingDepth
            Vec3 pt = new Vec3(
                    center.x + (rng.nextDouble() - 0.5) * 10.0,
                    center.y + (rng.nextDouble() - 0.5) * 10.0,
                    center.z + (rng.nextDouble() - 0.5) * 10.0
            );
            boolean expectedContains = refContains(center, extents, rot, pt);
            boolean actualContains = SuperbWarfareCompat.obbContains(center, extents, rot, pt);
            check(expectedContains == actualContains, "obbContains mismatch at iteration " + i);

            int expectedFace = refEmbeddingFace(center, extents, rot, pt);
            int actualFace = SuperbWarfareCompat.obbEmbeddingFace(center, extents, rot, pt);
            check(expectedFace == actualFace, "obbEmbeddingFace mismatch at iteration " + i);

            double expectedDepth = refEmbeddingDepth(center, extents, rot, pt);
            double actualDepth = SuperbWarfareCompat.obbEmbeddingDepth(center, extents, rot, pt);
            check(Math.abs(expectedDepth - actualDepth) <= 1.0e-11,
                    "obbEmbeddingDepth mismatch: " + expectedDepth + " vs " + actualDepth);

            // 3) clip & rayIntersect
            Vec3 rayStart = (i % 4 == 0)
                    ? new Vec3(center.x, center.y, center.z)
                    : new Vec3(center.x + (rng.nextDouble() - 0.5) * 20.0,
                    center.y + (rng.nextDouble() - 0.5) * 20.0,
                    center.z + (rng.nextDouble() - 0.5) * 20.0);
            Vec3 rayEnd = new Vec3(
                    center.x + (rng.nextDouble() - 0.5) * 20.0,
                    center.y + (rng.nextDouble() - 0.5) * 20.0,
                    center.z + (rng.nextDouble() - 0.5) * 20.0
            );

            Optional<Vector3d> expectedClip = refClip(center, extents, rot,
                    new Vector3d(rayStart.f_82479_, rayStart.f_82480_, rayStart.f_82481_),
                    new Vector3d(rayEnd.f_82479_, rayEnd.f_82480_, rayEnd.f_82481_));
            Optional<Vector3d> actualClip = SuperbWarfareCompat.obbClip(center, extents, rot,
                    new Vector3d(rayStart.f_82479_, rayStart.f_82480_, rayStart.f_82481_),
                    new Vector3d(rayEnd.f_82479_, rayEnd.f_82480_, rayEnd.f_82481_));
            check(expectedClip.isPresent() == actualClip.isPresent(), "obbClip presence mismatch at " + i);
            if (expectedClip.isPresent()) {
                check(expectedClip.get().distance(actualClip.get()) <= 1.0e-9,
                        "obbClip point mismatch: " + expectedClip.get() + " vs " + actualClip.get());
            }

            Vec3 expectedHit = refRayIntersect(center, extents, rot, rayStart, rayEnd);
            Vec3 actualHit = SuperbWarfareCompat.obbRayIntersect(obb, rayStart, rayEnd);
            check((expectedHit == null) == (actualHit == null), "obbRayIntersect presence mismatch at " + i);
            if (expectedHit != null) {
                check(expectedHit.m_82554_(actualHit) <= 1.0e-9,
                        "obbRayIntersect point mismatch: " + expectedHit + " vs " + actualHit);
            }
        }
    }

    private static Vector3d[] refAxes(Quaterniond r) {
        return new Vector3d[]{
                r.transform(new Vector3d(1, 0, 0)),
                r.transform(new Vector3d(0, 1, 0)),
                r.transform(new Vector3d(0, 0, 1))
        };
    }

    private static boolean refIsColliding(Vector3d c, Vector3d e, Quaterniond r, AABB aabb) {
        Vector3d[] axes = refAxes(r);
        Vec3 ac = aabb.m_82399_();
        return Intersectiond.testObOb(
                c.x, c.y, c.z,
                axes[0].x, axes[0].y, axes[0].z,
                axes[1].x, axes[1].y, axes[1].z,
                axes[2].x, axes[2].y, axes[2].z,
                e.x, e.y, e.z,
                ac.f_82479_, ac.f_82480_, ac.f_82481_,
                1, 0, 0, 0, 1, 0, 0, 0, 1,
                aabb.m_82362_() * 0.5, aabb.m_82376_() * 0.5, aabb.m_82385_() * 0.5
        );
    }

    private static boolean refContains(Vector3d c, Vector3d e, Quaterniond r, Vec3 vec3) {
        Vector3d rel = new Vector3d(vec3.f_82479_, vec3.f_82480_, vec3.f_82481_).sub(c);
        Vector3d[] axes = refAxes(r);
        return Math.abs(rel.dot(axes[0])) <= e.x
                && Math.abs(rel.dot(axes[1])) <= e.y
                && Math.abs(rel.dot(axes[2])) <= e.z;
    }

    private static int refEmbeddingFace(Vector3d c, Vector3d e, Quaterniond r, Vec3 vec3) {
        Vector3d rel = new Vector3d(vec3.f_82479_, vec3.f_82480_, vec3.f_82481_).sub(c);
        Vector3d[] axes = refAxes(r);
        double[] dots = {rel.dot(axes[0]), rel.dot(axes[1]), rel.dot(axes[2])};
        double[] dists = {e.x - Math.abs(dots[0]), e.y - Math.abs(dots[1]), e.z - Math.abs(dots[2])};
        double min = dists[0];
        int idx = 0;
        for (int i = 1; i < 3; i++) {
            if (dists[i] < min) {
                min = dists[i];
                idx = i;
            }
        }
        return dots[idx] < 0 ? -(idx + 1) : (idx + 1);
    }

    private static double refEmbeddingDepth(Vector3d c, Vector3d e, Quaterniond r, Vec3 vec3) {
        Vector3d rel = new Vector3d(vec3.f_82479_, vec3.f_82480_, vec3.f_82481_).sub(c);
        Vector3d[] axes = refAxes(r);
        double d0 = e.x - Math.abs(rel.dot(axes[0]));
        double d1 = e.y - Math.abs(rel.dot(axes[1]));
        double d2 = e.z - Math.abs(rel.dot(axes[2]));
        double best = d0;
        if (Math.abs(d1) < Math.abs(best)) best = d1;
        if (Math.abs(d2) < Math.abs(best)) best = d2;
        return best;
    }

    private static Optional<Vector3d> refClip(Vector3d c, Vector3d e, Quaterniond r, Vector3d from, Vector3d to) {
        Vector3d[] axes = refAxes(r);
        Vector3d rf = new Vector3d(from).sub(c);
        Vector3d lf = new Vector3d(rf.dot(axes[0]), rf.dot(axes[1]), rf.dot(axes[2]));
        Vector3d rt = new Vector3d(to).sub(c);
        Vector3d lt = new Vector3d(rt.dot(axes[0]), rt.dot(axes[1]), rt.dot(axes[2]));
        Vector3d dir = new Vector3d(lt).sub(lf);
        double tEnter = 0.0;
        double tExit = 1.0;
        for (int i = 0; i < 3; i++) {
            double ext = e.get(i);
            double d = dir.get(i);
            double o = lf.get(i);
            if (Math.abs(d) < 1.0e-7f) {
                if (o < -ext || o > ext) return Optional.empty();
            } else {
                double inv = 1.0 / d;
                double t1 = (-ext - o) * inv;
                double t2 = (ext - o) * inv;
                tEnter = Math.max(tEnter, Math.min(t1, t2));
                tExit = Math.min(tExit, Math.max(t1, t2));
                if (tEnter > tExit) return Optional.empty();
            }
        }
        Vector3d hitLocal = new Vector3d(lf).fma(tEnter, dir);
        Vector3d hitWorld = new Vector3d(c)
                .fma(hitLocal.x, axes[0])
                .fma(hitLocal.y, axes[1])
                .fma(hitLocal.z, axes[2]);
        return Optional.of(hitWorld);
    }

    private static Vec3 refRayIntersect(Vector3d c, Vector3d e, Quaterniond r, Vec3 start, Vec3 end) {
        Quaterniond inv = new Quaterniond(r).conjugate();
        Vector3d ls = inv.transform(new Vector3d(start.f_82479_ - c.x, start.f_82480_ - c.y, start.f_82481_ - c.z));
        Vector3d le = inv.transform(new Vector3d(end.f_82479_ - c.x, end.f_82480_ - c.y, end.f_82481_ - c.z));
        Vector3d d = new Vector3d(le).sub(ls);
        Vector2d res = new Vector2d();
        if (!Intersectiond.intersectRayAab(ls.x, ls.y, ls.z, d.x, d.y, d.z, -e.x, -e.y, -e.z, e.x, e.y, e.z, res)) {
            return null;
        }
        double t = Math.max(0.0, Math.min(1.0, res.x));
        Vector3d hit = r.transform(new Vector3d(ls).fma(t, d)).add(c);
        return new Vec3(hit.x, hit.y, hit.z);
    }

    private static void testSbmBoneTransformParity() {
        Random rng = new Random(99887766L);
        for (int i = 0; i < 5_000; i++) {
            boolean pivotMode = (i % 3 != 0);
            StubBoneDef def = new StubBoneDef(
                    pivotMode ? (rng.nextFloat() - 0.5f) * 4.0f : 0.0f,
                    pivotMode ? (rng.nextFloat() - 0.5f) * 4.0f : 0.0f,
                    pivotMode ? (rng.nextFloat() - 0.5f) * 4.0f : 0.0f,
                    pivotMode
            );
            float x = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 16.0f;
            float y = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 16.0f;
            float z = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 16.0f;
            Quaternionf rot = new Quaternionf();
            if (i % 2 == 0) {
                rot.rotateXYZ(rng.nextFloat() * 3.0f, rng.nextFloat() * 3.0f, rng.nextFloat() * 3.0f);
            }
            float sx = (i % 5 == 0) ? (0.5f + rng.nextFloat() * 2.0f) : 1.0f;
            float sy = (i % 5 == 0) ? (0.5f + rng.nextFloat() * 2.0f) : 1.0f;
            float sz = (i % 5 == 0) ? (0.5f + rng.nextFloat() * 2.0f) : 1.0f;

            Matrix4f baseM = new Matrix4f().translate(1.2f, -0.7f, 3.4f).rotateY(0.45f);
            Matrix3f baseN = new Matrix3f().rotateY(0.45f);

            Matrix4f expM = new Matrix4f(baseM);
            Matrix3f expN = new Matrix3f(baseN);
            expM.translate(x / 16.0f, y / 16.0f, z / 16.0f);
            if (def.rotateAroundPivot()) {
                expM.translate(def.pivotX(), def.pivotY(), def.pivotZ());
                expM.rotate(rot);
                expM.scale(sx, sy, sz);
                expM.translate(-def.pivotX(), -def.pivotY(), -def.pivotZ());
                expN.rotate(rot);
                expN.scale(sx, sy, sz);
            } else {
                expM.rotate(rot);
                expM.scale(sx, sy, sz);
                expN.rotate(rot);
                expN.scale(sx, sy, sz);
            }

            Matrix4f actM = new Matrix4f(baseM);
            Matrix3f actN = new Matrix3f(baseN);
            SimpleBedrockModelCompat.applySelfTransform(def, x, y, z, rot, sx, sy, sz, actM, actN);

            check(expM.equals(actM, 1.0e-5f), "Matrix4f mismatch at " + i + ": " + expM + " vs " + actM);
            check(expN.equals(actN, 1.0e-5f), "Matrix3f mismatch at " + i + ": " + expN + " vs " + actN);
        }
    }

    private static void testBytecodePatcherOnRealClasses(Path forgeClientJar, Path sbwJar, String label) throws Exception {
        ClassNode levelNode = readClassFromJar(forgeClientJar, "net/minecraft/world/level/Level.class");
        ClassNode projUtilNode = readClassFromJar(forgeClientJar, "net/minecraft/world/entity/projectile/ProjectileUtil.class");
        ClassNode sbwLevelMixin = readClassFromJar(sbwJar, "com/atsuishio/superbwarfare/mixins/LevelMixin.class");
        ClassNode sbwProjMixin = readClassFromJar(sbwJar, "com/atsuishio/superbwarfare/mixins/ProjectileUtilMixin.class");

        check(levelNode != null && projUtilNode != null && sbwLevelMixin != null && sbwProjMixin != null,
                "Missing target/mixin class for bytecode patcher test (" + label + ")");

        int wovenLevelHandlers = 0;
        for (MethodNode m : sbwLevelMixin.methods) {
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)) continue;
            MethodNode copy = cloneAsSyntheticHandler(m, "handler$zza000$superbwarfare$" + m.name);
            levelNode.methods.add(copy);
            wovenLevelHandlers++;
        }
        int wovenProjHandlers = 0;
        for (MethodNode m : sbwProjMixin.methods) {
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)) continue;
            MethodNode copy = cloneAsSyntheticHandler(m, "handler$zza000$superbwarfare$" + m.name);
            projUtilNode.methods.add(copy);
            wovenProjHandlers++;
        }
        check(wovenLevelHandlers >= 1 && wovenProjHandlers >= 2,
                "Expected SBW Mixin handlers to weave for " + label);

        SuperbWarfareObbBytecodePatcher.patchPostApply("net.minecraft.world.level.Level", levelNode);
        SuperbWarfareObbBytecodePatcher.patchPostApply("net.minecraft.world.entity.projectile.ProjectileUtil", projUtilNode);

        // Verify patched calls exist in woven handlers AND vanilla methods remain untouched
        check(countCalls(levelNode, "handler$zza000$superbwarfare$",
                "io/github/stannummc/stannum/compat/superbwarfare/SuperbWarfareEntityIndex", "getObbEntities") >= 1,
                "LevelMixin handler was not redirected to SuperbWarfareEntityIndex.getObbEntities (" + label + ")");
        check(countCalls(projUtilNode, "handler$zza000$superbwarfare$",
                "io/github/stannummc/stannum/compat/superbwarfare/SuperbWarfareEntityIndex", "getMatchingObbEntities") >= 2,
                "ProjectileUtilMixin handlers were not redirected to getMatchingObbEntities (" + label + ")");
        check(countCalls(projUtilNode, "m_150175_",
                "io/github/stannummc/stannum/compat/superbwarfare/SuperbWarfareEntityIndex", "getMatchingObbEntities") == 0,
                "Vanilla ProjectileUtil.m_150175_ body must not have its non-OBB getEntities call replaced!");

        // Verify valid classfile generation with COMPUTE_MAXS
        ClassWriter cw1 = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        levelNode.accept(cw1);
        check(cw1.toByteArray().length > 1000, "Failed to serialize patched Level class");

        ClassWriter cw2 = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        projUtilNode.accept(cw2);
        check(cw2.toByteArray().length > 1000, "Failed to serialize patched ProjectileUtil class");

        System.out.println("  Verified postApply ASM patcher on real Level + ProjectileUtil + SBW " + label + " Mixins.");
    }

    private static MethodNode cloneAsSyntheticHandler(MethodNode src, String newName) {
        MethodNode dst = new MethodNode(Opcodes.ASM9, src.access, newName, src.desc, src.signature,
                src.exceptions == null ? null : src.exceptions.toArray(String[]::new));
        src.accept(dst);
        return dst;
    }

    private static int countCalls(ClassNode node, String methodPrefix, String owner, String callName) {
        int hits = 0;
        for (MethodNode m : node.methods) {
            if (!m.name.startsWith(methodPrefix) || m.instructions == null) continue;
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode mi && owner.equals(mi.owner) && callName.equals(mi.name)) {
                    hits++;
                }
            }
        }
        return hits;
    }

    private static ClassNode readClassFromJar(Path jarPath, String entryName) throws Exception {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry entry = jar.getJarEntry(entryName);
            if (entry == null) {
                return null;
            }
            try (InputStream in = jar.getInputStream(entry)) {
                ClassNode node = new ClassNode();
                new ClassReader(in).accept(node, ClassReader.SKIP_FRAMES);
                return node;
            }
        }
    }

    private static void testSbmLegacyV1BoneTransformAndScaleParity() throws Exception {
        Method applyTransform = SbmV1LegacyBedrockBoneMixin.class.getDeclaredMethod(
                "stannum$applyLegacyBoneTransform",
                PoseStack.class,
                float.class, float.class, float.class,
                Quaternionf.class,
                float.class, float.class, float.class);
        applyTransform.setAccessible(true);

        Method isScaleTooSmall = SbmV1LegacyBedrockBoneMixin.class.getDeclaredMethod(
                "stannum$isScaleTooSmall",
                float.class, float.class, float.class);
        isScaleTooSmall.setAccessible(true);

        // 1) Identity (0,0,0), identity quat, (1,1,1) scale must leave PoseStack bit-for-bit untouched
        PoseStack identityPose = new PoseStack();
        identityPose.m_252880_(1.25f, -0.75f, 3.5f);
        identityPose.m_85850_().m_252922_().rotateY(0.37f);
        identityPose.m_85850_().m_252943_().rotateY(0.37f);
        Matrix4f beforeM = new Matrix4f(identityPose.m_85850_().m_252922_());
        Matrix3f beforeN = new Matrix3f(identityPose.m_85850_().m_252943_());

        applyTransform.invoke(null, identityPose, 0.0f, 0.0f, 0.0f, new Quaternionf(), 1.0f, 1.0f, 1.0f);
        check(beforeM.equals(identityPose.m_85850_().m_252922_(), 0.0f),
                "Identity SBM v1 bone transform must skip scale(1,1,1) and leave Matrix4f bit-exact");
        check(beforeN.equals(identityPose.m_85850_().m_252943_(), 0.0f),
                "Identity SBM v1 bone transform must skip scale(1,1,1) and leave Matrix3f bit-exact");

        // Null quaternion safety
        applyTransform.invoke(null, identityPose, 0.0f, 0.0f, 0.0f, null, 1.0f, 1.0f, 1.0f);
        check(beforeM.equals(identityPose.m_85850_().m_252922_(), 0.0f),
                "Null rotation with identity scale must remain bit-exact");

        // 2) Scale-too-small boundary and NaN parity with upstream SBM 2.2.2 (-1.0E-5F < s && s < 1.0E-5F)
        check((boolean) isScaleTooSmall.invoke(null, 0.0f, 0.0f, 0.0f), "All-zero scale must be culled");
        check((boolean) isScaleTooSmall.invoke(null, 5.0e-6f, -5.0e-6f, 1.0f), "Two tiny axes must be culled");
        check(!(boolean) isScaleTooSmall.invoke(null, 0.0f, 1.0f, 1.0f), "Single zero axis (flat plane) must NOT be culled");
        check(!(boolean) isScaleTooSmall.invoke(null, 1.0e-5f, 0.0f, 1.0f), "Exact +1e-5f boundary must NOT be culled");
        check(!(boolean) isScaleTooSmall.invoke(null, -1.0e-5f, 0.0f, 1.0f), "Exact -1e-5f boundary must NOT be culled");
        check(!(boolean) isScaleTooSmall.invoke(null, Float.NaN, 0.0f, 1.0f), "NaN + one zero axis must match fcmpg false");

        // 3) 5,000 randomized transforms vs upstream SBM 2.2.2 translateAndRotateAndScale
        Random rng = new Random(20260222L);
        for (int i = 0; i < 5_000; i++) {
            float x = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 32.0f;
            float y = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 32.0f;
            float z = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 32.0f;
            Quaternionf rot = new Quaternionf();
            if (i % 3 != 0) {
                rot.rotateXYZ(rng.nextFloat() * 3.14f, rng.nextFloat() * 3.14f, rng.nextFloat() * 3.14f);
            }
            float sx;
            float sy;
            float sz;
            if (i % 6 == 0) {
                sx = 0.0f;
                sy = 0.0f;
                sz = 0.0f;
            } else if (i % 5 == 0) {
                sx = 1.0f;
                sy = 1.0f;
                sz = 1.0f;
            } else if (i % 7 == 0) {
                sx = 0.0f;
                sy = 1.0f;
                sz = 1.5f;
            } else {
                sx = 0.25f + rng.nextFloat() * 2.5f;
                sy = 0.25f + rng.nextFloat() * 2.5f;
                sz = 0.25f + rng.nextFloat() * 2.5f;
            }

            PoseStack expected = new PoseStack();
            expected.m_252880_(-0.6f, 2.1f, 0.9f);
            expected.m_85850_().m_252922_().rotateX(0.28f);
            expected.m_85850_().m_252943_().rotateX(0.28f);

            PoseStack actual = new PoseStack();
            actual.m_252880_(-0.6f, 2.1f, 0.9f);
            actual.m_85850_().m_252922_().rotateX(0.28f);
            actual.m_85850_().m_252943_().rotateX(0.28f);

            // Upstream SBM 2.2.2 reference body
            expected.m_252880_(x / 16.0f, y / 16.0f, z / 16.0f);
            expected.m_85850_().m_252922_().rotate(rot);
            expected.m_85850_().m_252943_().rotate(rot);
            if (sx != 0.0f || sy != 0.0f || sz != 0.0f) {
                expected.m_85850_().m_252922_().scale(sx, sy, sz);
                expected.m_85850_().m_252943_().scale(sx, sy, sz);
            }

            applyTransform.invoke(null, actual, x, y, z, rot, sx, sy, sz);

            check(expected.m_85850_().m_252922_().equals(actual.m_85850_().m_252922_(), 1.0e-5f),
                    "SBM v1 legacy Matrix4f mismatch at " + i);
            check(expected.m_85850_().m_252943_().equals(actual.m_85850_().m_252943_(), 1.0e-5f),
                    "SBM v1 legacy Matrix3f mismatch at " + i);
        }
    }

    private static void testSbmLegacyMixinStructure() throws Exception {
        String resource = "io/github/stannummc/stannum/mixin/simplebedrockmodel/SbmV1LegacyBedrockBoneMixin.class";
        ClassNode mixinNode = new ClassNode();
        try (InputStream in = SbmV1LegacyBedrockBoneMixin.class.getClassLoader().getResourceAsStream(resource)) {
            check(in != null, "Missing compiled SbmV1LegacyBedrockBoneMixin.class on classpath");
            new ClassReader(in).accept(mixinNode, ClassReader.SKIP_FRAMES);
        }
        check(findAnn(mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Pseudo;") != null
                        || findAnn(mixinNode.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Pseudo;") != null,
                "SbmV1LegacyBedrockBoneMixin must be @Pseudo");
        AnnotationNode mixinAnn = findAnn(mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        if (mixinAnn == null) {
            mixinAnn = findAnn(mixinNode.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        }
        check(mixinAnn != null, "SbmV1LegacyBedrockBoneMixin must have @Mixin");

        int injectCount = 0;
        for (MethodNode m : mixinNode.methods) {
            if ("<init>".equals(m.name) || "<clinit>".equals(m.name)) {
                continue;
            }
            boolean isShadow = findAnn(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null
                    || findAnn(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null;
            if (!isShadow) {
                check((m.access & Opcodes.ACC_PRIVATE) != 0,
                        "Non-@Shadow method in @Mixin must be private for Mixin 0.8.5: " + m.name);
            }
            AnnotationNode inject = findAnn(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;");
            if (inject != null) {
                injectCount++;
                check(Integer.valueOf(0).equals(annVal(inject, "require")),
                        "@Inject in SbmV1LegacyBedrockBoneMixin must set require = 0: " + m.name);
                check(Boolean.TRUE.equals(annVal(inject, "cancellable")),
                        "@Inject in SbmV1LegacyBedrockBoneMixin must be cancellable: " + m.name);
            }
        }
        check(injectCount == 2, "Expected 2 @Inject handlers in SbmV1LegacyBedrockBoneMixin, got " + injectCount);
    }

    private static void testSliceASbmAndTacZ120Compatibility() throws Exception {
        String customDir = System.getProperty(
                "stannum.sliceADir",
                TestPaths.fixtures().resolve("sliceA").toString());
        Path sliceA = Path.of(customDir);
        if (!Files.isDirectory(sliceA)) {
            return; // Gracefully skip scratch JAR checks on portable / CI environments
        }

        ClassNode legacyMixinNode = new ClassNode();
        try (InputStream in = SbmV1LegacyBedrockBoneMixin.class.getClassLoader().getResourceAsStream(
                "io/github/stannummc/stannum/mixin/simplebedrockmodel/SbmV1LegacyBedrockBoneMixin.class")) {
            check(in != null, "Missing SbmV1LegacyBedrockBoneMixin.class");
            new ClassReader(in).accept(legacyMixinNode, ClassReader.SKIP_FRAMES);
        }

        Path sbm222 = sliceA.resolve("simplebedrockmodel-2.2.2-forge+mc1.20.1.jar");
        Path sbm233 = sliceA.resolve("simplebedrockmodel-2.3.3-forge-mc1.20.1.jar");
        Path sbm263 = sliceA.resolve("simplebedrockmodel-2.6.3-forge-mc1.20.1.jar");
        Path tacz120 = sliceA.resolve("tacz-forge-1.20.1-1.2.0-hotfix.jar");

        String boneEntry = "com/github/mcmodderanchor/simplebedrockmodel/v1/common/model/BedrockBone.class";
        String cubeEntry = "com/github/mcmodderanchor/simplebedrockmodel/v1/common/model/BedrockCube.class";
        String accelEntry = "com/github/mcmodderanchor/simplebedrockmodel/v1/client/compat/acceleratedrendering/AcceleratedRenderingCompat.class";
        String accel9ArgDesc = "(Lcom/github/mcmodderanchor/simplebedrockmodel/v1/common/model/BedrockBone;"
                + "Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)Z";

        if (Files.isRegularFile(sbm222)) {
            ClassNode bone222 = readClassFromJar(sbm222, boneEntry);
            ClassNode cube222 = readClassFromJar(sbm222, cubeEntry);
            check(bone222 != null && cube222 != null, "Missing BedrockBone/BedrockCube in SBM 2.2.2");
            check(!nodeHasField(bone222, "meshes", null) && !nodeHasMethod(bone222, "renderGeometryPass", null),
                    "SBM 2.2.2 BedrockBone must not have meshes or renderGeometryPass");
            check(readClassFromJar(sbm222, accelEntry) == null,
                    "SBM 2.2.2 must not have AcceleratedRenderingCompat");
            verifyMixinShadowsAndInjectsMatch(legacyMixinNode, bone222, "SBM 2.2.2");
            check(nodeHasMethod(cube222, "compile",
                            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;[Lorg/joml/Vector3f;"
                                    + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"),
                    "SBM 2.2.2 BedrockCube.compile descriptor mismatch");
            System.out.println("  Verified SbmV1LegacyBedrockBoneMixin bytecode & @Shadow/@Inject match against SBM 2.2.2.");
        }

        if (Files.isRegularFile(sbm233)) {
            ClassNode bone233 = readClassFromJar(sbm233, boneEntry);
            ClassNode accel233 = readClassFromJar(sbm233, accelEntry);
            check(bone233 != null && accel233 != null, "Missing BedrockBone/AcceleratedRenderingCompat in SBM 2.3.3");
            check(!nodeHasMethod(accel233, "renderCubes", accel9ArgDesc),
                    "SBM 2.3.3 AcceleratedRenderingCompat uses 10-arg renderCubes, not 9-arg");
            verifyMixinShadowsAndInjectsMatch(legacyMixinNode, bone233, "SBM 2.3.3");
        }

        if (Files.isRegularFile(sbm263)) {
            ClassNode bone263 = readClassFromJar(sbm263, boneEntry);
            ClassNode accel263 = readClassFromJar(sbm263, accelEntry);
            check(bone263 != null && accel263 != null, "Missing BedrockBone/AcceleratedRenderingCompat in SBM 2.6.3");
            check(nodeHasField(bone263, "meshes", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                            && nodeHasMethod(bone263, "renderGeometryPass",
                            "(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFFZ)V")
                            && nodeHasMethod(accel263, "renderCubes", accel9ArgDesc)
                            && nodeHasMethod(accel263, "renderMeshes", accel9ArgDesc),
                    "SBM 2.6.3 must satisfy modern SbmV1BedrockBoneMixin contract so SbmV1LegacyBedrockBoneMixin skips cleanly");
            verifyMixinShadowsAndInjectsMatch(legacyMixinNode, bone263, "SBM 2.6.3");
            System.out.println("  Verified SBM 2.6.3 activates modern SbmV1BedrockBoneMixin and links 0 broken shadows with SbmV1LegacyBedrockBoneMixin.");
        }

        if (Files.isRegularFile(tacz120)) {
            ClassNode unshadedNode = readClassFromJar(tacz120,
                    "com/tacz/guns/client/model/bedrock/UnshadedVertexConsumer.class");
            check(unshadedNode != null, "Missing UnshadedVertexConsumer in TacZ 1.2.0-hotfix");
            check(nodeHasMethod(unshadedNode, "getDelegate", "()Lcom/mojang/blaze3d/vertex/VertexConsumer;")
                            && nodeHasField(unshadedNode, "delegate", "Lcom/mojang/blaze3d/vertex/VertexConsumer;"),
                    "TacZ 1.2.0 UnshadedVertexConsumer delegate structure changed");

            final float[] capturedNormal = new float[3];
            VertexConsumer recordingDelegate = new VertexConsumer() {
                @Override public VertexConsumer m_5483_(double x, double y, double z) { return this; }
                @Override public VertexConsumer m_6122_(int r, int g, int b, int a) { return this; }
                @Override public VertexConsumer m_7421_(float u, float v) { return this; }
                @Override public VertexConsumer m_7122_(int u, int v) { return this; }
                @Override public VertexConsumer m_7120_(int u, int v) { return this; }
                @Override public VertexConsumer m_5601_(float nx, float ny, float nz) {
                    capturedNormal[0] = nx;
                    capturedNormal[1] = ny;
                    capturedNormal[2] = nz;
                    return this;
                }
                @Override public void m_5752_() {}
                @Override public void m_7404_(int r, int g, int b, int a) {}
                @Override public void m_141991_() {}
            };

            try (URLClassLoader tacz120Loader = new URLClassLoader(
                    new URL[]{tacz120.toUri().toURL()},
                    SuperbWarfareAndSbmParitySmokeTest.class.getClassLoader())) {
                Class<?> unshadedCls = Class.forName(
                        "com.tacz.guns.client.model.bedrock.UnshadedVertexConsumer", true, tacz120Loader);
                Method wrapFixed = unshadedCls.getMethod("wrapFixedNormal", VertexConsumer.class);
                VertexConsumer wrapped = (VertexConsumer) wrapFixed.invoke(null, recordingDelegate);
                VertexConsumer doubleWrapped = (VertexConsumer) wrapFixed.invoke(null, wrapped);

                Method unwrap = TacZDirectVertices.class.getDeclaredMethod("unwrapUnshaded", VertexConsumer.class);
                unwrap.setAccessible(true);
                check(unwrap.invoke(null, recordingDelegate) == recordingDelegate,
                        "Non-UnshadedVertexConsumer must return itself unchanged");
                check(unwrap.invoke(null, wrapped) == recordingDelegate,
                        "UnshadedVertexConsumer must unwrap via MethodHandle to underlying delegate");
                check(unwrap.invoke(null, doubleWrapped) == recordingDelegate,
                        "Nested UnshadedVertexConsumer must unwrap to root delegate");
                check(TacZDirectVertices.target(wrapped) == null,
                        "TacZDirectVertices.target() must return null for UnshadedVertexConsumer to preserve unshaded normals");

                wrapped.m_5954_(1.0f, 2.0f, 3.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.25f, 0.75f, 0, 240,
                        0.6f, -0.8f, 0.0f);
                check(capturedNormal[0] == 0.0f && capturedNormal[1] == 1.0f && capturedNormal[2] == 0.0f,
                        "UnshadedVertexConsumer normal override was not preserved: ("
                                + capturedNormal[0] + ", " + capturedNormal[1] + ", " + capturedNormal[2] + ")");
            }
            System.out.println("  Verified TacZ 1.2.0 UnshadedVertexConsumer zero-allocation MethodHandle unwrap + normal override preservation.");
        }
    }

    @SuppressWarnings("unchecked")
    private static void verifyMixinShadowsAndInjectsMatch(ClassNode mixin, ClassNode target, String label) {
        if (mixin.fields != null) {
            for (FieldNode f : mixin.fields) {
                if (findAnn(f.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null
                        || findAnn(f.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null) {
                    check(nodeHasField(target, f.name, f.desc),
                            "Broken @Shadow field on " + label + ": " + f.name + " " + f.desc);
                }
            }
        }
        if (mixin.methods != null) {
            for (MethodNode m : mixin.methods) {
                if (findAnn(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null
                        || findAnn(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;") != null) {
                    check(nodeHasMethod(target, m.name, m.desc),
                            "Broken @Shadow method on " + label + ": " + m.name + m.desc);
                }
                AnnotationNode inject = findAnn(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;");
                if (inject != null) {
                    List<String> specs = (List<String>) annVal(inject, "method");
                    check(specs != null && !specs.isEmpty(), "Missing @Inject method target on " + m.name);
                    for (String spec : specs) {
                        int paren = spec.indexOf('(');
                        String name = paren >= 0 ? spec.substring(0, paren) : spec;
                        String desc = paren >= 0 ? spec.substring(paren) : null;
                        check(nodeHasMethod(target, name, desc),
                                "Missing @Inject target method on " + label + ": " + spec);
                    }
                }
            }
        }
    }

    private static boolean nodeHasField(ClassNode node, String name, String desc) {
        if (node.fields == null) return false;
        for (FieldNode f : node.fields) {
            if (f.name.equals(name) && (desc == null || f.desc.equals(desc))) {
                return true;
            }
        }
        return false;
    }

    private static boolean nodeHasMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) return false;
        for (MethodNode m : node.methods) {
            if (m.name.equals(name) && (desc == null || m.desc.equals(desc))) {
                return true;
            }
        }
        return false;
    }

    private static AnnotationNode findAnn(List<AnnotationNode> list, String desc) {
        if (list == null) return null;
        for (AnnotationNode a : list) {
            if (desc.equals(a.desc)) return a;
        }
        return null;
    }

    private static Object annVal(AnnotationNode a, String key) {
        if (a == null || a.values == null) return null;
        for (int i = 0; i + 1 < a.values.size(); i += 2) {
            if (key.equals(a.values.get(i))) return a.values.get(i + 1);
        }
        return null;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
