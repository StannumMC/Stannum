package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.TestPaths;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.mixin.vanilla.VertexMultiConsumerDoubleAccess;
import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public final class CataclysmAndLionfishSmokeTest {
    private static final double[][] UPSTREAM_LIONFISH_FLUID_OFFSETS = {
            {0.5D, 0.0D, 0.5D},
            {0.5D, 0.0D, 0.0D},
            {0.5D, -1.0D, 0.0D},
            {0.5D, 0.0D, -0.5D},
            {0.0D, 0.0D, 0.5D},
            {0.0D, 0.0D, 0.0D},
            {0.0D, -1.0D, 0.0D},
            {0.0D, 0.0D, -0.5D},
            {-0.5D, 0.0D, 0.5D},
            {-0.5D, 0.0D, 0.0D},
            {-0.5D, -1.0D, 0.0D},
            {-0.5D, 0.0D, -0.5D}
    };

    public static void main(String[] args) throws Exception {
        List<PoseStack.Pose> poses = createTestPoses();
        int dualVertices = verifyDualStreamPackedGeometry(poses);
        verifyBufferBuilderPositionTexDetection(poses);
        verifyUniqueFluidCoordinateEquivalence();
        verifyCataclysmParticleAndSoundBudgets();
        verifyScreenShakeLevelIndexCleanup();
        verifySyntheticDualVersionBridges();

        Path explicitSliceB = args.length >= 1 && !args[0].isEmpty() ? Path.of(args[0]) : null;
        int realJar309Vertices = verifyRealLionfishAndCataclysm309JarsIfPresent(poses);
        int realJar331Vertices = verifyRealLionfish30AndCataclysm331JarsIfPresent(poses, explicitSliceB);

        System.out.println("PASS: Cataclysm 3.09/3.31 & LionfishAPI 2.4/3.0 parity verified (dualVertices="
                + dualVertices + ", realJar309Vertices=" + realJar309Vertices
                + ", realJar331Vertices=" + realJar331Vertices + ").");
    }

    private static List<PoseStack.Pose> createTestPoses() throws Exception {
        Constructor<PoseStack.Pose> ctor = PoseStack.Pose.class.getDeclaredConstructor(Matrix4f.class, Matrix3f.class);
        ctor.setAccessible(true);
        return List.of(
                ctor.newInstance(new Matrix4f(), new Matrix3f()),
                ctor.newInstance(
                        new Matrix4f().translation(0.5f, 0.5f, 0.5f).rotateXYZ(0.41f, -0.93f, 0.77f).scale(1.0f, -1.0f, -1.0f),
                        new Matrix3f().rotationXYZ(0.41f, -0.93f, 0.77f).scale(1.0f, -1.0f, -1.0f)),
                ctor.newInstance(
                        new Matrix4f().translation(-2.4f, 3.1f, 7.2f).scale(1.35f, 0.85f, 1.15f),
                        new Matrix3f().rotationY(1.28f)));
    }

    private static int verifyDualStreamPackedGeometry(List<PoseStack.Pose> poses) {
        Random rng = new Random(0x564F4944L);
        ObjectArrayList<TestHolderCube> cubes = new ObjectArrayList<>();
        for (int i = 0; i < 12; i++) {
            boolean mirror = (i & 1) == 1;
            float[] packed = PackedCitadelGeometry.pack(
                    rng.nextInt(64), rng.nextInt(64),
                    (rng.nextFloat() - 0.5f) * 16.0f,
                    (rng.nextFloat() - 0.5f) * 16.0f,
                    (rng.nextFloat() - 0.5f) * 16.0f,
                    1.0f + rng.nextInt(8),
                    1.0f + rng.nextInt(8),
                    1.0f + rng.nextInt(8),
                    0.0f, 0.0f, 0.0f,
                    mirror, 64.0f, 64.0f);
            cubes.add(new TestHolderCube(packed));
        }

        int checkedVertices = 0;
        int light = 0x00F000D0;
        int overlay = 0x000A0000;
        float r = 1.0f, g = 0.85f, b = 0.65f, a = 1.0f;

        for (PoseStack.Pose pose : poses) {
            // Reference single-stream consumer output
            List<int[]> expectedFull = new ArrayList<>(cubes.size() * 24);
            for (TestHolderCube cube : cubes) {
                PackedCitadelGeometry.renderBox(cube.packed, pose, recordFullConsumer(expectedFull),
                        null, light, overlay, r, g, b, a);
            }

            // 1) Dual-stream: POSITION_TEX glint consumer + batch reserve check & fallback parity
            List<int[]> glintPosTex = new ArrayList<>(cubes.size() * 24);
            BatchRecordingTarget batchTarget = new BatchRecordingTarget();
            List<int[]> fallbackSecond = new ArrayList<>(cubes.size() * 24);
            boolean handledDirect = PackedCitadelGeometry.renderDualCubes(
                    cubes, pose,
                    recordPositionTexOnlyConsumer(glintPosTex), true,
                    recordFullConsumer(fallbackSecond), batchTarget,
                    light, overlay, r, g, b, a);
            if (!handledDirect) {
                throw new AssertionError("Expected dual-stream cubes to be handled");
            }
            if (!batchTarget.requestedBatches.equals(List.of(240))) {
                throw new AssertionError("Unexpected dual-stream batch request: " + batchTarget.requestedBatches);
            }
            assertGlintMatchesFull(expectedFull, glintPosTex);
            assertExactIntArrays(expectedFull, fallbackSecond, "fallbackSecond");
            checkedVertices += glintPosTex.size() + fallbackSecond.size();

            // 2) Dual-stream via VertexMultiConsumerDoubleAccess with POSITION_TEX first + full second
            List<int[]> posTexSecondRun = new ArrayList<>(cubes.size() * 24);
            List<int[]> fullSecondRun = new ArrayList<>(cubes.size() * 24);
            PackedCitadelGeometry.renderDualCubes(
                    cubes, pose,
                    recordPositionTexOnlyConsumer(posTexSecondRun), true,
                    recordFullConsumer(fullSecondRun), null,
                    light, overlay, r, g, b, a);
            assertGlintMatchesFull(expectedFull, posTexSecondRun);
            assertExactIntArrays(expectedFull, fullSecondRun, "fullSecondRun");
            checkedVertices += posTexSecondRun.size() + fullSecondRun.size();

            // 3) Dual-stream via VertexMultiConsumerDoubleAccess with two general full-format consumers
            List<int[]> pairFirst = new ArrayList<>(cubes.size() * 24);
            List<int[]> pairSecond = new ArrayList<>(cubes.size() * 24);
            VertexConsumer mockDouble = createMockDoubleConsumer(
                    recordFullConsumer(pairFirst), recordFullConsumer(pairSecond));
            boolean handledPair = PackedCitadelGeometry.renderCubes(
                    cubes, pose, mockDouble, light, overlay, r, g, b, a);
            if (!handledPair) {
                throw new AssertionError("Expected VertexMultiConsumerDoubleAccess pair to be handled");
            }
            assertExactIntArrays(expectedFull, pairFirst, "pairFirst");
            assertExactIntArrays(expectedFull, pairSecond, "pairSecond");
            checkedVertices += pairFirst.size() + pairSecond.size();
        }
        return checkedVertices;
    }

    private static void verifyBufferBuilderPositionTexDetection(List<PoseStack.Pose> poses) {
        BufferBuilder glintBuilder = new BufferBuilder(256);
        BufferBuilder entityBuilder = new BufferBuilder(256);
        try {
            if (PackedCitadelGeometry.isPositionTexConsumer(glintBuilder)) {
                throw new AssertionError("Unstarted BufferBuilder must not match POSITION_TEX");
            }
            glintBuilder.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85817_);
            entityBuilder.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85812_);
            if (!PackedCitadelGeometry.isPositionTexConsumer(glintBuilder)) {
                throw new AssertionError("Started POSITION_TEX BufferBuilder must be detected");
            }
            if (PackedCitadelGeometry.isPositionTexConsumer(entityBuilder)) {
                throw new AssertionError("NEW_ENTITY BufferBuilder must not be treated as POSITION_TEX");
            }

            float[] box = PackedCitadelGeometry.pack(
                    0, 0, -3.0f, -13.25f, -3.5f, 6.0f, 6.0f, 8.0f, 0f, 0f, 0f, false, 64f, 64f);
            ObjectArrayList<TestHolderCube> single = new ObjectArrayList<>(List.of(new TestHolderCube(box)));

            // Compare real BufferBuilder bytes written by vanilla VertexMultiConsumer vs PackedCitadelGeometry
            BufferBuilder expectedGlint = new BufferBuilder(256);
            BufferBuilder expectedEntity = new BufferBuilder(256);
            expectedGlint.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85817_);
            expectedEntity.m_166779_(VertexFormat.Mode.QUADS, DefaultVertexFormat.f_85812_);
            VertexConsumer vanillaMulti = VertexMultiConsumer.m_86168_(expectedGlint, expectedEntity);
            PackedCitadelGeometry.renderBox(box, poses.get(1), vanillaMulti, null, 240, 655360, 1f, 1f, 1f, 1f);

            VertexConsumer dualMock = createMockDoubleConsumer(glintBuilder, entityBuilder);
            PackedCitadelGeometry.renderCubes(single, poses.get(1), dualMock, 240, 655360, 1f, 1f, 1f, 1f);

            byte[] expGlintBytes = drainRenderedVertices(expectedGlint);
            byte[] actGlintBytes = drainRenderedVertices(glintBuilder);
            byte[] expEntityBytes = drainRenderedVertices(expectedEntity);
            byte[] actEntityBytes = drainRenderedVertices(entityBuilder);

            if (expGlintBytes.length != 24 * 20 || !Arrays.equals(expGlintBytes, actGlintBytes)) {
                throw new AssertionError("Real BufferBuilder POSITION_TEX byte stream mismatch");
            }
            if (expEntityBytes.length != 24 * 36 || actEntityBytes.length != 24 * 36) {
                throw new AssertionError("Real BufferBuilder NEW_ENTITY byte length mismatch");
            }
            // NEW_ENTITY is 35 active bytes + 1 uninitialized memAlloc padding byte at offset 35
            for (int v = 0; v < 24; v++) {
                int base = v * 36;
                for (int b = 0; b < 35; b++) {
                    if (expEntityBytes[base + b] != actEntityBytes[base + b]) {
                        throw new AssertionError("Real BufferBuilder NEW_ENTITY mismatch at vertex="
                                + v + " byte=" + b);
                    }
                }
            }
        } finally {
            // BufferBuilder uses MemoryTracker off-heap buffer; nothing else to close in 1.20.1.
        }
    }

    private static byte[] drainRenderedVertices(BufferBuilder builder) {
        BufferBuilder.RenderedBuffer rendered = builder.m_231175_();
        try {
            ByteBuffer vb = rendered.m_231196_();
            byte[] bytes = new byte[vb.remaining()];
            vb.duplicate().get(bytes);
            return bytes;
        } finally {
            rendered.m_231200_();
        }
    }

    private static void verifyUniqueFluidCoordinateEquivalence() {
        int[][] sampleBases = {
                {0, 64, 0},
                {1, 0, -1},
                {-1, -64, -1},
                {12345, 70, -54321},
                {-29_999_984, -60, 29_999_984}
        };
        for (int[] base : sampleBases) {
            int bx = base[0], by = base[1], bz = base[2];
            Set<BlockPos> upstreamOrdered = new LinkedHashSet<>();
            for (double[] off : UPSTREAM_LIONFISH_FLUID_OFFSETS) {
                upstreamOrdered.add(BlockPos.m_274561_(bx + off[0], by + off[1], bz + off[2]));
            }
            if (upstreamOrdered.size() != LionfishCompat.UNIQUE_FLUID_OFFSETS.length) {
                throw new AssertionError("Expected 6 unique positions, got " + upstreamOrdered.size());
            }
            int idx = 0;
            for (BlockPos expected : upstreamOrdered) {
                int[] off = LionfishCompat.UNIQUE_FLUID_OFFSETS[idx++];
                BlockPos actual = new BlockPos(bx + off[0], by + off[1], bz + off[2]);
                if (!expected.equals(actual)) {
                    throw new AssertionError("Offset mismatch at index " + (idx - 1)
                            + " for base " + Arrays.toString(base)
                            + ": expected=" + expected + " actual=" + actual);
                }
            }
        }
    }

    private static void verifyCataclysmParticleAndSoundBudgets() {
        CataclysmCompat.resetBudgets();

        // 35 runes in a single client tick: 40 + 40 + 13*12 + 4 = 240 (capped smoothly at 240 instead of 2,800)
        int singleTickTotal = 0;
        int firstRune = CataclysmCompat.acquireVoidRuneDebrisBudget(100L);
        int secondRune = CataclysmCompat.acquireVoidRuneDebrisBudget(100L);
        int thirdRune = CataclysmCompat.acquireVoidRuneDebrisBudget(100L);
        singleTickTotal += firstRune + secondRune + thirdRune;
        for (int i = 3; i < 35; i++) {
            singleTickTotal += CataclysmCompat.acquireVoidRuneDebrisBudget(100L);
        }
        if (firstRune != 40 || secondRune != 40 || thirdRune != 12
                || singleTickTotal != CataclysmCompat.MAX_DEBRIS_PER_TICK) {
            throw new AssertionError("Unexpected single-tick debris budget: first=" + firstRune
                    + " second=" + secondRune + " third=" + thirdRune + " total=" + singleTickTotal);
        }

        // Next tick resets cleanly: 7 runes/tick (Void Forge 1st wave) -> 40 + 40 + 5*12 = 140
        int waveTotal = 0;
        for (int r = 0; r < 7; r++) {
            int grant = CataclysmCompat.acquireVoidRuneDebrisBudget(101L);
            if (grant < 12) {
                throw new AssertionError("Every rune in a 7-ray Void Forge wave must emit debris");
            }
            waveTotal += grant;
        }
        if (waveTotal != 140) {
            throw new AssertionError("Expected 140 debris particles for 7-ray wave, got " + waveTotal);
        }

        // Rising sound cap: 4 slots per tick, resets on next tick
        int soundsTick200 = 0;
        for (int i = 0; i < 35; i++) {
            if (CataclysmCompat.acquireVoidRuneSoundSlot(200L)) {
                soundsTick200++;
            }
        }
        if (soundsTick200 != CataclysmCompat.MAX_RISING_SOUNDS_PER_TICK) {
            throw new AssertionError("Expected 4 sound slots on tick 200, got " + soundsTick200);
        }
        if (!CataclysmCompat.acquireVoidRuneSoundSlot(201L)) {
            throw new AssertionError("Sound budget must reset on tick 201");
        }
        CataclysmCompat.resetBudgets();
    }

    private static void verifyScreenShakeLevelIndexCleanup() {
        Object levelA = new Object();
        Object levelB = new Object();
        Object shake1 = new Object();
        Object shake2 = new Object();

        CataclysmCompat.trackForLevelKey(levelA, shake1, true);
        CataclysmCompat.trackForLevelKey(levelA, shake1, true); // duplicate ignored
        CataclysmCompat.trackForLevelKey(levelA, shake2, true);
        CataclysmCompat.trackForLevelKey(levelB, shake1, false);

        if (CataclysmCompat.countLiveTrackedForKey(levelA) != 2
                || CataclysmCompat.countLiveTrackedForKey(levelB) != 1) {
            throw new AssertionError("Unexpected live ScreenShake count");
        }

        CataclysmCompat.untrackForLevelKey(levelA, shake1);
        if (CataclysmCompat.countLiveTrackedForKey(levelA) != 1) {
            throw new AssertionError("Expected shake1 removal from levelA");
        }

        CataclysmCompat.unloadLevelKey(levelA);
        if (CataclysmCompat.countLiveTrackedForKey(levelA) != 0
                || CataclysmCompat.countLiveTrackedForKey(levelB) != 1) {
            throw new AssertionError("unloadLevelKey must clear levelA without affecting levelB");
        }
        CataclysmCompat.unloadLevelKey(levelB);

        // Verify weak entity reference does not strongly retain unreachable entities
        Object levelWeakTest = new Object();
        WeakReference<Object> weakEntityRef = registerEphemeralEntity(levelWeakTest);
        for (int attempt = 0; attempt < 10 && weakEntityRef.get() != null; attempt++) {
            System.gc();
            try {
                Thread.sleep(10L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        if (weakEntityRef.get() != null) {
            throw new AssertionError("CataclysmCompat must not strongly retain tracked ScreenShake entities");
        }
        if (CataclysmCompat.countLiveTrackedForKey(levelWeakTest) != 0) {
            throw new AssertionError("GC'd entity reference must be pruned");
        }
        CataclysmCompat.unloadLevelKey(levelWeakTest);
    }

    private static WeakReference<Object> registerEphemeralEntity(Object levelKey) {
        Object ephemeral = new Object();
        CataclysmCompat.trackForLevelKey(levelKey, ephemeral, true);
        return new WeakReference<>(ephemeral);
    }

    private static void verifySyntheticDualVersionBridges() throws Exception {
        String maledictusName =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Maledictus.Maledictus_Entity";
        String aptrgangrName =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.Draugar.Aptrgangr_Entity";
        String clawdianName =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.AcropolisMonsters.Clawdian_Entity";
        String screenShakeEntityName =
                "com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity";

        // 1) Synthetic Cataclysm 3.09 layout: CMConfig + lowercase void_forge + vanilla explosion + NO Clawdian zoom
        //    (even though Clawdian_Entity.class itself IS present in the 3.09 JAR!)
        Map<String, byte[]> classes309 = new HashMap<>();
        classes309.put("com.github.L_Ender.cataclysm.config.CMConfig", buildSyntheticConfig309(95, 8.5D, true));
        classes309.put("com.github.L_Ender.cataclysm.items.void_forge",
                buildSyntheticVoidForge("com/github/L_Ender/cataclysm/items/void_forge",
                        "net/minecraft/sounds/SoundEvents", "f_11913_", "Lnet/minecraft/sounds/SoundEvent;"));
        classes309.put("com.github.L_Ender.cataclysm.client.event.ClientEvent",
                buildSyntheticClientEvent(List.of(maledictusName, aptrgangrName)));
        classes309.put(screenShakeEntityName, buildEmptyClass(screenShakeEntityName));
        classes309.put(maledictusName, buildEmptyClass(maledictusName));
        classes309.put(aptrgangrName, buildEmptyClass(aptrgangrName));
        classes309.put(clawdianName, buildEmptyClass(clawdianName));

        IsolatedBridgeLoader loader309 = new IsolatedBridgeLoader(
                classes309, CataclysmAndLionfishSmokeTest.class.getClassLoader());
        Class<?> compat309 = Class.forName("io.github.stannummc.stannum.compat.CataclysmCompat", true, loader309);
        Method inspectExplosion309 = compat309.getDeclaredMethod("inspectVoidForgeUsesModExplosion", ClassLoader.class);
        inspectExplosion309.setAccessible(true);
        if (!Boolean.FALSE.equals(inspectExplosion309.invoke(null, loader309))) {
            throw new AssertionError("Expected 3.09 void_forge to report USES_MOD_EXPLOSION=false");
        }
        if (!(Boolean) compat309.getMethod("canUseFastVoidForge").invoke(null)) {
            throw new AssertionError("Expected 3.09 VoidForgeBridge to be available");
        }
        if ((Integer) compat309.getMethod("getVoidForgeCooldown").invoke(null) != 95
                || (Double) compat309.getMethod("getVoidRuneDamage").invoke(null) != 8.5D) {
            throw new AssertionError("3.09 VoidForgeBridge config read mismatch");
        }
        Class<?> cfg309 = Class.forName("com.github.L_Ender.cataclysm.config.CMConfig", true, loader309);
        cfg309.getField("VoidForgeCooldown").setInt(null, 140);
        cfg309.getField("Voidrunedamage").setDouble(null, 11.25D);
        if ((Integer) compat309.getMethod("getVoidForgeCooldown").invoke(null) != 140
                || (Double) compat309.getMethod("getVoidRuneDamage").invoke(null) != 11.25D) {
            throw new AssertionError("3.09 VoidForgeBridge must reflect live CMConfig updates");
        }
        if (!(Boolean) compat309.getMethod("canUseFastCameraSetup").invoke(null)
                || !(Boolean) compat309.getMethod("isScreenShakeEnabled").invoke(null)) {
            throw new AssertionError("3.09 ScreenShakeConfigBridge initial state mismatch");
        }
        cfg309.getField("ScreenShake").setBoolean(null, false);
        if ((Boolean) compat309.getMethod("isScreenShakeEnabled").invoke(null)) {
            throw new AssertionError("3.09 ScreenShakeConfigBridge must reflect live CMConfig.ScreenShake=false");
        }
        Method rawZoom309 = compat309.getDeclaredMethod("resolveMountZoomRaw", Object.class);
        rawZoom309.setAccessible(true);
        Object mal309 = Class.forName(maledictusName, true, loader309).getDeclaredConstructor().newInstance();
        Object apt309 = Class.forName(aptrgangrName, true, loader309).getDeclaredConstructor().newInstance();
        Object clw309 = Class.forName(clawdianName, true, loader309).getDeclaredConstructor().newInstance();
        if ((Double) rawZoom309.invoke(null, new Object[] {null}) != 0.0D
                || (Double) rawZoom309.invoke(null, mal309) != 6.0D
                || (Double) rawZoom309.invoke(null, apt309) != 3.0D
                || (Double) rawZoom309.invoke(null, clw309) != 0.0D
                || (Double) rawZoom309.invoke(null, new Object()) != 0.0D) {
            throw new AssertionError("3.09 MountZoomBridge must return 6.0/3.0/0.0 (no Clawdian zoom in 3.09)");
        }

        // 2) Synthetic Cataclysm 3.31 layout: CMCommonConfig$VoidForge + CMClientConfig + Void_forge + ModSounds.EXPLOSION + Clawdian zoom
        Map<String, byte[]> classes331 = new HashMap<>();
        classes331.put("com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge",
                buildSyntheticVoidForgeConfig331(100, 7.0D));
        classes331.put("com.github.L_Ender.cataclysm.config.CMClientConfig",
                buildSyntheticClientConfig331(false));
        classes331.put("com.github.L_Ender.cataclysm.init.ModSounds", buildSyntheticModSounds331());
        classes331.put("com.github.L_Ender.cataclysm.items.Void_forge",
                buildSyntheticVoidForge("com/github/L_Ender/cataclysm/items/Void_forge",
                        "com/github/L_Ender/cataclysm/init/ModSounds", "EXPLOSION",
                        "Lnet/minecraftforge/registries/RegistryObject;"));
        classes331.put("com.github.L_Ender.cataclysm.client.event.ClientEvent",
                buildSyntheticClientEvent(List.of(maledictusName, aptrgangrName, clawdianName)));
        classes331.put(screenShakeEntityName, buildEmptyClass(screenShakeEntityName));
        classes331.put(maledictusName, buildEmptyClass(maledictusName));
        classes331.put(aptrgangrName, buildEmptyClass(aptrgangrName));
        classes331.put(clawdianName, buildEmptyClass(clawdianName));

        IsolatedBridgeLoader loader331 = new IsolatedBridgeLoader(
                classes331, CataclysmAndLionfishSmokeTest.class.getClassLoader());
        Class<?> compat331 = Class.forName("io.github.stannummc.stannum.compat.CataclysmCompat", true, loader331);
        Method inspectExplosion331 = compat331.getDeclaredMethod("inspectVoidForgeUsesModExplosion", ClassLoader.class);
        inspectExplosion331.setAccessible(true);
        if (!Boolean.TRUE.equals(inspectExplosion331.invoke(null, loader331))) {
            throw new AssertionError("Expected 3.31 Void_forge to report USES_MOD_EXPLOSION=true");
        }
        if (!(Boolean) compat331.getMethod("canUseFastVoidForge").invoke(null)) {
            throw new AssertionError("Expected 3.31 VoidForgeBridge to be available");
        }
        if ((Integer) compat331.getMethod("getVoidForgeCooldown").invoke(null) != 100
                || (Double) compat331.getMethod("getVoidRuneDamage").invoke(null) != 7.0D) {
            throw new AssertionError("3.31 VoidForgeBridge initial config read mismatch");
        }
        Class<?> vfCfg331 = Class.forName(
                "com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge", true, loader331);
        vfCfg331.getField("cooldown").setInt(null, 165);
        vfCfg331.getField("runeDamage").setDouble(null, 13.75D);
        if ((Integer) compat331.getMethod("getVoidForgeCooldown").invoke(null) != 165
                || (Double) compat331.getMethod("getVoidRuneDamage").invoke(null) != 13.75D) {
            throw new AssertionError("3.31 VoidForgeBridge must reflect live CMCommonConfig$VoidForge updates");
        }
        if (compat331.getMethod("resolveVoidForgeSound").invoke(null) != null) {
            throw new AssertionError("Unpopulated ModSounds.EXPLOSION holder should return null cleanly");
        }
        if (!(Boolean) compat331.getMethod("canUseFastCameraSetup").invoke(null)
                || (Boolean) compat331.getMethod("isScreenShakeEnabled").invoke(null)) {
            throw new AssertionError("3.31 ScreenShakeConfigBridge initial state mismatch");
        }
        Class<?> clientCfg331 = Class.forName(
                "com.github.L_Ender.cataclysm.config.CMClientConfig", true, loader331);
        clientCfg331.getField("ScreenShake").setBoolean(null, true);
        if (!(Boolean) compat331.getMethod("isScreenShakeEnabled").invoke(null)) {
            throw new AssertionError("3.31 ScreenShakeConfigBridge must reflect live CMClientConfig.ScreenShake=true");
        }
        Method rawZoom331 = compat331.getDeclaredMethod("resolveMountZoomRaw", Object.class);
        rawZoom331.setAccessible(true);
        Object mal331 = Class.forName(maledictusName, true, loader331).getDeclaredConstructor().newInstance();
        Object apt331 = Class.forName(aptrgangrName, true, loader331).getDeclaredConstructor().newInstance();
        Object clw331 = Class.forName(clawdianName, true, loader331).getDeclaredConstructor().newInstance();
        if ((Double) rawZoom331.invoke(null, new Object[] {null}) != 0.0D
                || (Double) rawZoom331.invoke(null, mal331) != 6.0D
                || (Double) rawZoom331.invoke(null, apt331) != 3.0D
                || (Double) rawZoom331.invoke(null, clw331) != 6.0D
                || (Double) rawZoom331.invoke(null, new Object()) != 0.0D) {
            throw new AssertionError("3.31 MountZoomBridge must return 6.0/3.0/6.0 (with Clawdian zoom in 3.31)");
        }

        // 3) Structural drift fallback: unknown Void_forge sound & unknown 4th mount in ClientEvent.onCameraSetup
        String futureMount = "com.github.L_Ender.cataclysm.entity.FutureMount_Entity";
        Map<String, byte[]> classesDrift = new HashMap<>();
        classesDrift.put("com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge",
                buildSyntheticVoidForgeConfig331(100, 7.0D));
        classesDrift.put("com.github.L_Ender.cataclysm.config.CMClientConfig",
                buildSyntheticClientConfig331(true));
        classesDrift.put("com.github.L_Ender.cataclysm.items.Void_forge",
                buildSyntheticVoidForge("com/github/L_Ender/cataclysm/items/Void_forge",
                        "com/github/L_Ender/cataclysm/init/ModSounds", "NEW_UNKNOWN_SOUND",
                        "Lnet/minecraftforge/registries/RegistryObject;"));
        classesDrift.put("com.github.L_Ender.cataclysm.client.event.ClientEvent",
                buildSyntheticClientEvent(List.of(maledictusName, aptrgangrName, clawdianName, futureMount)));
        classesDrift.put(screenShakeEntityName, buildEmptyClass(screenShakeEntityName));
        classesDrift.put(maledictusName, buildEmptyClass(maledictusName));
        classesDrift.put(aptrgangrName, buildEmptyClass(aptrgangrName));
        classesDrift.put(clawdianName, buildEmptyClass(clawdianName));
        classesDrift.put(futureMount, buildEmptyClass(futureMount));

        IsolatedBridgeLoader loaderDrift = new IsolatedBridgeLoader(
                classesDrift, CataclysmAndLionfishSmokeTest.class.getClassLoader());
        Class<?> compatDrift = Class.forName("io.github.stannummc.stannum.compat.CataclysmCompat", true, loaderDrift);
        if ((Boolean) compatDrift.getMethod("canUseFastVoidForge").invoke(null)) {
            throw new AssertionError("Unknown Void_forge sound must disable fast VoidForge bridge");
        }
        Method rawZoomDrift = compatDrift.getDeclaredMethod("resolveMountZoomRaw", Object.class);
        rawZoomDrift.setAccessible(true);
        if ((Double) rawZoomDrift.invoke(null, new Object[] {null}) != 0.0D
                || (Double) rawZoomDrift.invoke(null, new Object()) >= 0.0D) {
            throw new AssertionError("Unknown mount INSTANCEOF in onCameraSetup must signal fallback when mounted");
        }
    }

    private static int verifyRealLionfishAndCataclysm309JarsIfPresent(List<PoseStack.Pose> poses) throws Exception {
        Path modsDir = findClientModsDir();
        if (modsDir == null) {
            return 0;
        }
        Path lionJar = modsDir.resolve("lionfishapi-2.4-Fix.jar");
        Path catJar = modsDir.resolve("L_Enders_Cataclysm-3.09.jar");
        if (!Files.isRegularFile(lionJar) || !Files.isRegularFile(catJar)) {
            return 0;
        }

        // 1) Dependency missing: platform-only classloader must cleanly report false without classloading
        try (URLClassLoader emptyLoader = new URLClassLoader(new URL[0], ClassLoader.getPlatformClassLoader())) {
            BytecodeProbe missingProbe = BytecodeProbe.fromClassLoader(emptyLoader);
            if (missingProbe.hasClass("com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox")
                    || missingProbe.hasClass("com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity")) {
                throw new AssertionError("Missing-dependency BytecodeProbe should return false");
            }
        }

        // 2) Structural drift: compileOnly stub lacks private AdvancedModelBox.doRender -> probe rejects cleanly
        BytecodeProbe stubProbe = BytecodeProbe.fromClassLoader(CataclysmAndLionfishSmokeTest.class.getClassLoader());
        if (stubProbe.hasMethod(
                "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox",
                "doRender",
                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")) {
            throw new AssertionError("Structural-drift probe should detect missing doRender on compileOnly stub");
        }

        // 3) Real JARs matched: child-first loader resolves actual LionfishAPI 2.4-Fix & Cataclysm 3.09 bytecode
        try (URLClassLoader modLoader = new ChildFirstModLoader(
                new URL[] {lionJar.toUri().toURL(), catJar.toUri().toURL()},
                CataclysmAndLionfishSmokeTest.class.getClassLoader())) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(modLoader);
            verifyDualVersionBytecodeContracts(probe, false);
            verifyCompiledMixinsLinkAgainstProbe(probe, false);
            verifyRealJarCataclysmCompatBridge(modLoader, false);
            return verifyLionfishDoRenderParity(lionJar, poses);
        }
    }

    private static int verifyRealLionfish30AndCataclysm331JarsIfPresent(
            List<PoseStack.Pose> poses, Path explicitSliceB) throws Exception {
        Path sliceB = findSliceBDir(explicitSliceB);
        if (sliceB == null) {
            return 0;
        }
        Path lionJar = sliceB.resolve("lionfishapi-3.0.jar");
        Path catJar = sliceB.resolve("L_Enders_Cataclysm-3.31.jar");
        if (!Files.isRegularFile(lionJar) || !Files.isRegularFile(catJar)) {
            return 0;
        }

        try (URLClassLoader modLoader = new ChildFirstModLoader(
                new URL[] {lionJar.toUri().toURL(), catJar.toUri().toURL()},
                CataclysmAndLionfishSmokeTest.class.getClassLoader())) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(modLoader);
            if (probe.hasClass("com.github.L_Ender.cataclysm.config.CMConfig")
                    || probe.hasClass("com.github.L_Ender.cataclysm.items.void_forge")) {
                throw new AssertionError("3.31 isolated loader must not leak 3.09 compileOnly stubs");
            }
            verifyDualVersionBytecodeContracts(probe, true);
            verifyCompiledMixinsLinkAgainstProbe(probe, true);
            verifyRealJarCataclysmCompatBridge(modLoader, true);
            return verifyLionfishDoRenderParity(lionJar, poses);
        }
    }

    private static Path findClientModsDir() {
        Path mods = TestPaths.mods();
        return Files.isDirectory(mods) ? mods : null;
    }

    private static Path findSliceBDir(Path explicitSliceB) {
        if (explicitSliceB != null) {
            return Files.isDirectory(explicitSliceB) ? explicitSliceB : null;
        }
        String prop = System.getProperty("stannum.sliceBDir");
        if (prop != null && !prop.isEmpty()) {
            Path configured = Path.of(prop);
            return Files.isDirectory(configured) ? configured : null;
        }
        Path dir = TestPaths.fixtures().resolve("sliceB");
        return Files.isDirectory(dir) ? dir : null;
    }

    private static void verifyRealJarCataclysmCompatBridge(ClassLoader modLoader, boolean expect331) throws Exception {
        Class<?> compat = Class.forName("io.github.stannummc.stannum.compat.CataclysmCompat", true, modLoader);
        Method inspectExplosion = compat.getDeclaredMethod("inspectVoidForgeUsesModExplosion", ClassLoader.class);
        inspectExplosion.setAccessible(true);
        Boolean usesModExplosion = (Boolean) inspectExplosion.invoke(null, modLoader);
        if (!Boolean.valueOf(expect331).equals(usesModExplosion)) {
            throw new AssertionError("Real JAR inspectVoidForgeUsesModExplosion mismatch for expect331="
                    + expect331 + ": got " + usesModExplosion);
        }
        if (!(Boolean) compat.getMethod("canUseFastVoidForge").invoke(null)) {
            throw new AssertionError("Real JAR canUseFastVoidForge must be true for expect331=" + expect331);
        }
        if (!(Boolean) compat.getMethod("canUseFastCameraSetup").invoke(null)) {
            throw new AssertionError("Real JAR canUseFastCameraSetup must be true for expect331=" + expect331);
        }

        if (expect331) {
            Class<?> vfConfig = Class.forName(
                    "com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge", true, modLoader);
            Field cdField = vfConfig.getField("cooldown");
            Field dmgField = vfConfig.getField("runeDamage");
            int origCd = cdField.getInt(null);
            double origDmg = dmgField.getDouble(null);
            try {
                cdField.setInt(null, 175);
                dmgField.setDouble(null, 13.5D);
                if ((Integer) compat.getMethod("getVoidForgeCooldown").invoke(null) != 175
                        || (Double) compat.getMethod("getVoidRuneDamage").invoke(null) != 13.5D) {
                    throw new AssertionError("Real 3.31 CMCommonConfig$VoidForge bridge value mismatch");
                }
            } finally {
                cdField.setInt(null, origCd);
                dmgField.setDouble(null, origDmg);
            }

            Class<?> clientConfig = Class.forName(
                    "com.github.L_Ender.cataclysm.config.CMClientConfig", true, modLoader);
            Field shakeField = clientConfig.getField("ScreenShake");
            boolean origShake = shakeField.getBoolean(null);
            try {
                shakeField.setBoolean(null, false);
                if ((Boolean) compat.getMethod("isScreenShakeEnabled").invoke(null)) {
                    throw new AssertionError("Real 3.31 CMClientConfig.ScreenShake=false not observed");
                }
                shakeField.setBoolean(null, true);
                if (!(Boolean) compat.getMethod("isScreenShakeEnabled").invoke(null)) {
                    throw new AssertionError("Real 3.31 CMClientConfig.ScreenShake=true not observed");
                }
            } finally {
                shakeField.setBoolean(null, origShake);
            }
        } else {
            Class<?> cmConfig = Class.forName(
                    "com.github.L_Ender.cataclysm.config.CMConfig", true, modLoader);
            Field cdField = cmConfig.getField("VoidForgeCooldown");
            Field dmgField = cmConfig.getField("Voidrunedamage");
            Field shakeField = cmConfig.getField("ScreenShake");
            int origCd = cdField.getInt(null);
            double origDmg = dmgField.getDouble(null);
            boolean origShake = shakeField.getBoolean(null);
            try {
                cdField.setInt(null, 125);
                dmgField.setDouble(null, 9.5D);
                if ((Integer) compat.getMethod("getVoidForgeCooldown").invoke(null) != 125
                        || (Double) compat.getMethod("getVoidRuneDamage").invoke(null) != 9.5D) {
                    throw new AssertionError("Real 3.09 CMConfig VoidForge bridge value mismatch");
                }
                shakeField.setBoolean(null, false);
                if ((Boolean) compat.getMethod("isScreenShakeEnabled").invoke(null)) {
                    throw new AssertionError("Real 3.09 CMConfig.ScreenShake=false not observed");
                }
                shakeField.setBoolean(null, true);
                if (!(Boolean) compat.getMethod("isScreenShakeEnabled").invoke(null)) {
                    throw new AssertionError("Real 3.09 CMConfig.ScreenShake=true not observed");
                }
            } finally {
                cdField.setInt(null, origCd);
                dmgField.setDouble(null, origDmg);
                shakeField.setBoolean(null, origShake);
            }
        }

        Class<?> malCls = Class.forName(
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Maledictus.Maledictus_Entity",
                false, modLoader);
        Class<?> aptCls = Class.forName(
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.Draugar.Aptrgangr_Entity",
                false, modLoader);
        Class<?> clwCls = Class.forName(
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.AcropolisMonsters.Clawdian_Entity",
                false, modLoader);
        Method zoomForClass = compat.getDeclaredMethod("resolveMountZoomForClass", Class.class);
        zoomForClass.setAccessible(true);
        double malZoom = (Double) zoomForClass.invoke(null, malCls);
        double aptZoom = (Double) zoomForClass.invoke(null, aptCls);
        double clwZoom = (Double) zoomForClass.invoke(null, clwCls);
        double expectedClwZoom = expect331 ? 6.0D : 0.0D;
        if (malZoom != 6.0D || aptZoom != 3.0D || clwZoom != expectedClwZoom) {
            throw new AssertionError("Real JAR mount zoom mismatch (expect331=" + expect331
                    + "): mal=" + malZoom + " apt=" + aptZoom + " clawdian=" + clwZoom);
        }
    }

    private static void verifyDualVersionBytecodeContracts(BytecodeProbe p, boolean expect331) {
        if (!p.hasField("com.mojang.blaze3d.vertex.VertexMultiConsumer$Double", "f_86171_",
                "Lcom/mojang/blaze3d/vertex/VertexConsumer;")
                || !p.hasField("com.mojang.blaze3d.vertex.VertexMultiConsumer$Double", "f_86172_",
                "Lcom/mojang/blaze3d/vertex/VertexConsumer;")) {
            throw new AssertionError("VertexMultiConsumer$Double bytecode check failed");
        }

        String lionBox = "com.github.L_Ender.lionfishapi.client.model.tools.LionfishModelRenderUtils$ModelBox";
        String basicPart = "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart";
        String basicBox = "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart$ModelBox";
        String advBox = "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox";
        String entityMixin = "com.github.L_Ender.lionfishapi.mixin.EntityMixin";

        boolean lionModelOk = p.hasClass("net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex")
                && p.hasMethod(lionBox, "<init>", "(IIFFFFFFFFFZFF)V")
                && p.hasMethod(basicBox, "<init>", "(IIFFFFFFFFFZFF)V")
                && p.hasField(basicPart, "xScale", "F")
                && p.hasField(basicPart, "yScale", "F")
                && p.hasField(basicPart, "zScale", "F")
                && p.hasField(basicPart, "showModel", "Z")
                && p.hasField(advBox, "scaleChildren", "Z")
                && p.hasField(advBox, "cubeList", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                && p.hasField(advBox, "childModels", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                && p.hasMethod(advBox, "translateAndRotate", "(Lcom/mojang/blaze3d/vertex/PoseStack;)V")
                && p.hasMethod(advBox, "doRender",
                "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V")
                && p.hasMethod(advBox, "render",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V");
        if (!lionModelOk) {
            throw new AssertionError("LionfishAPI model bytecode contract failed (expect331=" + expect331 + ")");
        }

        boolean lionFluidOk = p.hasClass("com.github.L_Ender.lionfishapi.server.event.StandOnFluidEvent")
                && p.hasMethod(entityMixin, "fluidCollision",
                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;");
        if (!lionFluidOk) {
            throw new AssertionError("LionfishAPI EntityMixin.fluidCollision bytecode contract failed");
        }

        String voidRune = "com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity";
        String voidForge309 = "com.github.L_Ender.cataclysm.items.void_forge";
        String voidForge331 = "com.github.L_Ender.cataclysm.items.Void_forge";
        String screenShake = "com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity";
        String clientEvent = "com.github.L_Ender.cataclysm.client.event.ClientEvent";
        String cmConfig = "com.github.L_Ender.cataclysm.config.CMConfig";
        String cmVoidForge = "com.github.L_Ender.cataclysm.config.CMCommonConfig$VoidForge";
        String cmClientConfig = "com.github.L_Ender.cataclysm.config.CMClientConfig";
        String modSounds = "com.github.L_Ender.cataclysm.init.ModSounds";
        String modEffect = "com.github.L_Ender.cataclysm.init.ModEffect";
        String modItems = "com.github.L_Ender.cataclysm.init.ModItems";
        String modCaps = "com.github.L_Ender.cataclysm.init.ModCapabilities";
        String itemRenderer = "com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer";
        String maledictus =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.IABossMonsters.Maledictus.Maledictus_Entity";
        String aptrgangr =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.Draugar.Aptrgangr_Entity";
        String clawdian =
                "com.github.L_Ender.cataclysm.entity.InternalAnimationMonster.AcropolisMonsters.Clawdian_Entity";
        String useOnDesc = "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;";
        String spawnFangsDesc = "(DDDIFILnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;)Z";
        String cameraSetupDesc = "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V";

        boolean cataclysmVoidRuneOk = p.hasField(voidRune, "warmupDelayTicks", "I")
                && p.hasField(voidRune, "sentSpikeEvent", "Z")
                && p.hasField(voidRune, "lifeTicks", "I")
                && p.hasField(voidRune, "clientSideAttackStarted", "Z")
                && p.hasField(voidRune, "activateProgress", "F")
                && p.hasField(voidRune, "prevactivateProgress", "F")
                && p.hasMethod(voidRune, "isActivate", "()Z")
                && p.hasMethod(voidRune, "setActivate", "(Z)V")
                && p.hasMethod(voidRune, "m_8119_", "()V")
                && p.hasMethod(voidRune, "damage", "(Lnet/minecraft/world/entity/LivingEntity;)V")
                && p.hasMethod(voidRune, "m_7822_", "(B)V")
                && p.hasField(modSounds, "VOID_RUNE_RISING", "Lnet/minecraftforge/registries/RegistryObject;");
        if (!cataclysmVoidRuneOk) {
            throw new AssertionError("Cataclysm Void_Rune bytecode contract failed (expect331=" + expect331 + ")");
        }

        String activeVoidForge = p.hasClass(voidForge331) ? voidForge331 : voidForge309;
        boolean configOk = (p.hasField(cmVoidForge, "cooldown", "I") && p.hasField(cmVoidForge, "runeDamage", "D"))
                || (p.hasField(cmConfig, "VoidForgeCooldown", "I") && p.hasField(cmConfig, "Voidrunedamage", "D"));
        boolean soundOk = (methodReadsStaticField(p, activeVoidForge, "m_6225_", useOnDesc,
                modSounds, "EXPLOSION", "Lnet/minecraftforge/registries/RegistryObject;")
                && p.hasField(modSounds, "EXPLOSION", "Lnet/minecraftforge/registries/RegistryObject;"))
                || methodReadsStaticField(p, activeVoidForge, "m_6225_", useOnDesc,
                "net.minecraft.sounds.SoundEvents", "f_11913_", "Lnet/minecraft/sounds/SoundEvent;");
        boolean cataclysmVoidForgeOk = configOk
                && soundOk
                && p.hasMethod(screenShake, "ScreenShake",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/phys/Vec3;FFII)V")
                && p.hasMethod(voidRune, "<init>",
                "(Lnet/minecraft/world/level/Level;DDDFIFLnet/minecraft/world/entity/LivingEntity;)V")
                && p.hasMethod(activeVoidForge, "m_6225_", useOnDesc)
                && p.hasMethod(activeVoidForge, "spawnFangs", spawnFangsDesc);
        if (!cataclysmVoidForgeOk) {
            throw new AssertionError("Cataclysm Void_forge bytecode contract failed (expect331=" + expect331 + ")");
        }

        boolean clawdianCheck = methodHasInstanceOf(p, clientEvent, "onCameraSetup", cameraSetupDesc, clawdian);
        if (clawdianCheck != expect331) {
            throw new AssertionError("Unexpected Clawdian INSTANCEOF presence: " + clawdianCheck);
        }
        boolean cataclysmScreenShakeOk = p.hasClass(screenShake)
                && p.hasClass(maledictus)
                && p.hasClass(aptrgangr)
                && (!clawdianCheck || p.hasClass(clawdian))
                && (p.hasField(cmClientConfig, "ScreenShake", "Z") || p.hasField(cmConfig, "ScreenShake", "Z"))
                && p.hasField(modEffect, "EFFECTSTUN", "Lnet/minecraftforge/registries/RegistryObject;")
                && p.hasMethod("net.minecraft.world.entity.Entity", "onAddedToWorld", "()V")
                && p.hasMethod("net.minecraft.world.entity.Entity", "onRemovedFromWorld", "()V")
                && p.hasMethod(screenShake, "getShakeAmount",
                "(Lnet/minecraft/world/entity/player/Player;F)F")
                && p.hasMethod(clientEvent, "onCameraSetup", cameraSetupDesc);
        if (!cataclysmScreenShakeOk) {
            throw new AssertionError("Cataclysm ScreenShake bytecode contract failed (expect331=" + expect331 + ")");
        }

        boolean cataclysmCapsAndItemOk = p.hasMethod(modCaps, "getCapability",
                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraftforge/common/capabilities/Capability;)Ljava/lang/Object;")
                && p.hasField(modItems, "VOID_FORGE", "Lnet/minecraftforge/registries/RegistryObject;")
                && p.hasField(itemRenderer, "VOID_FORGE_MODEL",
                "Lcom/github/L_Ender/cataclysm/client/model/item/Void_Forge_Model;")
                && p.hasField(itemRenderer, "VOID_FORGE_TEXTURE",
                "Lnet/minecraft/resources/ResourceLocation;")
                && p.hasField(itemRenderer, "VOID_FORGE_LAYER_TEXTURE",
                "Lnet/minecraft/resources/ResourceLocation;")
                && p.hasMethod(itemRenderer, "m_108829_",
                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                        + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V")
                && p.hasMethod("com.github.L_Ender.cataclysm.client.render.item.CMItemRenderProperties",
                "getCustomRenderer", "()Lnet/minecraft/client/renderer/BlockEntityWithoutLevelRenderer;");
        if (!cataclysmCapsAndItemOk) {
            throw new AssertionError("Cataclysm capabilities/item-renderer bytecode contract failed");
        }
    }

    private static void verifyCompiledMixinsLinkAgainstProbe(BytecodeProbe probe, boolean expect331) {
        String[] mixins = {
                "cataclysm.CataclysmVoidRuneMixin",
                "cataclysm.CataclysmVoidForgeMixin",
                "cataclysm.CataclysmScreenShakeTrackerMixin",
                "cataclysm.CataclysmScreenShakeCameraMixin",
                "cataclysm.CataclysmCapabilitiesMixin",
                "cataclysm.CataclysmItemRendererMixin",
                "cataclysm.CataclysmRenderPropertiesMixin",
                "lionfishapi.LionfishModelBoxMixin",
                "lionfishapi.LionfishBasicModelBoxMixin",
                "lionfishapi.LionfishAdvancedModelBoxMixin",
                "lionfishapi.LionfishEntityFluidMixin"
        };
        for (String relName : mixins) {
            ClassNode mixinNode = probe.findClass("io.github.stannummc.stannum.mixin." + relName);
            if (mixinNode == null) {
                throw new AssertionError("Missing compiled Mixin class: " + relName);
            }
            List<String> targets = extractMixinTargets(mixinNode);
            List<String> existingTargets = targets.stream().filter(probe::hasClass).toList();
            if (existingTargets.isEmpty()) {
                throw new AssertionError("Mixin has zero existing target classes (expect331="
                        + expect331 + "): " + relName);
            }
            for (String target : existingTargets) {
                if (mixinNode.fields != null) {
                    for (FieldNode f : mixinNode.fields) {
                        if (hasAnnotation(f.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")
                                || hasAnnotation(f.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")) {
                            if (!probe.hasField(target, f.name, f.desc)) {
                                throw new AssertionError("Broken @Shadow field in " + relName
                                        + " on " + target + ": " + f.name + " " + f.desc);
                            }
                        }
                    }
                }
                if (mixinNode.methods != null) {
                    for (MethodNode m : mixinNode.methods) {
                        if (hasAnnotation(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")
                                || hasAnnotation(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")) {
                            if (!probe.hasMethod(target, m.name, m.desc)) {
                                throw new AssertionError("Broken @Shadow method in " + relName
                                        + " on " + target + ": " + m.name + m.desc);
                            }
                        }
                        if (m.instructions != null) {
                            for (AbstractInsnNode insn = m.instructions.getFirst();
                                    insn != null; insn = insn.getNext()) {
                                if (insn instanceof MethodInsnNode mi) {
                                    if (mi.owner.startsWith("java/") || mi.owner.startsWith("jdk/")
                                            || mi.owner.startsWith("[") || mi.owner.startsWith("org/joml/")
                                            || mi.owner.startsWith("it/unimi/") || mi.owner.startsWith("com/google/")
                                            || mi.owner.startsWith("org/spongepowered/")
                                            || mi.owner.startsWith("org/apache/")
                                            || mi.owner.equals(mixinNode.name)) {
                                        continue;
                                    }
                                    String ownerName = mi.owner.replace('/', '.');
                                    if (!probe.hasClass(ownerName) && ownerName.startsWith("com.github.L_Ender.")) {
                                        throw new AssertionError("Direct reference to absent mod class in "
                                                + relName + "." + m.name + " -> " + ownerName);
                                    }
                                    if (probe.hasClass(ownerName) && !hasMethodInHierarchy(
                                            probe, ownerName, mi.name, mi.desc, new LinkedHashSet<>())) {
                                        throw new AssertionError("Broken method call in " + relName + "." + m.name
                                                + " -> " + ownerName + "." + mi.name + mi.desc);
                                    }
                                } else if (insn instanceof FieldInsnNode fi) {
                                    if (fi.owner.startsWith("java/") || fi.owner.startsWith("jdk/")
                                            || fi.owner.startsWith("org/joml/") || fi.owner.startsWith("it/unimi/")
                                            || fi.owner.equals(mixinNode.name)) {
                                        continue;
                                    }
                                    String ownerName = fi.owner.replace('/', '.');
                                    if (!probe.hasClass(ownerName) && ownerName.startsWith("com.github.L_Ender.")) {
                                        throw new AssertionError("Direct field reference to absent mod class in "
                                                + relName + "." + m.name + " -> " + ownerName + "." + fi.name);
                                    }
                                    if (probe.hasClass(ownerName) && !hasFieldInHierarchy(
                                            probe, ownerName, fi.name, fi.desc, new LinkedHashSet<>())) {
                                        throw new AssertionError("Broken field access in " + relName + "." + m.name
                                                + " -> " + ownerName + "." + fi.name + ":" + fi.desc);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Verify CMItemstackRenderer renderSkull @Inject matches the version-specific renderSkull call
        String itemRenderer = "com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer";
        String renderDesc = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;II)V";
        String skullOwner = "com/github/L_Ender/cataclysm/client/render/blockentity/Cataclysm_Skull_Block_Renderer";
        String expectedSkullDesc = expect331
                ? "(Lnet/minecraft/core/Direction;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                        + "Lnet/minecraft/client/model/SkullModelBase;"
                        + "Lnet/minecraft/client/renderer/RenderType;"
                        + "Lnet/minecraft/world/level/block/SkullBlock$Type;Z)V"
                : "(Lnet/minecraft/core/Direction;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                        + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                        + "Lcom/github/L_Ender/cataclysm/client/model/block/Cataclysm_Skull_Model_Base;"
                        + "Lnet/minecraft/client/renderer/RenderType;)V";
        if (!probe.methodCallsOnce(itemRenderer, "m_108829_", renderDesc, skullOwner, "renderSkull", expectedSkullDesc)) {
            throw new AssertionError("Expected single renderSkull call in CMItemstackRenderer (expect331="
                    + expect331 + ")");
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int verifyLionfishDoRenderParity(Path lionJar, List<PoseStack.Pose> poses)
            throws Exception {
        // Load real Lionfish classes in isolated child-first loader so compileOnly stubs don't shadow them
        try (URLClassLoader isolatedLion = new ChildFirstModLoader(
                new URL[] {lionJar.toUri().toURL()},
                CataclysmAndLionfishSmokeTest.class.getClassLoader())) {
            Class<?> advBoxCls = Class.forName(
                    "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox", true, isolatedLion);
            Class<?> lionBoxCls = Class.forName(
                    "com.github.L_Ender.lionfishapi.client.model.tools.LionfishModelRenderUtils$ModelBox",
                    true, isolatedLion);
            Constructor<?> boxCtor = lionBoxCls.getConstructor(
                    int.class, int.class,
                    float.class, float.class, float.class,
                    float.class, float.class, float.class,
                    float.class, float.class, float.class,
                    boolean.class, float.class, float.class);

            Class<?> unsafeCls = Class.forName("sun.misc.Unsafe");
            Field theUnsafe = unsafeCls.getDeclaredField("theUnsafe");
            theUnsafe.setAccessible(true);
            Object unsafe = theUnsafe.get(null);
            Object advBox = unsafeCls.getMethod("allocateInstance", Class.class).invoke(unsafe, advBoxCls);

            Field cubeListField = advBoxCls.getField("cubeList");
            ObjectArrayList cubeList = new ObjectArrayList();
            cubeListField.set(advBox, cubeList);

            Method doRender = advBoxCls.getDeclaredMethod("doRender",
                    PoseStack.Pose.class, VertexConsumer.class,
                    int.class, int.class, float.class, float.class, float.class, float.class);
            doRender.setAccessible(true);

            Random rng = new Random(0x1104F158L);
            int checked = 0;
            for (int trial = 0; trial < 20; trial++) {
                int u = rng.nextInt(64), v = rng.nextInt(64);
                float x = (rng.nextFloat() - 0.5f) * 20f;
                float y = (rng.nextFloat() - 0.5f) * 20f;
                float z = (rng.nextFloat() - 0.5f) * 20f;
                float w = 1f + rng.nextInt(12);
                float h = 1f + rng.nextInt(12);
                float d = 1f + rng.nextInt(12);
                float dx = (rng.nextFloat() - 0.5f);
                float dy = (rng.nextFloat() - 0.5f);
                float dz = (rng.nextFloat() - 0.5f);
                boolean mirror = (trial & 1) == 1;

                Object realBox = boxCtor.newInstance(u, v, x, y, z, w, h, d, dx, dy, dz, mirror, 64f, 64f);
                float[] packed = PackedCitadelGeometry.pack(u, v, x, y, z, w, h, d, dx, dy, dz, mirror, 64f, 64f);
                cubeList.clear();
                cubeList.add(realBox);

                for (PoseStack.Pose pose : poses) {
                    List<int[]> expected = new ArrayList<>(24);
                    List<int[]> actual = new ArrayList<>(24);
                    doRender.invoke(advBox, pose, recordFullConsumer(expected), 240, 10, 1f, 1f, 1f, 1f);
                    PackedCitadelGeometry.renderBox(packed, pose, recordFullConsumer(actual), null,
                            240, 10, 1f, 1f, 1f, 1f);
                    assertExactIntArrays(expected, actual, "Lionfish trial=" + trial + " mirror=" + mirror);
                    checked += actual.size();
                }
            }
            return checked;
        }
    }

    private static boolean methodReadsStaticField(BytecodeProbe p, String className, String methodName,
                                                  String methodDesc, String fieldOwner,
                                                  String fieldName, String fieldDesc) {
        ClassNode node = p.findClass(className);
        if (node == null || node.methods == null) {
            return false;
        }
        String owner = fieldOwner.replace('.', '/');
        for (MethodNode m : node.methods) {
            if (!m.name.equals(methodName) || !m.desc.equals(methodDesc) || m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof FieldInsnNode fi && fi.getOpcode() == Opcodes.GETSTATIC
                        && fi.owner.equals(owner) && fi.name.equals(fieldName) && fi.desc.equals(fieldDesc)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean methodHasInstanceOf(BytecodeProbe p, String className, String methodName,
                                               String methodDesc, String targetClassName) {
        ClassNode node = p.findClass(className);
        if (node == null || node.methods == null) {
            return false;
        }
        String targetInternal = targetClassName.replace('.', '/');
        for (MethodNode m : node.methods) {
            if (!m.name.equals(methodName) || !m.desc.equals(methodDesc) || m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn.getOpcode() == Opcodes.INSTANCEOF && insn instanceof TypeInsnNode ti
                        && ti.desc.equals(targetInternal)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasMethodInHierarchy(BytecodeProbe probe, String className, String name,
                                                String desc, Set<String> visited) {
        if (className == null || !visited.add(className)) {
            return false;
        }
        if (className.startsWith("java.") || className.startsWith("jdk.")) {
            try {
                Class<?> c = Class.forName(className, false, CataclysmAndLionfishSmokeTest.class.getClassLoader());
                for (Method m : c.getMethods()) {
                    if (m.getName().equals(name) && Type.getMethodDescriptor(m).equals(desc)) {
                        return true;
                    }
                }
            } catch (Throwable ignored) {
            }
            return false;
        }
        ClassNode node = probe.findClass(className);
        if (node == null) {
            return true;
        }
        if (probe.hasMethod(className, name, desc)) {
            return true;
        }
        if ("<init>".equals(name) || "<clinit>".equals(name)) {
            return false;
        }
        if (node.superName != null
                && hasMethodInHierarchy(probe, node.superName.replace('/', '.'), name, desc, visited)) {
            return true;
        }
        if (node.interfaces != null) {
            for (String itf : node.interfaces) {
                if (hasMethodInHierarchy(probe, itf.replace('/', '.'), name, desc, visited)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasFieldInHierarchy(BytecodeProbe probe, String className, String name,
                                               String desc, Set<String> visited) {
        if (className == null || className.startsWith("java.") || className.startsWith("jdk.")
                || !visited.add(className)) {
            return false;
        }
        ClassNode node = probe.findClass(className);
        if (node == null) {
            return true;
        }
        if (probe.hasField(className, name, desc)) {
            return true;
        }
        if (node.superName != null
                && hasFieldInHierarchy(probe, node.superName.replace('/', '.'), name, desc, visited)) {
            return true;
        }
        if (node.interfaces != null) {
            for (String itf : node.interfaces) {
                if (hasFieldInHierarchy(probe, itf.replace('/', '.'), name, desc, visited)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> extractMixinTargets(ClassNode mixinNode) {
        List<String> result = new ArrayList<>();
        AnnotationNode mixin = findAnnotation(mixinNode.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        if (mixin == null) {
            mixin = findAnnotation(mixinNode.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
        }
        if (mixin == null || mixin.values == null) {
            return result;
        }
        Object values = annotationValue(mixin, "value");
        if (values instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Type type) {
                    result.add(type.getClassName());
                }
            }
        }
        Object targets = annotationValue(mixin, "targets");
        if (targets instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String s) {
                    result.add(s.replace('/', '.'));
                }
            }
        }
        return result;
    }

    private static boolean hasAnnotation(List<AnnotationNode> list, String desc) {
        return findAnnotation(list, desc) != null;
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> list, String desc) {
        if (list == null) {
            return null;
        }
        for (AnnotationNode node : list) {
            if (desc.equals(node.desc)) {
                return node;
            }
        }
        return null;
    }

    private static Object annotationValue(AnnotationNode node, String key) {
        if (node == null || node.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < node.values.size(); i += 2) {
            if (key.equals(node.values.get(i))) {
                return node.values.get(i + 1);
            }
        }
        return null;
    }

    private static byte[] buildEmptyClass(String dotName) {
        String internal = dotName.replace('.', '/');
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticConfig309(int cooldown, double runeDamage, boolean screenShake) {
        String internal = "com/github/L_Ender/cataclysm/config/CMConfig";
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "VoidForgeCooldown", "I", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "Voidrunedamage", "D", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "ScreenShake", "Z", null, null).visitEnd();
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitLdcInsn(cooldown);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internal, "VoidForgeCooldown", "I");
        clinit.visitLdcInsn(runeDamage);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internal, "Voidrunedamage", "D");
        clinit.visitInsn(screenShake ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internal, "ScreenShake", "Z");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(2, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticVoidForgeConfig331(int cooldown, double runeDamage) {
        String internal = "com/github/L_Ender/cataclysm/config/CMCommonConfig$VoidForge";
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "cooldown", "I", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "runeDamage", "D", null, null).visitEnd();
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitLdcInsn(cooldown);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internal, "cooldown", "I");
        clinit.visitLdcInsn(runeDamage);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internal, "runeDamage", "D");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(2, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticClientConfig331(boolean screenShake) {
        String internal = "com/github/L_Ender/cataclysm/config/CMClientConfig";
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "ScreenShake", "Z", null, null).visitEnd();
        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitInsn(screenShake ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internal, "ScreenShake", "Z");
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(1, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticModSounds331() {
        String internal = "com/github/L_Ender/cataclysm/init/ModSounds";
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "EXPLOSION", "Lnet/minecraftforge/registries/RegistryObject;", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticVoidForge(
            String internalName, String soundOwner, String soundField, String soundDesc) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(
                Opcodes.ACC_PUBLIC,
                "m_6225_",
                "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;",
                null,
                null);
        mv.visitCode();
        mv.visitFieldInsn(Opcodes.GETSTATIC, soundOwner, soundField, soundDesc);
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.ACONST_NULL);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 2);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSyntheticClientEvent(List<String> mountClassNames) {
        String internal = "com/github/L_Ender/cataclysm/client/event/ClientEvent";
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(
                Opcodes.ACC_PUBLIC,
                "onCameraSetup",
                "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V",
                null,
                null);
        mv.visitCode();
        for (String mount : mountClassNames) {
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitTypeInsn(Opcodes.INSTANCEOF, mount.replace('.', '/'));
            mv.visitInsn(Opcodes.POP);
        }
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 2);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static VertexConsumer createMockDoubleConsumer(VertexConsumer first, VertexConsumer second) {
        return (VertexConsumer) Proxy.newProxyInstance(
                CataclysmAndLionfishSmokeTest.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class, VertexMultiConsumerDoubleAccess.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.equals("stannum$first")) {
                        return first;
                    }
                    if (name.equals("stannum$second")) {
                        return second;
                    }
                    throw new AssertionError("PackedCitadelGeometry should unwrap pair directly, not call " + name);
                });
    }

    private static VertexConsumer recordFullConsumer(List<int[]> out) {
        return (VertexConsumer) Proxy.newProxyInstance(
                VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("m_5954_")) {
                        throw new AssertionError("Unexpected method on full consumer: " + method.getName());
                    }
                    int[] bits = new int[14];
                    for (int i = 0; i < 9; i++) {
                        bits[i] = Float.floatToRawIntBits((Float) args[i]);
                    }
                    bits[9] = (Integer) args[9];
                    bits[10] = (Integer) args[10];
                    bits[11] = Float.floatToRawIntBits((Float) args[11]);
                    bits[12] = Float.floatToRawIntBits((Float) args[12]);
                    bits[13] = Float.floatToRawIntBits((Float) args[13]);
                    out.add(bits);
                    return null;
                });
    }

    private static VertexConsumer recordPositionTexOnlyConsumer(List<int[]> out) {
        final int[] current = new int[5];
        final int[] stage = {0};
        return (VertexConsumer) Proxy.newProxyInstance(
                VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "m_5483_" -> {
                            if (stage[0] != 0) {
                                throw new AssertionError("Out-of-order m_5483_");
                            }
                            current[0] = Float.floatToRawIntBits((float) (double) args[0]);
                            current[1] = Float.floatToRawIntBits((float) (double) args[1]);
                            current[2] = Float.floatToRawIntBits((float) (double) args[2]);
                            stage[0] = 1;
                            return proxy;
                        }
                        case "m_7421_" -> {
                            if (stage[0] != 1) {
                                throw new AssertionError("Out-of-order m_7421_");
                            }
                            current[3] = Float.floatToRawIntBits((Float) args[0]);
                            current[4] = Float.floatToRawIntBits((Float) args[1]);
                            stage[0] = 2;
                            return proxy;
                        }
                        case "m_5752_" -> {
                            if (stage[0] != 2) {
                                throw new AssertionError("Out-of-order m_5752_");
                            }
                            out.add(current.clone());
                            stage[0] = 0;
                            return null;
                        }
                        default -> throw new AssertionError(
                                "POSITION_TEX fast consumer must not call " + method.getName());
                    }
                });
    }

    private static void assertGlintMatchesFull(List<int[]> expectedFull, List<int[]> glintPosTex) {
        if (expectedFull.size() != glintPosTex.size()) {
            throw new AssertionError("Glint vertex count mismatch: "
                    + expectedFull.size() + " vs " + glintPosTex.size());
        }
        for (int i = 0; i < expectedFull.size(); i++) {
            int[] full = expectedFull.get(i);
            int[] glint = glintPosTex.get(i);
            if (full[0] != glint[0] || full[1] != glint[1] || full[2] != glint[2]
                    || full[7] != glint[3] || full[8] != glint[4]) {
                throw new AssertionError("Glint vertex pos/UV mismatch at vertex " + i);
            }
        }
    }

    private static void assertExactIntArrays(List<int[]> expected, List<int[]> actual, String label) {
        if (expected.size() != actual.size()) {
            throw new AssertionError(label + " size mismatch: " + expected.size() + " vs " + actual.size());
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!Arrays.equals(expected.get(i), actual.get(i))) {
                throw new AssertionError(label + " vertex mismatch at index " + i);
            }
        }
    }

    private record TestHolderCube(float[] packed) implements PackedCitadelGeometry.Holder {
        @Override
        public float[] stannum$packedGeometry() {
            return packed;
        }
    }

    private static final class BatchRecordingTarget implements TacZModelBuffer {
        private final List<Integer> requestedBatches = new ArrayList<>();

        @Override
        public long stannum$reserveModelVertices(int vertices) {
            requestedBatches.add(vertices);
            return 0L;
        }

        @Override
        public void stannum$commitModelVertices(int vertices) {
            throw new AssertionError("Should not commit when reserve returns 0");
        }
    }

    private static final class IsolatedBridgeLoader extends ClassLoader {
        private final Map<String, byte[]> syntheticClasses;
        private final Map<String, byte[]> syntheticResources;

        IsolatedBridgeLoader(Map<String, byte[]> syntheticClasses, ClassLoader parent) {
            super(parent);
            this.syntheticClasses = syntheticClasses;
            this.syntheticResources = new HashMap<>(syntheticClasses.size());
            for (Map.Entry<String, byte[]> e : syntheticClasses.entrySet()) {
                this.syntheticResources.put(e.getKey().replace('.', '/') + ".class", e.getValue());
            }
        }

        @Override
        public InputStream getResourceAsStream(String name) {
            if (name.startsWith("com/github/L_Ender/")) {
                byte[] bytes = syntheticResources.get(name);
                return bytes != null ? new ByteArrayInputStream(bytes) : null;
            }
            return super.getResourceAsStream(name);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    if (name.startsWith("com.github.L_Ender.")) {
                        byte[] bytes = syntheticClasses.get(name);
                        if (bytes == null) {
                            throw new ClassNotFoundException(name);
                        }
                        loaded = defineClass(name, bytes, 0, bytes.length);
                    } else if (name.equals("io.github.stannummc.stannum.compat.CataclysmCompat")
                            || name.startsWith("io.github.stannummc.stannum.compat.CataclysmCompat$")) {
                        String res = name.replace('.', '/') + ".class";
                        try (InputStream in = getParent().getResourceAsStream(res)) {
                            if (in == null) {
                                throw new ClassNotFoundException(name);
                            }
                            byte[] bytes = in.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(name, e);
                        }
                    } else {
                        return super.loadClass(name, resolve);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private static final class ChildFirstModLoader extends URLClassLoader {
        ChildFirstModLoader(URL[] urls, ClassLoader parent) {
            super(urls, parent);
        }

        @Override
        public URL getResource(String name) {
            if (name.startsWith("com/github/L_Ender/")) {
                return findResource(name);
            }
            return super.getResource(name);
        }

        @Override
        public InputStream getResourceAsStream(String name) {
            if (name.startsWith("com/github/L_Ender/")) {
                URL url = findResource(name);
                if (url == null) {
                    return null;
                }
                try {
                    return url.openStream();
                } catch (IOException ignored) {
                    return null;
                }
            }
            return super.getResourceAsStream(name);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    if (name.startsWith("com.github.L_Ender.")) {
                        loaded = findClass(name);
                    } else if (name.equals("io.github.stannummc.stannum.compat.CataclysmCompat")
                            || name.startsWith("io.github.stannummc.stannum.compat.CataclysmCompat$")) {
                        String res = name.replace('.', '/') + ".class";
                        try (InputStream in = getParent().getResourceAsStream(res)) {
                            if (in == null) {
                                throw new ClassNotFoundException(name);
                            }
                            byte[] bytes = in.readAllBytes();
                            loaded = defineClass(name, bytes, 0, bytes.length);
                        } catch (IOException e) {
                            throw new ClassNotFoundException(name, e);
                        }
                    } else {
                        return super.loadClass(name, resolve);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }
}
