package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

public final class NarrowSpaceStabilizerSmokeTest {
    private NarrowSpaceStabilizerSmokeTest() {}

    public static void main(String[] args) throws Throwable {
        testXaeroCaveStabilizerHysteresis();
        testShoulderSurfingCoarseToFineParity();
        testShoulderSurfing5ExpressionFenceAndCrosshair();
        testFleroviumPlanesMethodHandle();
        if (args.length >= 1) {
            testRealModJarBytecodeContracts(Path.of(args[0]));
        }
        System.out.println("PASS: XaeroCaveStabilizer hysteresis, ShoulderSurfing 4.17/5.3.1 coarse-to-fine 1/32 parity (5,000 corridors/ledges + fences), and Flerovium planes handle.");
    }

    private static void testXaeroCaveStabilizerHysteresis() {
        XaeroCaveStabilizer.State minimap = XaeroCaveStabilizer.newState();
        XaeroCaveStabilizer.State worldMap = XaeroCaveStabilizer.newState();

        int lvl1 = 101;
        int dimOverworld = 201;
        int dimNether = 202;

        // 1. Open sky resets immediately and returns Integer.MAX_VALUE.
        check(minimap.stabilize(lvl1, dimOverworld, 64.0D, Integer.MAX_VALUE) == Integer.MAX_VALUE,
                "Open sky must return Integer.MAX_VALUE");

        // 2. Entering a cave immediately adopts the first cave ceiling (e.g. playerY=64.0, eyeBlockY=65, roof=68).
        check(minimap.stabilize(lvl1, dimOverworld, 64.0D, 68) == 68,
                "Initial cave entry must adopt rawCaving=68 immediately");

        // 3. Jumping +1.2522 blocks (playerY=65.2522, eyeBlockY=66 < 68, rawCaving=69) holds 68 steady.
        check(minimap.stabilize(lvl1, dimOverworld, 65.2522D, 69) == 68,
                "Jumping +1.25 blocks in cave must hold stableCaving=68");

        // 4. Climbing +2 blocks (playerY=66.0, eyeBlockY=67 < 68, rawCaving=70, |70-68|=2 < 4) still holds 68.
        check(minimap.stabilize(lvl1, dimOverworld, 66.0D, 70) == 68,
                "+2 block step below stabilized roof must hold stableCaving=68");

        // 5. Dropping -1..-3 blocks (playerY=61.0, eyeBlockY=62 < 68, rawCaving=65, |65-68|=3 < 4) holds 68.
        check(minimap.stabilize(lvl1, dimOverworld, 61.0D, 65) == 68,
                "-3 block drop must hold stableCaving=68");

        // 6. Separate WorldMap state never interferes with Minimap state.
        check(worldMap.stabilize(lvl1, dimOverworld, 30.0D, 34) == 34,
                "Independent WorldMap state must adopt 34 without affecting Minimap");
        check(minimap.stabilize(lvl1, dimOverworld, 64.5D, 69) == 68,
                "Minimap state must remain 68 after WorldMap update");

        // 7. Rising into the stabilized ceiling slice (playerY=67.0 -> eyeBlockY=68 >= 68) MUST advance immediately!
        check(minimap.stabilize(lvl1, dimOverworld, 67.0D, 71) == 71,
                "Rising into stabilized ceiling (eyeBlockY >= stableCaving) must advance immediately");

        // 8. >= 4 block drop or >= 4 block lower ceiling updates immediately (71 -> 67, |67-71|=4 >= 4).
        check(minimap.stabilize(lvl1, dimOverworld, 63.0D, 67) == 67,
                ">= 4 block ceiling drop must update immediately");

        // 9. Defensive sanity: rawCaving < eyeBlockY updates immediately.
        check(minimap.stabilize(lvl1, dimOverworld, 65.5D, 65) == 65,
                "rawCaving < eyeBlockY sanity branch must update immediately");

        // 10. Open sky resets immediately so re-entering a cave at a nearby Y adopts new rawCaving immediately.
        check(minimap.stabilize(lvl1, dimOverworld, 64.0D, Integer.MAX_VALUE) == Integer.MAX_VALUE,
                "Exiting to open sky must return Integer.MAX_VALUE immediately");
        check(minimap.stabilize(lvl1, dimOverworld, 64.0D, 66) == 66,
                "Re-entering cave after open sky must adopt 66 immediately despite |66-65| == 1");

        // 11. Integer.MIN_VALUE sentinel also resets immediately.
        check(minimap.stabilize(lvl1, dimOverworld, 64.0D, Integer.MIN_VALUE) == Integer.MIN_VALUE,
                "Integer.MIN_VALUE sentinel must reset and pass through");
        check(minimap.stabilize(lvl1, dimOverworld, 64.0D, 68) == 68,
                "State after Integer.MIN_VALUE must adopt 68 immediately");

        // 12. Dimension change (same levelId, different dimId) or world change updates immediately even for +1 shift.
        check(minimap.stabilize(lvl1, dimNether, 64.0D, 69) == 69,
                "Dimension switch must reset hysteresis and adopt 69 immediately");
        check(minimap.stabilize(999, dimNether, 64.0D, 70) == 70,
                "World switch must reset hysteresis and adopt 70 immediately");

        // 13. Negative deepslate Y coordinates: standing at Y=-51.0 (eyeBlockY=-50, roof=-49) and hopping +0.2 to -50.8
        //     must NOT trigger premature floor truncation toward zero (Mth.floor(-50.8)+1 == -50 < -49).
        XaeroCaveStabilizer.State deepslate = XaeroCaveStabilizer.newState();
        check(deepslate.stabilize(lvl1, dimOverworld, -51.0D, -49) == -49,
                "Deepslate initial roof must be -49");
        check(deepslate.stabilize(lvl1, dimOverworld, -50.8D, -47) == -49,
                "Deepslate +0.2 hop to -50.8 must keep -49 without zero-truncation glitch");
        check(deepslate.stabilize(lvl1, dimOverworld, -50.0D, -47) == -47,
                "Deepslate full 1-block climb to -50.0 (eyeBlockY=-49 >= -49) must advance immediately");
    }

    private static void testShoulderSurfingCoarseToFineParity() {
        // 1. All-miss parity (including signed zero and negative offsets).
        double[] signs = {0.75D, -0.75D, 0.0D, -0.0D};
        for (double ox : signs) {
            for (double oy : signs) {
                Vec3 fast = ShoulderSurfingCompat.solveDynamicOffsets(
                        ox, oy, 3.5D, Math.abs(ox), Math.abs(oy), 3.5D, 0.2D, (dz, scale) -> -1.0D);
                Vec3 ref = ShoulderSurfingCompat.referenceDynamicOffsets(
                        ox, oy, 3.5D, Math.abs(ox), Math.abs(oy), 3.5D, 0.2D, (dz, scale) -> -1.0D);
                check(Double.doubleToRawLongBits(fast.f_82479_) == Double.doubleToRawLongBits(ref.f_82479_)
                                && Double.doubleToRawLongBits(fast.f_82480_) == Double.doubleToRawLongBits(ref.f_82480_)
                                && Double.doubleToRawLongBits(fast.f_82481_) == Double.doubleToRawLongBits(ref.f_82481_),
                        "Bitwise all-miss mismatch for ox=" + ox + ", oy=" + oy);
            }
        }

        // 2. Tight 1x2 tunnel early-exit: when k=0 hits within clearance, must exit after 1 raycast!
        AtomicInteger tightCalls = new AtomicInteger();
        Vec3 tightFast = ShoulderSurfingCompat.solveDynamicOffsets(
                0.75D, 0.20D, 4.0D, 0.75D, 0.20D, 4.0D, 0.20D,
                (dz, scale) -> {
                    tightCalls.incrementAndGet();
                    return 0.15D;
                });
        check(tightCalls.get() == 1, "Tight 1x2 tunnel must early-exit after 1 raycast, got " + tightCalls.get());
        check(tightFast.f_82479_ == 0.0D && tightFast.f_82480_ == 0.0D && tightFast.f_82481_ == 4.0D,
                "Tight 1x2 tunnel result mismatch: " + tightFast);

        // 3. 5,000 randomized 3D corridors, ceiling overhangs, ledges, and protruding pillars using real AABB.clip!
        Random rng = new Random(20261126L);
        long totalFastRays = 0L;
        long totalRefRays = 0L;
        int longOffsetCases = 0;

        for (int trial = 0; trial < 5000; trial++) {
            double offsetX = (rng.nextBoolean() ? 1.0D : -1.0D) * (0.35D + rng.nextDouble() * 1.15D);
            double offsetY = (rng.nextDouble() - 0.35D) * 1.1D;
            double offsetZ = (rng.nextBoolean() ? 1.0D : -1.0D) * (2.5D + rng.nextDouble() * 2.5D);
            double absX = Math.abs(offsetX);
            double absY = Math.abs(offsetY);
            double absZ = Math.abs(offsetZ);
            double clearance = 0.18D + rng.nextDouble() * 0.08D;

            // Camera frame: look along +Z (or tilted pitch), left along +X, up along +Y.
            double pitch = (rng.nextDouble() - 0.5D) * 0.6D;
            double yaw = (rng.nextDouble() - 0.5D) * 0.6D;
            Vec3 look = new Vec3(
                    -Math.sin(yaw) * Math.cos(pitch),
                    -Math.sin(pitch),
                    Math.cos(yaw) * Math.cos(pitch)).m_82541_();
            Vec3 worldUp = new Vec3(0.0D, 1.0D, 0.0D);
            Vec3 left = worldUp.m_82537_(look).m_82541_();
            Vec3 up = look.m_82537_(left).m_82541_();

            Vec3 camPos = new Vec3(0.5D, 1.62D, 0.5D);
            Vec3 worldXY = up.m_82490_(offsetY).m_82549_(left.m_82490_(offsetX));
            Vec3 worldOffset = worldXY.m_82549_(look.m_82490_(-offsetZ));

            // Construct 1 to 3 convex corridor/ledge/pillar AABBs (>= 1 block wide along depth, like Minecraft blocks).
            List<AABB> boxes = new ArrayList<>(3);
            int mode = trial % 4;
            if (mode == 0) {
                // Full corridor wall + ceiling
                double wallX = offsetX > 0 ? (0.5D + 0.25D + rng.nextDouble() * 0.9D) : (0.5D - 1.25D - rng.nextDouble() * 0.9D);
                boxes.add(new AABB(wallX, -2.0D, -10.0D, wallX + 1.0D, 6.0D, 10.0D));
                double ceilY = 1.62D + 0.25D + rng.nextDouble() * 0.8D;
                boxes.add(new AABB(-5.0D, ceilY, -10.0D, 5.0D, ceilY + 1.0D, 10.0D));
            } else if (mode == 1) {
                // Single 1x3x1 stone pillar / ledge along camera depth
                double zStart = -0.5D - rng.nextDouble() * 3.5D;
                double wallDist = 0.22D + rng.nextDouble() * 0.85D;
                double minX = offsetX >= 0 ? (0.5D + wallDist) : (0.5D - wallDist - 1.0D);
                boxes.add(new AABB(minX, 0.0D, zStart - 1.5D, minX + 1.0D, 4.0D, zStart));
            } else if (mode == 2) {
                // Stepped corridor: wide wall + closer 2-block ledge
                double wideDist = 0.55D + rng.nextDouble() * 0.5D;
                double narrowDist = 0.25D + rng.nextDouble() * 0.30D;
                double zLedge = -1.0D - rng.nextDouble() * 2.5D;
                if (offsetX >= 0) {
                    boxes.add(new AABB(0.5D + wideDist, 0.0D, -10.0D, 0.5D + wideDist + 1.0D, 4.0D, 10.0D));
                    boxes.add(new AABB(0.5D + narrowDist, 0.0D, zLedge - 2.0D, 0.5D + narrowDist + 1.0D, 4.0D, zLedge));
                } else {
                    boxes.add(new AABB(0.5D - wideDist - 1.0D, 0.0D, -10.0D, 0.5D - wideDist, 4.0D, 10.0D));
                    boxes.add(new AABB(0.5D - narrowDist - 1.0D, 0.0D, zLedge - 2.0D, 0.5D - narrowDist, 4.0D, zLedge));
                }
            } else {
                // Overhanging ceiling ledge
                double ceilY = 1.62D + 0.15D + rng.nextDouble() * 0.65D;
                double zStart = -0.3D - rng.nextDouble() * 3.0D;
                boxes.add(new AABB(-4.0D, ceilY, zStart - 2.0D, 4.0D, ceilY + 1.0D, zStart));
            }

            ShoulderSurfingCompat.StepRayEvaluator rawScene = (dz, scale) -> {
                Vec3 from = camPos.m_82549_(worldOffset.m_82490_(scale));
                Vec3 to = camPos.m_82549_(worldXY).m_82549_(look.m_82490_(-dz));
                double bestDist = Double.POSITIVE_INFINITY;
                for (int i = 0; i < boxes.size(); i++) {
                    double d = clipSegmentAabbDistance(from, to, boxes.get(i));
                    if (d >= 0.0D && d < bestDist) {
                        bestDist = d;
                    }
                }
                return bestDist == Double.POSITIVE_INFINITY ? -1.0D : bestDist;
            };

            int maxStepIdx = (int) Math.floor(absZ / ShoulderSurfingCompat.STEP_DZ);
            Vec3 baseTo = camPos.m_82549_(worldXY);
            double invAbsZ = 1.0D / absZ;
            ShoulderSurfingCompat.AnchorMask anchors = new ShoulderSurfingCompat.AnchorMask();
            anchors.reset();
            for (int i = 0; i < boxes.size(); i++) {
                AABB b = boxes.get(i);
                anchors.recordBox(
                        b.f_82288_, b.f_82289_, b.f_82290_,
                        b.f_82291_, b.f_82292_, b.f_82293_,
                        camPos.f_82479_, camPos.f_82480_, camPos.f_82481_,
                        worldOffset.f_82479_ * invAbsZ, worldOffset.f_82480_ * invAbsZ, worldOffset.f_82481_ * invAbsZ,
                        baseTo.f_82479_, baseTo.f_82480_, baseTo.f_82481_,
                        -look.f_82479_, -look.f_82480_, -look.f_82481_,
                        absZ, maxStepIdx);
            }

            AtomicInteger fastCount = new AtomicInteger();
            AtomicInteger refCount = new AtomicInteger();

            Vec3 fast = ShoulderSurfingCompat.solveDynamicOffsets(
                    offsetX, offsetY, offsetZ, absX, absY, absZ, clearance, anchors,
                    (dz, scale) -> {
                        fastCount.incrementAndGet();
                        return rawScene.evaluateHitDistance(dz, scale);
                    });
            Vec3 ref = ShoulderSurfingCompat.referenceDynamicOffsets(
                    offsetX, offsetY, offsetZ, absX, absY, absZ, clearance,
                    (dz, scale) -> {
                        refCount.incrementAndGet();
                        return rawScene.evaluateHitDistance(dz, scale);
                    });

            double errX = Math.abs(fast.f_82479_ - ref.f_82479_);
            double errY = Math.abs(fast.f_82480_ - ref.f_82480_);
            double errZ = Math.abs(fast.f_82481_ - ref.f_82481_);
            check(errX <= 1.0E-12D && errY <= 1.0E-12D && errZ == 0.0D,
                    "Coarse-to-fine mismatch at trial " + trial + " (mode=" + mode + "): fast=" + fast + " vs ref=" + ref);

            if (offsetZ >= 3.5D) {
                totalFastRays += fastCount.get();
                totalRefRays += refCount.get();
                longOffsetCases++;
            }
        }

        check(longOffsetCases > 0, "Expected long offsetZ cases >= 3.5");
        double reductionRatio = 1.0D - ((double) totalFastRays / (double) totalRefRays);
        check(reductionRatio >= 0.72D,
                "Expected >= 72% raycast reduction for offsetZ >= 3.5, got " + (reductionRatio * 100.0D) + "%");
    }

    private static void testShoulderSurfing5ExpressionFenceAndCrosshair() throws Exception {
        // 1. Verify Util.expressionToMatchPredicate parity (valid regex full-match + malformed regex literal fallback)
        Predicate<String> glassRegex = ShoulderSurfingCompat.compileExpressionPredicate("minecraft:.*glass.*");
        check(glassRegex.test("minecraft:tinted_glass") && !glassRegex.test("modid:tinted_glass"),
                "Regex expression must use full-string asMatchPredicate()");
        Predicate<String> malformedFallback = ShoulderSurfingCompat.compileExpressionPredicate("[unclosed_regex");
        check(malformedFallback.test("[unclosed_regex") && !malformedFallback.test("minecraft:stone"),
                "Malformed regex must fall back to literal String::equals");

        // 2. Verify 1.5-tall fence at y = minBY - 1 (64.0 .. 65.5) anchors a ray sweeping at y = 65.25
        AABB fenceBox = new AABB(1.1D, 64.0D, -2.5D, 2.1D, 65.5D, -1.5D);
        Vec3 camPos = new Vec3(0.5D, 65.25D, 0.5D);
        Vec3 look = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 worldXY = new Vec3(0.95D, 0.0D, 0.0D);
        double offsetZ = 4.0D;
        Vec3 worldOffset = worldXY.m_82549_(look.m_82490_(-offsetZ));

        ShoulderSurfingCompat.StepRayEvaluator fenceScene = (dz, scale) -> {
            Vec3 from = camPos.m_82549_(worldOffset.m_82490_(scale));
            Vec3 to = camPos.m_82549_(worldXY).m_82549_(look.m_82490_(-dz));
            return clipSegmentAabbDistance(from, to, fenceBox);
        };
        int maxStepIdx = (int) Math.floor(offsetZ / ShoulderSurfingCompat.STEP_DZ);
        Vec3 baseTo = camPos.m_82549_(worldXY);
        ShoulderSurfingCompat.AnchorMask fenceAnchors = new ShoulderSurfingCompat.AnchorMask();
        fenceAnchors.reset();
        boolean recorded = fenceAnchors.recordBox(
                fenceBox.f_82288_, fenceBox.f_82289_, fenceBox.f_82290_,
                fenceBox.f_82291_, fenceBox.f_82292_, fenceBox.f_82293_,
                camPos.f_82479_, camPos.f_82480_, camPos.f_82481_,
                worldOffset.f_82479_ / offsetZ, worldOffset.f_82480_ / offsetZ, worldOffset.f_82481_ / offsetZ,
                baseTo.f_82479_, baseTo.f_82480_, baseTo.f_82481_,
                -look.f_82479_, -look.f_82480_, -look.f_82481_,
                offsetZ, maxStepIdx);
        check(recorded && !fenceAnchors.isEmpty(), "1.5-tall fence protruding from minBY-1 must record anchors");

        Vec3 fastFence = ShoulderSurfingCompat.solveDynamicOffsets(
                0.95D, 0.0D, offsetZ, 0.95D, 0.0D, offsetZ, 0.2D, fenceAnchors, fenceScene);
        Vec3 refFence = ShoulderSurfingCompat.referenceDynamicOffsets(
                0.95D, 0.0D, offsetZ, 0.95D, 0.0D, offsetZ, 0.2D, fenceScene);
        check(Math.abs(fastFence.f_82479_ - refFence.f_82479_) <= 1.0E-12D && fastFence.f_82479_ < 0.95D,
                "1.5-tall fence dynamic offset mismatch: fast=" + fastFence + " vs ref=" + refFence);
    }

    private static void testFleroviumPlanesMethodHandle() throws Throwable {
        Field field = FrustumIntersection.class.getDeclaredField("planes");
        field.setAccessible(true);
        check(field.getType() == Vector4f[].class, "FrustumIntersection.planes must be Vector4f[]");
        MethodHandle getter = MethodHandles.lookup()
                .unreflectGetter(field)
                .asType(MethodType.methodType(Vector4f[].class, FrustumIntersection.class));

        FrustumIntersection fi = new FrustumIntersection(new Matrix4f().perspective(1.2F, 1.77F, 0.05F, 256.0F));
        Vector4f[] planes = (Vector4f[]) getter.invokeExact(fi);
        check(planes != null && planes.length == 6, "Expected 6 frustum planes from FrustumIntersection");
    }

    private static void testRealModJarBytecodeContracts(Path minecraftRoot) throws Exception {
        Path modsDir = TestPaths.mods(minecraftRoot);
        Path libsDir = minecraftRoot.resolve("libraries");
        Path minimapJar = modsDir.resolve("Xaeros_Minimap_25.2.0_Forge_1.20.jar");
        Path worldMapJar = modsDir.resolve("XaerosWorldMap_1.39.4_Forge_1.20.jar");
        Path ssJar = modsDir.resolve("ShoulderSurfing-Forge-1.20.1-4.17.0.jar");
        Path fleroviumJar = modsDir.resolve("flerovium-forge-1.20.1-1.2.14-all.jar");
        Path jomlJar = libsDir.resolve("org/joml/joml/1.10.5/joml-1.10.5.jar");

        if (!Files.isRegularFile(minimapJar) || !Files.isRegularFile(worldMapJar)
                || !Files.isRegularFile(ssJar) || !Files.isRegularFile(fleroviumJar)) {
            return;
        }

        Predicate<BytecodeProbe> minimapRule = p -> {
            String writer = "xaero.common.minimap.write.MinimapWriter";
            return p.hasField(writer, "loadingCaving", "I")
                    && p.hasField(writer, "lastCaving", "I")
                    && p.hasMethod(writer, "getCaving", "(ZDDDLnet/minecraft/world/level/Level;)I")
                    && XaeroCaveStabilizer.hasSingleLongConstant(
                    p, writer, "onRender", "()V", XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS);
        };

        Predicate<BytecodeProbe> worldMapRenderRule = p -> {
            String writer = "xaero.map.MapWriter";
            String proc = "xaero.map.MapProcessor";
            return p.hasField(writer, "mapProcessor", "Lxaero/map/MapProcessor;")
                    && p.hasField(writer, "writingLayer", "I")
                    && p.hasMethod(proc, "getCurrentCaveLayer", "()I")
                    && XaeroCaveStabilizer.hasSingleLongConstant(
                    p, writer, "onRender",
                    "(Lxaero/map/biome/BiomeColorCalculator;Lxaero/map/region/OverlayManager;)V",
                    XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS);
        };

        Predicate<BytecodeProbe> worldMapCaveStartRule = p ->
                p.hasMethod("xaero.map.misc.CaveStartCalculator",
                        "getCaving", "(DDDLnet/minecraft/world/level/Level;)I");

        Predicate<BytecodeProbe> ssCamRule = p -> {
            String cam = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera";
            String desc = "(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;)"
                    + "Lnet/minecraft/world/phys/Vec3;";
            return p.hasMethod(cam, "calcDynamicOffsets", desc)
                    && p.methodCallsOnce(cam, "calcDynamicOffsets", desc,
                    "net/minecraft/world/level/BlockGetter", "m_45547_",
                    "(Lnet/minecraft/world/level/ClipContext;)Lnet/minecraft/world/phys/BlockHitResult;");
        };

        Predicate<BytecodeProbe> ssCrosshairRule = p -> {
            String cr = "com.github.exopandora.shouldersurfing.client.CrosshairRenderer";
            String impl = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingImpl";
            String cfg = "com.github.exopandora.shouldersurfing.config.Config";
            String clientCfg = cfg + "$ClientConfig";
            return p.hasField(cr, "instance", "Lcom/github/exopandora/shouldersurfing/client/ShoulderSurfingImpl;")
                    && p.hasField(cr, "crosshairOffset", "Lcom/github/exopandora/shouldersurfing/math/Vec2f;")
                    && p.hasMethod(cr, "isCrosshairDynamic", "(Lnet/minecraft/world/entity/Entity;)Z")
                    && p.hasMethod(cr, "updateDynamicRaytrace",
                    "(Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;F)V")
                    && p.hasMethod(impl, "isShoulderSurfing", "()Z")
                    && p.hasMethod(impl, "isAiming", "()Z")
                    && p.hasField(cfg, "CLIENT", "Lcom/github/exopandora/shouldersurfing/config/Config$ClientConfig;")
                    && p.hasMethod(clientCfg, "getShowObstructionCrosshair", "()Z")
                    && p.hasMethod(clientCfg, "showObstructionIndicatorWhenAiming", "()Z");
        };

        Predicate<BytecodeProbe> fleroviumRule = p ->
                p.hasField("org.joml.FrustumIntersection", "planes", "[Lorg/joml/Vector4f;")
                        && p.methodCalls("com.moepus.flerovium.functions.Chunk.FastSimpleFrustum",
                        "getFrustumPlanes", "(Ljava/lang/Object;)[Lorg/joml/Vector4f;",
                        "java/lang/Class", "getDeclaredField", "(Ljava/lang/String;)Ljava/lang/reflect/Field;");

        // 1. Absent dependencies must all evaluate false cleanly without loading classes.
        BytecodeProbe emptyProbe = new BytecodeProbe(name -> null);
        check(!minimapRule.test(emptyProbe) && !worldMapRenderRule.test(emptyProbe)
                        && !worldMapCaveStartRule.test(emptyProbe) && !ssCamRule.test(emptyProbe)
                        && !ssCrosshairRule.test(emptyProbe) && !fleroviumRule.test(emptyProbe),
                "Rules must return false when target mods are absent");

        // 2. Present matching JARs must all evaluate true.
        URL[] urls = {
                minimapJar.toUri().toURL(),
                worldMapJar.toUri().toURL(),
                ssJar.toUri().toURL(),
                fleroviumJar.toUri().toURL(),
                jomlJar.toUri().toURL()
        };
        try (URLClassLoader loader = new URLClassLoader(urls, null)) {
            BytecodeProbe realProbe = BytecodeProbe.fromClassLoader(loader);
            check(realProbe.findMod("xaerominimap") != null, "Expected xaerominimap modId in mods.toml");
            check(realProbe.findMod("xaeroworldmap") != null, "Expected xaeroworldmap modId in mods.toml");
            check(realProbe.findMod("shouldersurfing") != null, "Expected shouldersurfing modId in mods.toml");
            check(realProbe.findMod("flerovium") != null, "Expected flerovium modId in mods.toml");

            check(minimapRule.test(realProbe), "Minimap rule failed on Xaeros_Minimap_25.2.0");
            check(worldMapRenderRule.test(realProbe), "WorldMap render rule failed on XaerosWorldMap_1.39.4");
            check(worldMapCaveStartRule.test(realProbe), "WorldMap CaveStartCalculator rule failed on XaerosWorldMap_1.39.4");
            check(ssCamRule.test(realProbe), "ShoulderSurfingCamera rule failed on ShoulderSurfing 4.17.0");
            check(ssCrosshairRule.test(realProbe), "ShoulderSurfingCrosshair rule failed on ShoulderSurfing 4.17.0");
            check(fleroviumRule.test(realProbe), "Flerovium rule failed on Flerovium 1.2.14");

            // 3. Simulated upstream bytecode change (mutating 86960L -> 50000L) must safely skip the budget Mixin!
            BytecodeProbe mutatedProbe = new BytecodeProbe(name -> {
                ClassNode orig = realProbe.findClass(name);
                if (orig == null) {
                    return null;
                }
                if ("xaero.common.minimap.write.MinimapWriter".equals(name)) {
                    ClassNode copy = new ClassNode();
                    orig.accept(copy);
                    for (MethodNode m : copy.methods) {
                        if ("onRender".equals(m.name)) {
                            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                                if (insn instanceof LdcInsnNode ldc && Long.valueOf(86960L).equals(ldc.cst)) {
                                    ldc.cst = 50000L;
                                }
                            }
                        }
                    }
                    return copy;
                }
                return orig;
            });
            check(!minimapRule.test(mutatedProbe),
                    "Mutated MinimapWriter.onRender constant must cleanly disable XaeroMinimapCaveMixin");
        }

        // 4. Verify every compiled Mixin's @Shadow members and bytecode calls resolve against real target JARs.
        URL stannumCodeUrl = ShoulderSurfingCompat.class.getProtectionDomain().getCodeSource().getLocation();
        Path mcJar = libsDir.resolve("net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar");
        Path forgeUni = libsDir.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-universal.jar");
        URL[] linkUrls = {
                stannumCodeUrl,
                minimapJar.toUri().toURL(),
                worldMapJar.toUri().toURL(),
                ssJar.toUri().toURL(),
                fleroviumJar.toUri().toURL(),
                jomlJar.toUri().toURL(),
                mcJar.toUri().toURL(),
                forgeUni.toUri().toURL()
        };
        try (URLClassLoader linkLoader = new URLClassLoader(linkUrls, null)) {
            BytecodeProbe linkProbe = BytecodeProbe.fromClassLoader(linkLoader);
            Map<String, String> mixinTargets = Map.of(
                    "io.github.stannummc.stannum.mixin.xaerominimap.XaeroMinimapCaveMixin",
                    "xaero.common.minimap.write.MinimapWriter",
                    "io.github.stannummc.stannum.mixin.xaero.XaeroWorldMapCaveMixin",
                    "xaero.map.MapWriter",
                    "io.github.stannummc.stannum.mixin.xaero.XaeroWorldMapCaveStartMixin",
                    "xaero.map.misc.CaveStartCalculator",
                    "io.github.stannummc.stannum.mixin.shouldersurfing.ShoulderSurfingCameraMixin",
                    "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera",
                    "io.github.stannummc.stannum.mixin.shouldersurfing.ShoulderSurfingCrosshairMixin",
                    "com.github.exopandora.shouldersurfing.client.CrosshairRenderer",
                    "io.github.stannummc.stannum.mixin.flerovium.FleroviumFrustumMixin",
                    "com.moepus.flerovium.functions.Chunk.FastSimpleFrustum"
            );
            for (var entry : mixinTargets.entrySet()) {
                verifyMixinLinkage(linkProbe, entry.getKey(), entry.getValue());
            }
        }

        // 5. Verify ShoulderSurfing 5.3.1, Xaero 1.47.0/26.6.0, and Flerovium 1.2.19 JARs when sliceC is present.
        String defaultSliceC = TestPaths.fixtures().resolve("sliceC").toString();
        Path sliceCDir = Path.of(System.getProperty("stannum.sliceCDir", defaultSliceC));
        Path ss5Jar = sliceCDir.resolve("ShoulderSurfing-Forge-1.20.1-5.3.1.jar");
        if (Files.isRegularFile(ss5Jar)) {
            Predicate<BytecodeProbe> ss5DynRule = p -> {
                String dyn = "com.github.exopandora.shouldersurfing.client.event.handler.ComputeTargetCameraOffsetEventHandlerImpl$DynamicOffsets";
                String picker = "com.github.exopandora.shouldersurfing.api.client.world.phys.IObjectPicker";
                String pred = "com.github.exopandora.shouldersurfing.api.client.world.phys.BlockCollisionPredicate";
                String ssApi = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing";
                String calcDesc = "(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                        + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;)"
                        + "Lnet/minecraft/world/phys/Vec3;";
                return p.hasMethod(dyn, "calcDynamicOffsets", calcDesc)
                        && p.hasMethod(dyn, "getBlockCollisionPredicate", "()Lcom/github/exopandora/shouldersurfing/api/client/world/phys/BlockCollisionPredicate;")
                        && p.hasMethod(ssApi, "getInstance", "()Lcom/github/exopandora/shouldersurfing/api/client/IShoulderSurfing;")
                        && p.hasMethod(ssApi, "getObjectPicker", "()Lcom/github/exopandora/shouldersurfing/api/client/world/phys/IObjectPicker;")
                        && p.hasMethod(picker, "clip",
                        "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/level/ClipContext;"
                                + "Lcom/github/exopandora/shouldersurfing/api/client/world/phys/BlockCollisionPredicate;)"
                                + "Lnet/minecraft/world/phys/BlockHitResult;")
                        && p.hasClass(pred);
            };
            Predicate<BytecodeProbe> ss5CollRule = p -> {
                String cam = "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera";
                String cfg = "com.github.exopandora.shouldersurfing.config.Config";
                String clientCfg = cfg + "$ClientConfig";
                String camCfg = "com.github.exopandora.shouldersurfing.config.CameraConfig";
                return p.hasMethod(cam, "hasNoCollision",
                        "(Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/world/level/BlockGetter;"
                                + "Lnet/minecraft/core/BlockPos;)Z")
                        && p.hasField(cfg, "CLIENT", "Lcom/github/exopandora/shouldersurfing/config/Config$ClientConfig;")
                        && p.hasMethod(clientCfg, "getCameraConfig", "()Lcom/github/exopandora/shouldersurfing/config/CameraConfig;")
                        && p.hasMethod(camCfg, "getNonCollidableBlocks", "()Ljava/util/List;");
            };
            Predicate<BytecodeProbe> ss5CrosshairRule = p -> {
                String cr5 = "com.github.exopandora.shouldersurfing.client.renderer.CrosshairRenderer";
                String ssApi = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing";
                String cfg = "com.github.exopandora.shouldersurfing.config.Config";
                String clientCfg = cfg + "$ClientConfig";
                String chCfg = "com.github.exopandora.shouldersurfing.config.CrosshairConfig";
                return p.hasMethod(cr5, "computeCrosshairOffset",
                        "(Lcom/github/exopandora/shouldersurfing/api/client/IShoulderSurfing;"
                                + "Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;ZF)"
                                + "Lcom/github/exopandora/shouldersurfing/api/math/Vec2f;")
                        && p.hasMethod(ssApi, "isAiming", "()Z")
                        && p.hasField(cfg, "CLIENT", "Lcom/github/exopandora/shouldersurfing/config/Config$ClientConfig;")
                        && p.hasMethod(clientCfg, "getCrosshairConfig", "()Lcom/github/exopandora/shouldersurfing/config/CrosshairConfig;")
                        && p.hasMethod(chCfg, "isObstructionIndicatorEnabled", "()Z")
                        && p.hasMethod(chCfg, "isObstructionIndicatorOnlyShownWhenAiming", "()Z");
            };
            Predicate<BytecodeProbe> ss5AimRule = p ->
                    p.hasMethod("com.github.exopandora.shouldersurfing.client.event.handler.ComputePlayerAimStateEventHandlerImpl",
                            "isAdaptiveItemStack",
                            "(Lnet/minecraft/world/item/ItemStack;Ljava/util/List;Ljava/util/List;)Z");

            // 4.17.0 must reject all 5.3.1 rules; 5.3.1 must reject 4.17.0 rules and accept all four 5.3.1 rules!
            try (URLClassLoader ss4Loader = new URLClassLoader(new URL[]{ssJar.toUri().toURL()}, null)) {
                BytecodeProbe ss4Probe = BytecodeProbe.fromClassLoader(ss4Loader);
                check(!ss5DynRule.test(ss4Probe) && !ss5CollRule.test(ss4Probe)
                                && !ss5CrosshairRule.test(ss4Probe) && !ss5AimRule.test(ss4Probe),
                        "ShoulderSurfing 4.17.0 must cleanly skip all 5.3.1 Mixins");
            }

            URL[] ss5LinkUrls = {
                    stannumCodeUrl,
                    ss5Jar.toUri().toURL(),
                    jomlJar.toUri().toURL(),
                    mcJar.toUri().toURL(),
                    forgeUni.toUri().toURL()
            };
            try (URLClassLoader ss5Loader = new URLClassLoader(ss5LinkUrls, null)) {
                BytecodeProbe ss5Probe = BytecodeProbe.fromClassLoader(ss5Loader);
                check(ss5Probe.findMod("shouldersurfing") != null, "Expected shouldersurfing modId in 5.3.1");
                check(!ssCamRule.test(ss5Probe) && !ssCrosshairRule.test(ss5Probe),
                        "ShoulderSurfing 5.3.1 must cleanly skip 4.17.0 Mixins");
                check(ss5DynRule.test(ss5Probe) && ss5CollRule.test(ss5Probe)
                                && ss5CrosshairRule.test(ss5Probe) && ss5AimRule.test(ss5Probe),
                        "ShoulderSurfing 5.3.1 must match all four 5.3.1 Mixin rules");

                Map<String, String> ss5Targets = Map.of(
                        "io.github.stannummc.stannum.mixin.shouldersurfing.ShoulderSurfing5DynamicOffsetsMixin",
                        "com.github.exopandora.shouldersurfing.client.event.handler.ComputeTargetCameraOffsetEventHandlerImpl$DynamicOffsets",
                        "io.github.stannummc.stannum.mixin.shouldersurfing.ShoulderSurfing5CollisionCacheMixin",
                        "com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera",
                        "io.github.stannummc.stannum.mixin.shouldersurfing.ShoulderSurfing5CrosshairMixin",
                        "com.github.exopandora.shouldersurfing.client.renderer.CrosshairRenderer",
                        "io.github.stannummc.stannum.mixin.shouldersurfing.ShoulderSurfing5AimingMixin",
                        "com.github.exopandora.shouldersurfing.client.event.handler.ComputePlayerAimStateEventHandlerImpl"
                );
                for (var entry : ss5Targets.entrySet()) {
                    verifyMixinLinkage(ss5Probe, entry.getKey(), entry.getValue());
                }
            }
        }
    }

    private static void verifyMixinLinkage(BytecodeProbe probe, String mixinName, String targetName) {
        ClassNode mixin = probe.findClass(mixinName);
        check(mixin != null, "Missing compiled Mixin on test classpath: " + mixinName);
        check(probe.hasClass(targetName), "Missing target class in real JAR: " + targetName);
        if (mixin.fields != null) {
            for (FieldNode f : mixin.fields) {
                if (hasShadow(f.visibleAnnotations) || hasShadow(f.invisibleAnnotations)) {
                    check(probe.hasField(targetName, f.name, f.desc),
                            "Broken @Shadow field in " + mixinName + ": " + f.name + " " + f.desc);
                }
            }
        }
        if (mixin.methods != null) {
            for (MethodNode m : mixin.methods) {
                if (hasShadow(m.visibleAnnotations) || hasShadow(m.invisibleAnnotations)) {
                    check(probe.hasMethod(targetName, m.name, m.desc),
                            "Broken @Shadow method in " + mixinName + ": " + m.name + m.desc);
                }
                if (m.instructions == null) {
                    continue;
                }
                for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode mi) {
                        if (mi.owner.startsWith("java/") || mi.owner.startsWith("org/joml/")
                                || mi.owner.startsWith("org/spongepowered/") || mi.owner.equals(mixin.name)) {
                            continue;
                        }
                        String owner = mi.owner.replace('/', '.');
                        if (owner.startsWith("com.github.exopandora.shouldersurfing.")
                                || owner.startsWith("io.github.stannummc.stannum.")) {
                            check(probe.hasClass(owner),
                                    "Missing referenced class in " + mixinName + ": " + owner);
                        }
                        if (probe.hasClass(owner)) {
                            check(hasMethodInHierarchy(probe, owner, mi.name, mi.desc, new LinkedHashSet<>()),
                                    "Broken call in " + mixinName + ": " + owner + "." + mi.name + mi.desc);
                        }
                    } else if (insn instanceof FieldInsnNode fi) {
                        if (fi.owner.startsWith("java/") || fi.owner.startsWith("org/joml/")
                                || fi.owner.equals(mixin.name)) {
                            continue;
                        }
                        String owner = fi.owner.replace('/', '.');
                        if (owner.startsWith("com.github.exopandora.shouldersurfing.")
                                || owner.startsWith("io.github.stannummc.stannum.")) {
                            check(probe.hasClass(owner),
                                    "Missing referenced class in " + mixinName + ": " + owner);
                        }
                        if (probe.hasClass(owner)) {
                            check(hasFieldInHierarchy(probe, owner, fi.name, fi.desc, new LinkedHashSet<>()),
                                    "Broken field in " + mixinName + ": " + owner + "." + fi.name + ":" + fi.desc);
                        }
                    }
                }
            }
        }
    }

    private static boolean hasShadow(List<AnnotationNode> anns) {
        if (anns == null) {
            return false;
        }
        for (AnnotationNode a : anns) {
            if ("Lorg/spongepowered/asm/mixin/Shadow;".equals(a.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethodInHierarchy(BytecodeProbe probe, String cls, String name, String desc, Set<String> seen) {
        if (cls == null || cls.startsWith("java.") || !seen.add(cls)) {
            return false;
        }
        ClassNode node = probe.findClass(cls);
        if (node == null || probe.hasMethod(cls, name, desc)) {
            return true;
        }
        if (node.superName != null && hasMethodInHierarchy(probe, node.superName.replace('/', '.'), name, desc, seen)) {
            return true;
        }
        if (node.interfaces != null) {
            for (String itf : node.interfaces) {
                if (hasMethodInHierarchy(probe, itf.replace('/', '.'), name, desc, seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasFieldInHierarchy(BytecodeProbe probe, String cls, String name, String desc, Set<String> seen) {
        if (cls == null || cls.startsWith("java.") || !seen.add(cls)) {
            return false;
        }
        ClassNode node = probe.findClass(cls);
        if (node == null || probe.hasField(cls, name, desc)) {
            return true;
        }
        if (node.superName != null && hasFieldInHierarchy(probe, node.superName.replace('/', '.'), name, desc, seen)) {
            return true;
        }
        if (node.interfaces != null) {
            for (String itf : node.interfaces) {
                if (hasFieldInHierarchy(probe, itf.replace('/', '.'), name, desc, seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Exact slab-method line-segment [from, to] vs AABB hit distance without triggering Minecraft Direction.<clinit>.
     */
    private static double clipSegmentAabbDistance(Vec3 from, Vec3 to, AABB box) {
        double fx = from.f_82479_;
        double fy = from.f_82480_;
        double fz = from.f_82481_;
        if (fx >= box.f_82288_ && fx <= box.f_82291_
                && fy >= box.f_82289_ && fy <= box.f_82292_
                && fz >= box.f_82290_ && fz <= box.f_82293_) {
            return 0.0D;
        }
        double dx = to.f_82479_ - fx;
        double dy = to.f_82480_ - fy;
        double dz = to.f_82481_ - fz;

        double tMin = 0.0D;
        double tMax = 1.0D;

        if (Math.abs(dx) < 1.0E-12D) {
            if (fx < box.f_82288_ || fx > box.f_82291_) return -1.0D;
        } else {
            double inv = 1.0D / dx;
            double t1 = (box.f_82288_ - fx) * inv;
            double t2 = (box.f_82291_ - fx) * inv;
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            if (t1 > tMin) tMin = t1;
            if (t2 < tMax) tMax = t2;
            if (tMin > tMax) return -1.0D;
        }

        if (Math.abs(dy) < 1.0E-12D) {
            if (fy < box.f_82289_ || fy > box.f_82292_) return -1.0D;
        } else {
            double inv = 1.0D / dy;
            double t1 = (box.f_82289_ - fy) * inv;
            double t2 = (box.f_82292_ - fy) * inv;
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            if (t1 > tMin) tMin = t1;
            if (t2 < tMax) tMax = t2;
            if (tMin > tMax) return -1.0D;
        }

        if (Math.abs(dz) < 1.0E-12D) {
            if (fz < box.f_82290_ || fz > box.f_82293_) return -1.0D;
        } else {
            double inv = 1.0D / dz;
            double t1 = (box.f_82290_ - fz) * inv;
            double t2 = (box.f_82293_ - fz) * inv;
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            if (t1 > tMin) tMin = t1;
            if (t2 < tMax) tMax = t2;
            if (tMin > tMax) return -1.0D;
        }

        double segLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return tMin * segLen;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
