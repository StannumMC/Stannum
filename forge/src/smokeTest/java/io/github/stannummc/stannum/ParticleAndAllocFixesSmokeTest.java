package io.github.stannummc.stannum;

import io.github.stannummc.stannum.compat.FastFrustumPlanes;
import io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat;
import io.github.stannummc.stannum.compat.PoseStackPoolCompat;
import io.github.stannummc.stannum.compat.SubtleEffectsFastCompat;
import io.github.stannummc.stannum.compat.embeddium.ChunkMeshingFastCompat;
import io.github.stannummc.stannum.engine.BooleanStateCirPatcher;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.render.EntityRendererCullPatcher;
import io.github.stannummc.stannum.engine.render.HierarchicalModelCachePatcher;
import io.github.stannummc.stannum.engine.render.LivingEntityRendererZeroCiPatcher;
import io.github.stannummc.stannum.engine.render.ParticleEngineLocalRefPatcher;
import io.github.stannummc.stannum.engine.render.PoseStackPoolPatcher;
import io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher;
import io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher;
import io.github.stannummc.stannum.engine.worldgen.BiomeClimateBoxingPatcher;
import net.minecraft.client.Camera;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.chunk.VisGraph;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.extensions.IForgeBlockEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import static org.objectweb.asm.Opcodes.*;

/**
 * Offline bytecode + functional regression test verifying all Target 1/2/3 particle and allocation fixes
 * against the reference mod JARs:
 * <ul>
 *   <li>Target 1: {@link SubtleEffectsPatcher} + {@link SubtleEffectsFastCompat} (scalar frustum parity,
 *       PackRepository cache invalidation, {@code SingleQuadParticle.m_5744_} Flerovium + Embeddium CI removal)</li>
 *   <li>Target 2: {@link ChunkMeshingCirPatcher} + {@link ChunkMeshingFastCompat} (Mekalus 4x CIR removal in
 *       {@code ChunkBuilderMeshingTask.execute}, Embeddium {@code FluidRenderer} zero-alloc rewrites)</li>
 *   <li>Target 3a: {@link BiomeClimateBoxingPatcher} (EclipticSeasons {@code BiomeClimateManager} zero-boxing +
 *       {@code Biome.m_47554_} CIR removal + live execution)</li>
 *   <li>Target 3b: {@link PoseStackPoolPatcher} + {@link PoseStackPoolCompat} (live execution on both Vanilla
 *       and Embeddium {@code MatrixStackMixin} {@code PoseStack}, bounded at 64, strict matrix isolation)</li>
 *   <li>Target 3c: {@link BooleanStateCirPatcher} (Mekalus {@code MixinBooleanState} zero-CI inlining)</li>
 * </ul>
 */
public final class ParticleAndAllocFixesSmokeTest {
    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CIR_INTERNAL = CI_INTERNAL + "Returnable";
    private static final String MIXIN_MERGED_DESC = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    public static void main(String[] args) throws Exception {
        ClassLoader baseCl = ParticleAndAllocFixesSmokeTest.class.getClassLoader();
        Path modsDir = resolveModsDir(args);

        List<URL> extraUrls = new ArrayList<>();
        for (String jarName : List.of(
                "SubtleEffects-forge-1.20.1-1.7.1.jar",
                "flerovium-forge-1.20.1-1.2.14-all.jar",
                "EclipticSeasons-1.20.1-forge-0.10-pre10-2-all.jar",
                "entity_texture_features_forge_1.20.1-6.2.9.jar",
                "entity_model_features_forge_1.20.1-2.2.6.jar",
                "citadel-2.6.1-1.20.1.jar",
                "a_belated_gift-1.0.2.2-ciallo.jar",
                "immersive_aircraft-1.2.1+1.20.1-forge.jar")) {
            Path p = modsDir.resolve(jarName);
            check(Files.isRegularFile(p), "Missing client mod JAR: " + p);
            extraUrls.add(p.toUri().toURL());
        }

        try (URLClassLoader fullCl = new URLClassLoader(extraUrls.toArray(URL[]::new), baseCl)) {
            BytecodeProbe fullProbe = BytecodeProbe.fromClassLoader(fullCl);
            BytecodeProbe emptyProbe = new BytecodeProbe(name -> null);

            testTarget1SubtleEffectsBytecode(fullProbe, emptyProbe, fullCl);
            testTarget1FrustumAndPackRuntime(fullProbe, fullCl);
            testTarget1SingleQuadParticleZeroCi(fullProbe, emptyProbe, fullCl);
            testTarget2ChunkMeshingAndFluidRenderer(fullProbe, emptyProbe, fullCl);
            testTarget3aBiomeClimateBoxing(fullProbe, emptyProbe, fullCl);
            testTarget3bPoseStackPooling(fullProbe, emptyProbe, fullCl);
            testTarget3cBooleanStateZeroCi(fullProbe, emptyProbe, fullCl);
            testRound2HierarchicalModelCache(fullProbe, emptyProbe, fullCl);
            testRound2ParticleEngineLocalRef(fullProbe, emptyProbe, fullCl);
            testRound2EntityRendererZeroAllocCull(fullProbe, emptyProbe, fullCl);
            testRound3LivingEntityRendererZeroCi(fullProbe, emptyProbe, fullCl);
        }

        System.out.println("PASS: ParticleAndAllocFixesSmokeTest (SubtleEffects/Frustum + ParticlePass Hoist + "
                + "SingleQuadParticle CI + ChunkMeshing CIR + FluidRenderer + VisGraph + BiomeClimate boxing + "
                + "PoseStack pool + BooleanState CI + HierarchicalModel cache + ParticleEngine LocalRef A/B + "
                + "EntityRenderer cull + LivingEntityRenderer zero-CI).");
    }

    private static Path resolveModsDir(String[] args) {
        if (args.length > 0 && args[0] != null && !args[0].isEmpty()) {
            return Path.of(args[0]);
        }
        return TestPaths.mods();
    }

    private static void testTarget1SubtleEffectsBytecode(BytecodeProbe fullProbe,
                                                         BytecodeProbe emptyProbe,
                                                         ClassLoader fullCl) {
        // 1) Dependency missing
        check(!SubtleEffectsPatcher.matchesCommonMixinLogic(emptyProbe), "CommonMixinLogic must not match when absent");
        check(!SubtleEffectsPatcher.matchesUtil(emptyProbe), "Util must not match when absent");
        check(!SubtleEffectsPatcher.matchesFrustumAccess(emptyProbe), "FrustumAccess must not match when absent");
        check(!SubtleEffectsPatcher.matchesParticlePass(emptyProbe), "ParticlePass must not match when absent");

        // 2) Exact match against real SubtleEffects-1.7.1 JAR
        check(SubtleEffectsPatcher.matchesFrustumAccess(fullProbe), "FrustumAccess must match vanilla Frustum");
        check(SubtleEffectsPatcher.matchesCommonMixinLogic(fullProbe), "CommonMixinLogic must match SubtleEffects 1.7.1");
        check(SubtleEffectsPatcher.matchesUtil(fullProbe), "Util must match SubtleEffects 1.7.1");
        check(SubtleEffectsPatcher.matchesParticlePass(fullProbe), "ParticlePass must match Forge ParticleEngine + SubtleEffects");

        // 3) Structure mismatch fallback on CommonMixinLogic
        ClassNode mutatedLogic = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.COMMON_LOGIC));
        MethodNode mShould = findMethod(mutatedLogic, "shouldRenderParticle",
                "(Lnet/minecraft/client/particle/Particle;Lnet/minecraft/client/Camera;)Z");
        // Extra instructions at the injection site must survive even when all old call names match.
        mShould.instructions.insert(new InsnNode(NOP));
        check(!SubtleEffectsPatcher.patchCommonMixinLogic(mutatedLogic), "Mutated CommonMixinLogic must skip cleanly");

        // 4) Real CommonMixinLogic patch + bytecode verification (Round 3 hoisted pass fast path + fallback)
        ClassNode logic = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.COMMON_LOGIC));
        check(SubtleEffectsPatcher.patchCommonMixinLogic(logic), "CommonMixinLogic must patch cleanly");
        MethodNode patchedShould = findMethod(logic, "shouldRenderParticle",
                "(Lnet/minecraft/client/particle/Particle;Lnet/minecraft/client/Camera;)Z");
        int alphaIdx = -1, distIdx = -1, passFlagIdx = -1, inPassIdx = -1, frustumIdx = -1, compatIdx = -1;
        AbstractInsnNode[] code = BytecodeInstructions.of(patchedShould).code();
        for (int i = 0; i < code.length; i++) {
            AbstractInsnNode n = code[i];
            if (n instanceof FieldInsnNode fi && "cullParticlesWithNoAlpha".equals(fi.name)) alphaIdx = i;
            if (n instanceof MethodInsnNode mi && "isWithinDistanceSq".equals(mi.name)) distIdx = i;
            if (n instanceof FieldInsnNode fi && "passActive".equals(fi.name)) passFlagIdx = i;
            if (n instanceof MethodInsnNode mi && "isParticleVisibleInPass".equals(mi.name)) inPassIdx = i;
            if (n instanceof MethodInsnNode mi && "subtleEffects$getCullingFrustum".equals(mi.name)) frustumIdx = i;
            if (n instanceof MethodInsnNode mi && "isParticleVisible".equals(mi.name)) compatIdx = i;
            check(!(n instanceof MethodInsnNode mi && "m_113029_".equals(mi.name)),
                    "Patched shouldRenderParticle must not call Frustum.m_113029_ directly");
        }
        check(passFlagIdx >= 0 && inPassIdx > passFlagIdx && frustumIdx > inPassIdx
                        && compatIdx > frustumIdx && alphaIdx > compatIdx && distIdx > alphaIdx,
                "Both frustum paths must reject off-screen particles before alpha and distance checks");
        verifyWritesCleanly(logic, fullCl);

        // 4b) Real Forge ParticleEngine.render pass-hoisting try/finally wrapper + idempotence
        ClassNode pe = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.PARTICLE_ENGINE));
        MethodNode peRender = findMethod(pe, "render",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                        + "Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F"
                        + "Lnet/minecraft/client/renderer/culling/Frustum;)V");
        int originalTryCatches = peRender.tryCatchBlocks == null ? 0 : peRender.tryCatchBlocks.size();
        check(SubtleEffectsPatcher.patchParticleEnginePass(pe), "ParticleEngine.render pass hoist must patch cleanly");
        check(!SubtleEffectsPatcher.patchParticleEnginePass(pe), "ParticleEngine.render pass hoist must be idempotent");
        int beginCount = 0, endCount = 0;
        for (AbstractInsnNode n : peRender.instructions) {
            if (n instanceof MethodInsnNode mi
                    && "io/github/stannummc/stannum/compat/SubtleEffectsFastCompat".equals(mi.owner)) {
                if ("beginParticleRenderPass".equals(mi.name)) beginCount++;
                if ("endParticleRenderPass".equals(mi.name)) endCount++;
            }
        }
        check(beginCount == 1, "Expected 1 beginParticleRenderPass call, got " + beginCount);
        check(endCount >= 2, "Expected endParticleRenderPass on normal return AND catch handler, got " + endCount);
        check(peRender.tryCatchBlocks.size() == originalTryCatches + 1
                        && peRender.tryCatchBlocks.get(peRender.tryCatchBlocks.size() - 1).type == null,
                "Outer finally TryCatchBlockNode must be appended after existing inner CrashReport handlers");
        verifyWritesCleanly(pe, fullCl);

        // 5) Structure mismatch fallback on Util
        ClassNode mutatedUtil = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.UTIL));
        MethodNode mBcwp = findMethod(mutatedUtil, "isBCWPPackLoaded", "()Z");
        mBcwp.instructions.insert(new InsnNode(NOP));
        for (AbstractInsnNode insn : mBcwp.instructions) {
            if (insn instanceof MethodInsnNode mi && "m_10523_".equals(mi.name)) {
                mi.name = "changedMethod";
            }
        }
        check(!SubtleEffectsPatcher.patchUtil(mutatedUtil), "Mutated Util.isBCWPPackLoaded must skip cleanly");

        // 6) Real Util patch + bytecode verification
        ClassNode util = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.UTIL));
        check(SubtleEffectsPatcher.patchUtil(util), "Util.isBCWPPackLoaded must patch cleanly");
        MethodNode patchedBcwp = findMethod(util, "isBCWPPackLoaded", "()Z");
        boolean callsCompat = false;
        for (AbstractInsnNode n : patchedBcwp.instructions) {
            check(!(n instanceof MethodInsnNode mi && "m_10523_".equals(mi.name)),
                    "Patched isBCWPPackLoaded must not call PackRepository.m_10523_ (Stream)");
            if (n instanceof MethodInsnNode mi && "isBCWPPackLoaded".equals(mi.name)
                    && "io/github/stannummc/stannum/compat/SubtleEffectsFastCompat".equals(mi.owner)) {
                callsCompat = true;
            }
        }
        check(callsCompat, "Patched Util.isBCWPPackLoaded must delegate to SubtleEffectsFastCompat");
        verifyWritesCleanly(util, ParticleAndAllocFixesSmokeTest.class.getClassLoader());
    }

    private static void testTarget1FrustumAndPackRuntime(BytecodeProbe fullProbe, ClassLoader fullCl) throws Exception {
        // 1) Weave SubtleEffectsFrustumAccess directly into real Frustum.class + load alongside SubtleEffectsFastCompat
        //    to verify 10,000 random AABBs + copy constructor + INFINITE + NaN + custom subclass + 10M-call microbench!
        ClassNode frustumNode = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.FRUSTUM));
        ClassNode frustumMixin = fullProbe.findClass("io.github.stannummc.stannum.mixin.vanilla.SubtleEffectsFrustumAccess");
        check(frustumMixin != null, "Missing compiled SubtleEffectsFrustumAccess");
        mergeFrustumFastPlanesMixin(frustumNode, frustumMixin);
        byte[] wovenFrustumBytes = writeBytes(frustumNode, fullCl);

        ClassNode compatNode = cloneClass(fullProbe.findClass("io.github.stannummc.stannum.compat.SubtleEffectsFastCompat"));
        byte[] compatBytes = writeBytes(compatNode, fullCl);

        ClassLoader frustumCl = definePair(fullCl,
                "net.minecraft.client.renderer.culling.Frustum", wovenFrustumBytes,
                "io.github.stannummc.stannum.compat.SubtleEffectsFastCompat", compatBytes);
        Class<?> fCls = frustumCl.loadClass("net.minecraft.client.renderer.culling.Frustum");
        Class<?> cCls = frustumCl.loadClass("io.github.stannummc.stannum.compat.SubtleEffectsFastCompat");
        Constructor<?> fCtor = fCls.getConstructor(Matrix4f.class, Matrix4f.class);
        Constructor<?> fCopyCtor = fCls.getConstructor(fCls);
        Method fPrepare = fCls.getMethod("m_113002_", double.class, double.class, double.class);
        Method fOffset = fCls.getMethod("m_194441_", int.class);
        Method fIsVisible = fCls.getMethod("m_113029_", AABB.class);
        Method cIsAabbVisible = cCls.getMethod("isAabbVisible", fCls, AABB.class);

        Random rng = new Random(0x5EED1234L);
        float[][] poses = {
                {0, 64, 0, 0, 0},
                {1234.5f, 80.25f, -987.75f, 0.7f, -0.35f},
                {-50000.0f, 12.0f, 30000.0f, 2.4f, 0.85f},
                {420.0f, 128.5f, 999.25f, -1.6f, 0.22f}
        };
        int checked = 0;
        for (int poseIdx = 0; poseIdx < poses.length; poseIdx++) {
            float[] p = poses[poseIdx];
            Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 256.0f);
            Matrix4f mv = new Matrix4f().rotateX(p[4]).rotateY(p[3]);
            Object frustum = fCtor.newInstance(mv, proj);
            fPrepare.invoke(frustum, (double) p[0], (double) p[1], (double) p[2]);
            if (poseIdx == 3) {
                // Compare the native frustum method after offsetToFullyIncludeCameraCube.
                frustum = fOffset.invoke(frustum, 8);
            }
            Object copiedFrustum = fCopyCtor.newInstance(frustum);
            check(frustum instanceof FastFrustumPlanes, "Woven Frustum must implement FastFrustumPlanes");
            check(copiedFrustum instanceof FastFrustumPlanes, "Copied Frustum must implement FastFrustumPlanes");

            // Infinite extent AABB
            check((boolean) cIsAabbVisible.invoke(null, frustum, IForgeBlockEntity.INFINITE_EXTENT_AABB),
                    "INFINITE_EXTENT_AABB must always be visible");
            AABB equalInfinite = new AABB(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);
            check((boolean) cIsAabbVisible.invoke(null, frustum, equalInfinite),
                    "Value-equal infinite AABB must always be visible");

            // NaN box must match vanilla (false)
            AABB nanBox = new AABB(Double.NaN, p[1], p[2], p[0] + 1, p[1] + 1, p[2] + 1);
            check(((boolean) cIsAabbVisible.invoke(null, frustum, nanBox)) == ((boolean) fIsVisible.invoke(frustum, nanBox)),
                    "NaN AABB parity mismatch");

            FastFrustumPlanes fast = (FastFrustumPlanes) frustum;
            FastFrustumPlanes fastCopy = (FastFrustumPlanes) copiedFrustum;
            for (int i = 0; i < 2500; i++) {
                double dx = (rng.nextDouble() - 0.5) * 320.0;
                double dy = (rng.nextDouble() - 0.5) * 160.0;
                double dz = (rng.nextDouble() - 0.5) * 320.0;
                double halfW = 0.05 + rng.nextDouble() * 2.0;
                double h = 0.05 + rng.nextDouble() * 2.0;
                AABB box = new AABB(p[0] + dx - halfW, p[1] + dy, p[2] + dz - halfW,
                        p[0] + dx + halfW, p[1] + dy + h, p[2] + dz + halfW);
                boolean expected = (boolean) fIsVisible.invoke(frustum, box);
                boolean actual = (boolean) cIsAabbVisible.invoke(null, frustum, box);
                boolean copyActual = fastCopy.stannum$testBoxFast(
                        box.f_82288_, box.f_82289_, box.f_82290_, box.f_82291_, box.f_82292_, box.f_82293_);
                boolean vanillaScalar = fast.stannum$testBoxVanilla(
                        box.f_82288_, box.f_82289_, box.f_82290_, box.f_82291_, box.f_82292_, box.f_82293_);
                if (expected != actual || expected != copyActual || expected != vanillaScalar) {
                    throw new AssertionError("Frustum visibility mismatch at box=" + box
                            + " expected=" + expected + " actual=" + actual
                            + " copy=" + copyActual + " vanillaScalar=" + vanillaScalar);
                }
                checked++;
            }
        }
        check(checked == 10_000, "Expected 10,000 frustum parity checks, got " + checked);
        Object identityFrustum = fCtor.newInstance(new Matrix4f(), new Matrix4f());
        fPrepare.invoke(identityFrustum, 0.0D, 0.0D, 0.0D);
        AABB roundedOntoPlane = new AABB(1.00000004D, -0.1D, -0.1D, 1.00000005D, 0.1D, 0.1D);
        check((boolean) fIsVisible.invoke(identityFrustum, roundedOntoPlane),
                "Fixture must round onto the clipping plane in vanilla float coordinates");
        check((boolean) cIsAabbVisible.invoke(null, identityFrustum, roundedOntoPlane),
                "Optimized culling must preserve the original float rounding at a clipping plane");

        // 1b) 10,000,000-call microbenchmark inside the woven ClassLoader (zero reflection in inner loop!)
        runFrustum10MMicrobench(frustumCl);

        // 1c) Round 3 hoisted ParticleEngine render pass lifecycle (camera, fast planes, nested re-entrancy, null/custom fallback)
        Method cBeginUnchecked = cCls.getMethod("beginParticleRenderPassUnchecked", Camera.class, fCls);
        Method cEndPass = cCls.getMethod("endParticleRenderPass", boolean.class);
        Method cWithinDist = cCls.getMethod("isWithinDistanceSq", Camera.class, double.class, double.class, double.class, double.class);
        Method cVisibleInPass = cCls.getMethod("isParticleVisibleInPass", Particle.class);
        Field fPassActive = cCls.getField("passActive");

        final int[] camPosCalls = {0};
        Camera testCam = new Camera() {
            @Override
            public Vec3 m_90583_() {
                camPosCalls[0]++;
                return new Vec3(10.0, 64.0, -20.0);
            }
        };
        Matrix4f passProj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 256.0f);
        Matrix4f passMv = new Matrix4f();
        Object passFrustum = fCtor.newInstance(passMv, passProj);
        fPrepare.invoke(passFrustum, 10.0, 64.0, -20.0);

        check(!(boolean) fPassActive.get(null), "passActive must be false before entering render pass");
        check((boolean) cWithinDist.invoke(null, testCam, 12.0, 64.0, -20.0, 10.0),
                "Out-of-pass isWithinDistanceSq must match true");
        check(camPosCalls[0] == 1, "Out-of-pass isWithinDistanceSq must read camera.m_90583_() once");

        boolean entered = (boolean) cBeginUnchecked.invoke(null, testCam, passFrustum);
        check(entered && (boolean) fPassActive.get(null), "passActive must be true inside render pass");
        check(camPosCalls[0] == 2, "beginParticleRenderPass must hoist camera.m_90583_() once");
        check((boolean) cWithinDist.invoke(null, testCam, 12.0, 64.0, -20.0, 10.0),
                "In-pass isWithinDistanceSq(within) must be true");
        check(!(boolean) cWithinDist.invoke(null, testCam, 100.0, 64.0, -20.0, 10.0),
                "In-pass isWithinDistanceSq(far) must be false");
        check(camPosCalls[0] == 2, "In-pass isWithinDistanceSq must NOT call camera.m_90583_() per particle");

        final AABB[] boxRef = {new AABB(9.5, 63.5, -25.5, 10.5, 64.5, -24.5)};
        Particle dummyParticle = new Particle(null, 10.0, 64.0, -25.0) {
            @Override
            public void m_5744_(com.mojang.blaze3d.vertex.VertexConsumer vc, Camera cam, float pt) {}
            @Override
            public net.minecraft.client.particle.ParticleRenderType m_7556_() { return null; }
            @Override
            public AABB m_107277_() { return boxRef[0]; }
        };
        boolean expVisible = (boolean) fIsVisible.invoke(passFrustum, boxRef[0]);
        check(((boolean) cVisibleInPass.invoke(null, dummyParticle)) == expVisible,
                "In-pass isParticleVisibleInPass must match Frustum.m_113029_ for visible box");
        boxRef[0] = new AABB(9.5, 63.5, 25.0, 10.5, 64.5, 26.0); // behind camera
        boolean expBehind = (boolean) fIsVisible.invoke(passFrustum, boxRef[0]);
        check(((boolean) cVisibleInPass.invoke(null, dummyParticle)) == expBehind,
                "In-pass isParticleVisibleInPass must match Frustum.m_113029_ for culled box");
        boxRef[0] = IForgeBlockEntity.INFINITE_EXTENT_AABB;
        check((boolean) cVisibleInPass.invoke(null, dummyParticle),
                "In-pass isParticleVisibleInPass must return true for INFINITE_EXTENT_AABB");

        // Nested re-entrancy must temporarily disable passActive and cleanly clear on outer exit
        boolean nested = (boolean) cBeginUnchecked.invoke(null, testCam, passFrustum);
        check(nested && !(boolean) fPassActive.get(null), "Nested render pass must disable hoisted fast path");
        cEndPass.invoke(null, nested);
        check(!(boolean) fPassActive.get(null), "After inner exit, passActive remains false until outer exit");
        cEndPass.invoke(null, entered);
        check(!(boolean) fPassActive.get(null), "After outer exit, passActive must be false");

        // Null frustum pass must never throw NPE
        boolean nullEntered = (boolean) cBeginUnchecked.invoke(null, testCam, null);
        check(!(boolean) cVisibleInPass.invoke(null, dummyParticle), "Null hoisted frustum must return false safely");
        cEndPass.invoke(null, nullEntered);

        // Custom Frustum subclass must delegate directly to subclass override (both direct and in-pass!)
        final boolean[] subclassCalled = {false};
        Frustum custom = new Frustum(new Matrix4f(), new Matrix4f().perspective(1.0f, 1.0f, 0.1f, 100.0f)) {
            @Override
            public boolean m_113029_(AABB aabb) {
                subclassCalled[0] = true;
                return false;
            }
        };
        check(!SubtleEffectsFastCompat.isAabbVisible(custom, IForgeBlockEntity.INFINITE_EXTENT_AABB),
                "Custom Frustum subclass override must be respected");
        check(subclassCalled[0], "Custom Frustum subclass m_113029_ must be invoked");
        subclassCalled[0] = false;
        boolean customPass = SubtleEffectsFastCompat.beginParticleRenderPassUnchecked(testCam, custom);
        check(!SubtleEffectsFastCompat.isParticleVisibleInPass(dummyParticle) && subclassCalled[0],
                "Custom Frustum subclass override must be respected inside active pass");
        SubtleEffectsFastCompat.endParticleRenderPass(customPass);

        // 2) PackRepository cache & automatic reload invalidation
        SubtleEffectsFastCompat.invalidatePackCache();
        String bcwpId = "mod/subtle_effects:resourcepacks/biome_color_water_particles";
        final boolean[] includeBcwp = {false};
        RepositorySource source = consumer -> {
            consumer.accept(dummyPack("vanilla"));
            if (includeBcwp[0]) {
                consumer.accept(dummyPack(bcwpId));
            }
        };
        PackRepository repo = new PackRepository(source);
        repo.m_10506_(); // reload
        repo.m_10509_(List.of("vanilla"));
        check(!SubtleEffectsFastCompat.isPackSelected(repo, bcwpId), "BCWP must be false before enabling");
        check(!SubtleEffectsFastCompat.isPackSelected(repo, bcwpId), "Cached BCWP must remain false");

        includeBcwp[0] = true;
        repo.m_10506_(); // reload with BCWP available
        repo.m_10509_(List.of("vanilla", bcwpId));
        check(SubtleEffectsFastCompat.isPackSelected(repo, bcwpId), "BCWP must invalidate and become true after reload/select");
        check(SubtleEffectsFastCompat.isPackSelected(repo, bcwpId), "Cached BCWP must remain true");

        repo.m_275853_(bcwpId); // removePack
        check(!SubtleEffectsFastCompat.isPackSelected(repo, bcwpId), "BCWP must invalidate and become false after removePack");

        repo.m_275855_(bcwpId); // addPack
        check(SubtleEffectsFastCompat.isPackSelected(repo, bcwpId), "BCWP must invalidate and become true after addPack");
        SubtleEffectsFastCompat.invalidatePackCache();
    }

    private static final PackSource NO_CLINIT_PACK_SOURCE = new PackSource() {
        @Override
        public Component m_10540_(Component name) {
            return name;
        }

        @Override
        public boolean m_245251_() {
            return false;
        }
    };

    private static Pack dummyPack(String id) {
        try {
            Pack.ResourcesSupplier supplier = name -> {
                throw new UnsupportedOperationException("not opened in smoke test");
            };
            Pack.Info info = new Pack.Info(null, 15, FeatureFlagSet.m_246902_());
            var ctor = Pack.class.getDeclaredConstructors()[0];
            ctor.setAccessible(true);
            return (Pack) ctor.newInstance(id, false, supplier, null, info, null,
                    Pack.Position.TOP, false, NO_CLINIT_PACK_SOURCE);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to construct dummy Pack", e);
        }
    }

    private static void testTarget1SingleQuadParticleZeroCi(BytecodeProbe fullProbe,
                                                            BytecodeProbe emptyProbe,
                                                            ClassLoader fullCl) {
        check(!SubtleEffectsPatcher.matchesSingleQuadParticle(emptyProbe),
                "SingleQuadParticleZeroCi must not match when absent");
        check(SubtleEffectsPatcher.matchesSingleQuadParticle(fullProbe),
                "SingleQuadParticleZeroCi must match Flerovium + Embeddium");

        // Build realistic woven SingleQuadParticle with BOTH Flerovium renderFast and Embeddium buildGeometryFast
        ClassNode sqp = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.SINGLE_QUAD_PARTICLE));
        ClassNode fleroviumMixin = fullProbe.findClass("com.moepus.flerovium.mixins.Particle.SingleQuadParticleMixin");
        ClassNode embeddiumMixin = fullProbe.findClass(
                "me.jellysquid.mods.sodium.mixin.features.render.particle.BillboardParticleMixin");
        check(fleroviumMixin != null && embeddiumMixin != null, "Missing Flerovium or Embeddium particle mixin");

        // Copy helper fields/methods needed by renderFast & buildGeometryFast so ClassNode is self-consistent
        sqp.fields.add(new FieldNode(ACC_PRIVATE, "flerovium$lastTick", "I", null, null));
        sqp.fields.add(new FieldNode(ACC_PRIVATE, "flerovium$cachedLight", "I", null, null));
        MethodNode cachedLight = cloneMethod(findMethod(fleroviumMixin, "flerovium$getLightColorCached",
                "(FLnet/minecraft/client/Camera;)I"), "flerovium$getLightColorCached", sqp.name, fleroviumMixin.name);
        sqp.methods.add(cachedLight);
        MethodNode writeVertex = cloneMethod(findMethod(embeddiumMixin, "writeVertex",
                "(JLorg/joml/Quaternionf;FFFFFFFIIF)V"), "writeVertex", sqp.name, embeddiumMixin.name);
        sqp.methods.add(writeVertex);

        MethodNode renderFast = cloneMethod(findMethod(fleroviumMixin, "renderFast",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;FL" + CI_INTERNAL + ";)V"),
                "handler$zz1000$renderFast", sqp.name, fleroviumMixin.name);
        renderFast.access = ACC_PRIVATE;
        annotateMixinMerged(renderFast, "com.moepus.flerovium.mixins.Particle.SingleQuadParticleMixin");
        sqp.methods.add(renderFast);

        MethodNode buildFast = cloneMethod(findMethod(embeddiumMixin, "buildGeometryFast",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;FL" + CI_INTERNAL + ";)V"),
                "handler$zz2000$buildGeometryFast", sqp.name, embeddiumMixin.name);
        buildFast.access = ACC_PRIVATE;
        annotateMixinMerged(buildFast, "me.jellysquid.mods.sodium.mixin.features.render.particle.BillboardParticleMixin");
        sqp.methods.add(buildFast);

        MethodNode render = findMethod(sqp, "m_5744_",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V");
        int embeddiumCiSlot = Math.max(render.maxLocals, 20);
        render.maxLocals = embeddiumCiSlot + 1;
        int fleroviumCiSlot = render.maxLocals;
        render.maxLocals = fleroviumCiSlot + 1;
        injectHeadSqpCi(render, sqp.name, buildFast.name, embeddiumCiSlot);
        injectHeadSqpCi(render, sqp.name, renderFast.name, fleroviumCiSlot);

        check(countNew(render, CI_INTERNAL) == 2, "Expected 2 CallbackInfo allocations before patching");
        int stripped = SubtleEffectsPatcher.patchSingleQuadParticle(sqp);
        check(stripped == 2, "Expected both Flerovium and Embeddium CI allocations stripped, got " + stripped);
        check(countNew(render, CI_INTERNAL) == 0, "Zero CallbackInfo allocations must remain in SingleQuadParticle.m_5744_");
        verifyWritesCleanly(sqp, fullCl);

        // Structure mismatch fallback: handler with mixed cancel state must NOT be stripped
        ClassNode badSqp = cloneClass(fullProbe.findClass(SubtleEffectsPatcher.SINGLE_QUAD_PARTICLE));
        MethodNode badHandler = new MethodNode(ACC_PRIVATE, "handler$zz3000$renderFast",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;FL" + CI_INTERNAL + ";)V",
                null, null);
        annotateMixinMerged(badHandler, "com.moepus.flerovium.mixins.Particle.SingleQuadParticleMixin");
        LabelNode join = new LabelNode();
        badHandler.instructions.add(new VarInsnNode(ALOAD, 1));
        badHandler.instructions.add(new JumpInsnNode(IFNULL, join));
        badHandler.instructions.add(new VarInsnNode(ALOAD, 4));
        badHandler.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, CI_INTERNAL, "cancel", "()V", false));
        badHandler.instructions.add(join);
        badHandler.instructions.add(new InsnNode(RETURN)); // MIXED state at RETURN!
        badSqp.methods.add(badHandler);
        MethodNode badRender = findMethod(badSqp, "m_5744_",
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V");
        int badCiSlot = Math.max(badRender.maxLocals, 20);
        badRender.maxLocals = badCiSlot + 1;
        injectHeadSqpCi(badRender, badSqp.name, badHandler.name, badCiSlot);
        check(SubtleEffectsPatcher.patchSingleQuadParticle(badSqp) == 0,
                "Handler with mixed cancel state at RETURN must be rejected cleanly");
        check(countNew(badRender, CI_INTERNAL) == 1, "Unpatched CI must stay intact on mismatch");
    }

    private static void injectHeadSqpCi(MethodNode render, String owner, String handlerName, int ciSlot) {
        LabelNode resume = new LabelNode();
        InsnList head = new InsnList();
        head.add(new TypeInsnNode(NEW, CI_INTERNAL));
        head.add(new InsnNode(DUP));
        head.add(new LdcInsnNode("m_5744_"));
        head.add(new InsnNode(ICONST_1));
        head.add(new MethodInsnNode(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
        head.add(new VarInsnNode(ASTORE, ciSlot));
        head.add(new VarInsnNode(ALOAD, 0));
        head.add(new VarInsnNode(ALOAD, 1));
        head.add(new VarInsnNode(ALOAD, 2));
        head.add(new VarInsnNode(FLOAD, 3));
        head.add(new VarInsnNode(ALOAD, ciSlot));
        head.add(new MethodInsnNode(INVOKESPECIAL, owner, handlerName,
                "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;FL" + CI_INTERNAL + ";)V", false));
        head.add(new VarInsnNode(ALOAD, ciSlot));
        head.add(new MethodInsnNode(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z", false));
        head.add(new JumpInsnNode(IFEQ, resume));
        head.add(new InsnNode(RETURN));
        head.add(resume);
        render.instructions.insert(head);
    }

    private static void testTarget2ChunkMeshingAndFluidRenderer(BytecodeProbe fullProbe,
                                                                BytecodeProbe emptyProbe,
                                                                ClassLoader fullCl) {
        check(!ChunkMeshingCirPatcher.matchesMeshingTask(emptyProbe), "MeshingTask must not match when absent");
        check(!ChunkMeshingCirPatcher.matchesFluidRenderer(emptyProbe), "FluidRenderer must not match when absent");
        check(ChunkMeshingCirPatcher.matchesMeshingTask(fullProbe), "MeshingTask must match Embeddium");
        check(ChunkMeshingCirPatcher.matchesFluidRenderer(fullProbe), "FluidRenderer must match Embeddium");

        // 1) Weave ALL 4 real Mekalus MixinChunkRenderRebuildTask handlers into real ChunkBuilderMeshingTask.execute
        ClassNode task = cloneClass(fullProbe.findClass(ChunkMeshingCirPatcher.MESHING_TASK));
        ClassNode mekalusMixin = fullProbe.findClass(
                "net.irisshaders.iris.compat.sodium.mixin.block_id.MixinChunkRenderRebuildTask");
        check(mekalusMixin != null, "Missing Mekalus MixinChunkRenderRebuildTask");

        // Copy vertices field used by iris$setLocalPos
        task.fields.add(new FieldNode(ACC_PRIVATE | ACC_FINAL, "vertices",
                "[Lme/jellysquid/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;", null, null));

        String[] mekalusNames = {
                "iris$setLocalPos", "iris$wrapGetBlockLayer", "iris$wrapGetFluidLayer", "iris$resetContext"
        };
        List<MethodNode> mergedHandlers = new ArrayList<>();
        for (int i = 0; i < mekalusNames.length; i++) {
            String name = mekalusNames[i];
            MethodNode src = mekalusMixin.methods.stream().filter(m -> name.equals(m.name)).findFirst().orElseThrow();
            MethodNode merged = cloneMethod(src, "handler$mk00" + i + "$" + name, task.name, mekalusMixin.name);
            annotateMixinMerged(merged, "net.irisshaders.iris.compat.sodium.mixin.block_id.MixinChunkRenderRebuildTask");
            task.methods.add(merged);
            mergedHandlers.add(merged);
        }

        MethodNode execute = task.methods.stream()
                .filter(m -> "execute".equals(m.name) && m.desc.endsWith("ChunkBuildOutput;"))
                .findFirst().orElseThrow();

        // Inject the 4 handlers at their exact real target instructions in execute:
        //  0: before BlockState.m_60799_() (inline-on-stack CIR + 18 captured locals)
        //  1: before BlockModelShaper.m_110893_ (inline-on-stack CIR + 18 captured locals)
        //  2: before FluidRenderer.render (ASTORE/ALOAD stored-local CIR + 19 captured locals — tests Pattern B too!)
        //  3: before BlockState.m_155947_() (inline-on-stack CIR, 0 captured locals)
        insertMeshingHandlerCall(execute, task.name, mergedHandlers.get(0), "m_60799_", false, -1, 18);
        insertMeshingHandlerCall(execute, task.name, mergedHandlers.get(1), "m_110893_", false, -1, 18);
        insertMeshingHandlerCall(execute, task.name, mergedHandlers.get(2), "render", true, 30, 19);
        insertMeshingHandlerCall(execute, task.name, mergedHandlers.get(3), "m_155947_", false, -1, 0);

        check(countNew(execute, CIR_INTERNAL) == 4, "Expected 4 Mekalus CIR allocations before patching");
        check(countNew(execute, "net/minecraft/client/renderer/chunk/VisGraph") == 1,
                "Expected 1 new VisGraph() allocation before patching");
        int stripped = ChunkMeshingCirPatcher.patchMeshingTask(task);
        check(stripped == 4, "Expected all 4 Mekalus CIR allocations eliminated, got " + stripped);
        check(countNew(execute, CIR_INTERNAL) == 0, "Zero CIR allocations must remain in ChunkBuilderMeshingTask.execute");
        check(countNew(execute, "net/minecraft/client/renderer/chunk/VisGraph") == 0,
                "new VisGraph() must be replaced with ChunkMeshingFastCompat.borrowVisGraph()");
        verifyWritesCleanly(task, fullCl);

        // Safety check: a handler that READS cir OR is cancellable (ICONST_1) MUST NOT be stripped!
        ClassNode guardedTask = cloneClass(fullProbe.findClass(ChunkMeshingCirPatcher.MESHING_TASK));
        MethodNode readerHandler = new MethodNode(ACC_PRIVATE, "handler$safe00$usesCir",
                "(Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildContext;"
                        + "Lme/jellysquid/mods/sodium/client/util/task/CancellationToken;"
                        + "L" + CIR_INTERNAL + ";)V", null, null);
        annotateMixinMerged(readerHandler, "com.example.SafeMixin");
        readerHandler.instructions.add(new VarInsnNode(ALOAD, 3));
        readerHandler.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INTERNAL, "getId", "()Ljava/lang/String;", false));
        readerHandler.instructions.add(new InsnNode(POP));
        readerHandler.instructions.add(new InsnNode(RETURN));
        guardedTask.methods.add(readerHandler);
        MethodNode guardedExec = guardedTask.methods.stream()
                .filter(m -> "execute".equals(m.name) && m.desc.endsWith("ChunkBuildOutput;"))
                .findFirst().orElseThrow();
        insertMeshingHandlerCall(guardedExec, guardedTask.name, readerHandler, "m_155947_", false, -1, 0);
        check(ChunkMeshingCirPatcher.patchMeshingTask(guardedTask) == 0,
                "Handler reading CIR must never be stripped");
        check(countNew(guardedExec, CIR_INTERNAL) == 1, "Used CIR must remain intact");

        // 2) FluidRenderer zero-alloc rewrites on real Embeddium FluidRenderer (all 4 sites incl. :311 m_76171_)
        ClassNode fluid = cloneClass(fullProbe.findClass(ChunkMeshingCirPatcher.FLUID_RENDERER));
        int fluidPatched = ChunkMeshingCirPatcher.patchFluidRenderer(fluid);
        check(fluidPatched == 4, "Expected all 4 FluidRenderer sites patched, got " + fluidPatched);

        MethodNode fluidHeight = findMethod(fluid, "fluidHeight",
                "(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;"
                        + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)F");
        for (AbstractInsnNode n : fluidHeight.instructions) {
            check(!(n instanceof MethodInsnNode mi && "m_7494_".equals(mi.name)),
                    "fluidHeight must not call BlockPos.above() (m_7494_) after patching");
        }
        MethodNode fluidRender = findMethod(fluid, "render",
                "(Lme/jellysquid/mods/sodium/client/world/WorldSlice;Lnet/minecraft/world/level/material/FluidState;"
                        + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;"
                        + "Lme/jellysquid/mods/sodium/client/render/chunk/compile/ChunkBuildBuffers;)V");
        check(countNew(fluidRender, "net/minecraft/core/BlockPos$MutableBlockPos") == 0,
                "FluidRenderer.render must not allocate MutableBlockPos after patching");
        for (AbstractInsnNode n : fluidRender.instructions) {
            check(!(n instanceof MethodInsnNode mi && "m_76179_".equals(mi.name)),
                    "FluidRenderer.render must route FluidState.m_76179_ through ChunkMeshingFastCompat.getFluidFlow");
            check(!(n instanceof MethodInsnNode mi && "m_76171_".equals(mi.name)),
                    "FluidRenderer.render must route FluidState.m_76171_ through ChunkMeshingFastCompat.shouldRenderBackwardUpFace");
        }
        verifyWritesCleanly(fluid, fullCl);

        // 3) VisGraph zero-alloc patch + 100-chunk bit-exact VisibilitySet parity test
        check(!ChunkMeshingCirPatcher.matchesVisGraph(emptyProbe), "VisGraph must not match when absent");
        check(ChunkMeshingCirPatcher.matchesVisGraph(fullProbe), "VisGraph must match vanilla VisGraph");
        ClassNode vgNode = cloneClass(fullProbe.findClass(ChunkMeshingCirPatcher.VIS_GRAPH));
        check(ChunkMeshingCirPatcher.patchVisGraph(vgNode), "VisGraph.m_112958_ must patch cleanly");
        verifyWritesCleanly(vgNode, fullCl);

        Field edgesField;
        int[] edges;
        try {
            edgesField = VisGraph.class.getDeclaredField("f_112954_");
            edgesField.setAccessible(true);
            edges = (int[]) edgesField.get(null);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to read VisGraph.f_112954_", e);
        }
        Random vgRng = new Random(0xBEEF2025L);
        Direction[] dirs = Direction.values();
        for (int trial = 0; trial < 100; trial++) {
            VisGraph vanillaVg = new VisGraph();
            BitSet fastBits = new BitSet(4096);
            int empty = 4096;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            double fillProb = (trial == 0) ? 0.0 : (trial == 1) ? 1.0 : (trial == 2) ? 0.04 : (0.15 + vgRng.nextDouble() * 0.75);
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        boolean opaque = (trial == 3)
                                ? (x == 7 && !(y == 3 && z == 4)) // dividing wall with 1 pinhole
                                : (vgRng.nextDouble() < fillProb);
                        if (opaque) {
                            pos.m_122178_(x, y, z);
                            vanillaVg.m_112971_(pos);
                            int idx = x | (z << 4) | (y << 8);
                            if (!fastBits.get(idx)) {
                                fastBits.set(idx, true);
                                empty--;
                            }
                        }
                    }
                }
            }
            VisibilitySet expected = vanillaVg.m_112958_();
            VisibilitySet actual = ChunkMeshingFastCompat.resolveVisGraph(fastBits, empty, edges);
            for (Direction d1 : dirs) {
                for (Direction d2 : dirs) {
                    check(expected.m_112983_(d1, d2) == actual.m_112983_(d1, d2),
                            "VisGraph parity mismatch at trial=" + trial + " " + d1 + "->" + d2);
                }
            }
        }

        // 4) Runtime check on ChunkMeshingFastCompat reusable worker scratch pos
        var scratch1 = ChunkMeshingFastCompat.borrowFluidScratchPos();
        scratch1.m_122178_(12, 34, 56);
        var scratch2 = ChunkMeshingFastCompat.borrowFluidScratchPos();
        check(scratch1 == scratch2, "borrowFluidScratchPos must reuse the same ThreadLocal MutableBlockPos");
        check(scratch2.m_123341_() == 0 && scratch2.m_123342_() == 0 && scratch2.m_123343_() == 0,
                "borrowFluidScratchPos must reset coordinates to (0,0,0) matching new MutableBlockPos()");
    }

    private static void insertMeshingHandlerCall(MethodNode execute, String owner, MethodNode handler,
                                                 String anchorMethodName, boolean storeLocal, int cirSlot,
                                                 int capturedCount) {
        AbstractInsnNode anchor = null;
        for (AbstractInsnNode n : execute.instructions) {
            if (n instanceof MethodInsnNode mi && anchorMethodName.equals(mi.name)) {
                anchor = n;
                // Find the start of the statement for cleaner stack height (previous line/label or right before receiver load)
                break;
            }
        }
        check(anchor != null, "Anchor method not found in execute: " + anchorMethodName);
        // Walk back to the statement's receiver load so stack is empty at injection point
        AbstractInsnNode point = anchor;
        while (point.getPrevious() != null && !(point.getPrevious() instanceof LabelNode)
                && point.getPrevious().getOpcode() != POP
                && point.getPrevious().getOpcode() != ASTORE
                && point.getPrevious().getOpcode() != IFNE
                && point.getPrevious().getOpcode() != IF_ACMPNE) {
            point = point.getPrevious();
        }
        InsnList call = new InsnList();
        if (storeLocal) {
            call.add(new TypeInsnNode(NEW, CIR_INTERNAL));
            call.add(new InsnNode(DUP));
            call.add(new LdcInsnNode("execute"));
            call.add(new InsnNode(ICONST_0));
            call.add(new MethodInsnNode(INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
            call.add(new VarInsnNode(ASTORE, cirSlot));
        }
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        if (storeLocal) {
            call.add(new VarInsnNode(ALOAD, cirSlot));
        } else {
            call.add(new TypeInsnNode(NEW, CIR_INTERNAL));
            call.add(new InsnNode(DUP));
            call.add(new LdcInsnNode("execute"));
            call.add(new InsnNode(ICONST_0));
            call.add(new MethodInsnNode(INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
        }
        if (capturedCount >= 18) {
            call.add(new VarInsnNode(ALOAD, 3));
            call.add(new VarInsnNode(ALOAD, 4));
            call.add(new VarInsnNode(ALOAD, 5));
            call.add(new VarInsnNode(ALOAD, 6));
            call.add(new VarInsnNode(ALOAD, 7));
            call.add(new VarInsnNode(ILOAD, 8));
            call.add(new VarInsnNode(ILOAD, 9));
            call.add(new VarInsnNode(ILOAD, 10));
            call.add(new VarInsnNode(ILOAD, 11));
            call.add(new VarInsnNode(ILOAD, 12));
            call.add(new VarInsnNode(ILOAD, 13));
            call.add(new VarInsnNode(ALOAD, 14));
            call.add(new VarInsnNode(ALOAD, 15));
            call.add(new VarInsnNode(ALOAD, 16));
            call.add(new VarInsnNode(ILOAD, 17));
            call.add(new VarInsnNode(ILOAD, 18));
            call.add(new VarInsnNode(ILOAD, 19));
            call.add(new VarInsnNode(ALOAD, 20));
        }
        if (capturedCount >= 19) {
            call.add(new VarInsnNode(ALOAD, 21));
        }
        call.add(new MethodInsnNode(INVOKESPECIAL, owner, handler.name, handler.desc, false));
        execute.instructions.insertBefore(point, call);
    }

    @SuppressWarnings("unchecked")
    private static void testTarget3aBiomeClimateBoxing(BytecodeProbe fullProbe,
                                                       BytecodeProbe emptyProbe,
                                                       ClassLoader fullCl) throws Exception {
        check(!BiomeClimateBoxingPatcher.matchesClimateManager(emptyProbe), "BiomeClimate must not match when absent");
        check(!BiomeClimateBoxingPatcher.matchesBiomeBaseTemp(emptyProbe), "BiomeBaseTemp must not match when absent");
        check(BiomeClimateBoxingPatcher.matchesClimateManager(fullProbe), "BiomeClimate must match EclipticSeasons");
        check(BiomeClimateBoxingPatcher.matchesBiomeBaseTemp(fullProbe), "BiomeBaseTemp must match EclipticSeasons");

        // Structure mismatch fallback
        ClassNode mutatedBcm = cloneClass(fullProbe.findClass(BiomeClimateBoxingPatcher.CLIMATE_MANAGER));
        MethodNode mutGetDef = findMethod(mutatedBcm, "getDefaultTemperature",
                "(Lnet/minecraft/world/level/biome/Biome;Z)F");
        mutGetDef.instructions.insert(new InsnNode(NOP));
        for (AbstractInsnNode n : mutGetDef.instructions) {
            if (n instanceof MethodInsnNode mi && "getOrDefault".equals(mi.name)) {
                mi.name = "changedGet";
            }
        }
        check(BiomeClimateBoxingPatcher.patchClimateManager(mutatedBcm) == 0,
                "Mutated BiomeClimateManager must skip cleanly");

        // Real BiomeClimateManager patch + zero Float.valueOf + LIVE execution
        ClassNode bcm = cloneClass(fullProbe.findClass(BiomeClimateBoxingPatcher.CLIMATE_MANAGER));
        int bcmPatched = BiomeClimateBoxingPatcher.patchClimateManager(bcm);
        check(bcmPatched == 2, "Expected both getDefaultTemperature and agent$GetBaseTemperature patched, got " + bcmPatched);
        for (String name : List.of("getDefaultTemperature", "agent$GetBaseTemperature")) {
            MethodNode m = bcm.methods.stream().filter(x -> name.equals(x.name)).findFirst().orElseThrow();
            for (AbstractInsnNode n : m.instructions) {
                check(!(n instanceof MethodInsnNode mi && "java/lang/Float".equals(mi.owner) && "valueOf".equals(mi.name)),
                        "Method " + name + " must not call Float.valueOf after patching");
            }
        }
        byte[] bcmBytes = writeBytes(bcm, fullCl);
        Class<?> bcmCls = defineIsolated(fullCl, BiomeClimateBoxingPatcher.CLIMATE_MANAGER, bcmBytes);
        Map<Object, Float> tempMap = (Map<Object, Float>) bcmCls.getField("BIOME_DEFAULT_TEMPERATURE_MAP").get(null);
        Method getDef = bcmCls.getMethod("getDefaultTemperature", net.minecraft.world.level.biome.Biome.class, boolean.class);
        Method agentGet = bcmCls.getMethod("agent$GetBaseTemperature", net.minecraft.world.level.biome.Biome.class);

        // Missing key -> exact 0.598f + cached boxed Float identity
        float missPrimitive = (float) getDef.invoke(null, null, true);
        Float missBoxed1 = (Float) agentGet.invoke(null, (Object) null);
        Float missBoxed2 = (Float) agentGet.invoke(null, (Object) null);
        check(missPrimitive == 0.598F, "Missing biome must return 0.598F, got " + missPrimitive);
        check(missBoxed1 == missBoxed2 && missBoxed1.floatValue() == 0.598F,
                "Missing biome boxed Float must reuse cached constant without allocation");

        // Present key -> exact Float identity returned without re-boxing, and clearing invalidates immediately
        Float customVal = Float.valueOf(0.85F);
        tempMap.put(null, customVal);
        check((float) getDef.invoke(null, null, false) == 0.85F, "Present biome must return mapped float");
        check(agentGet.invoke(null, (Object) null) == customVal,
                "agent$GetBaseTemperature must return exact mapped Float instance (zero re-boxing)");
        tempMap.clear();
        check((float) getDef.invoke(null, null, true) == 0.598F, "Cleared map must immediately revert to default");

        // Real Biome.m_47554_() + woven MixinBiome.eclipticseasons$getBaseTemperature
        ClassNode biome = cloneClass(fullProbe.findClass(BiomeClimateBoxingPatcher.BIOME));
        ClassNode mixinBiome = fullProbe.findClass(BiomeClimateBoxingPatcher.MIXIN_BIOME);
        MethodNode srcHandler = findMethod(mixinBiome, "eclipticseasons$getBaseTemperature",
                "(L" + CIR_INTERNAL + ";)V");
        MethodNode mergedHandler = cloneMethod(srcHandler, "handler$ec000$eclipticseasons$getBaseTemperature",
                biome.name, mixinBiome.name);
        annotateMixinMerged(mergedHandler, BiomeClimateBoxingPatcher.MIXIN_BIOME);
        biome.methods.add(mergedHandler);

        MethodNode getBaseTemp = findMethod(biome, "m_47554_", "()F");
        LabelNode resume = new LabelNode();
        InsnList cirHead = new InsnList();
        cirHead.add(new TypeInsnNode(NEW, CIR_INTERNAL));
        cirHead.add(new InsnNode(DUP));
        cirHead.add(new LdcInsnNode("m_47554_"));
        cirHead.add(new InsnNode(ICONST_1));
        cirHead.add(new MethodInsnNode(INVOKESPECIAL, CIR_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
        cirHead.add(new VarInsnNode(ASTORE, 1));
        cirHead.add(new VarInsnNode(ALOAD, 0));
        cirHead.add(new VarInsnNode(ALOAD, 1));
        cirHead.add(new MethodInsnNode(INVOKEVIRTUAL, biome.name, mergedHandler.name, mergedHandler.desc, false));
        cirHead.add(new VarInsnNode(ALOAD, 1));
        cirHead.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INTERNAL, "isCancelled", "()Z", false));
        cirHead.add(new JumpInsnNode(IFEQ, resume));
        cirHead.add(new VarInsnNode(ALOAD, 1));
        cirHead.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INTERNAL, "getReturnValueF", "()F", false));
        cirHead.add(new InsnNode(FRETURN));
        cirHead.add(resume);
        getBaseTemp.instructions.insert(cirHead);

        check(countNew(getBaseTemp, CIR_INTERNAL) == 1, "Expected 1 CIR in Biome.m_47554_ before patch");
        check(BiomeClimateBoxingPatcher.patchBiomeBaseTemp(biome), "Biome.m_47554_ must patch cleanly");
        check(countNew(getBaseTemp, CIR_INTERNAL) == 0, "Zero CIR must remain in Biome.m_47554_");
        verifyWritesCleanly(biome, fullCl);
    }

    @SuppressWarnings("unchecked")
    private static void testTarget3bPoseStackPooling(BytecodeProbe fullProbe,
                                                     BytecodeProbe emptyProbe,
                                                     ClassLoader fullCl) throws Exception {
        check(!PoseStackPoolPatcher.matches(emptyProbe), "PoseStackPoolPatcher must not match empty probe");
        check(PoseStackPoolPatcher.matches(fullProbe), "PoseStackPoolPatcher must match vanilla PoseStack");

        // 1) Vanilla PoseStack path (without Embeddium): patch, load, and execute!
        ClassNode vanillaPs = cloneClass(fullProbe.findClass(PoseStackPoolPatcher.POSE_STACK));
        check(PoseStackPoolPatcher.patch(vanillaPs), "Vanilla PoseStack must patch cleanly");
        byte[] vanillaBytes = writeBytes(vanillaPs, fullCl);
        ClassLoader vanillaTestCl = poseStackLoader(fullCl, vanillaBytes);

        Class<?> psCls = vanillaTestCl.loadClass("com.mojang.blaze3d.vertex.PoseStack");
        Object ps = psCls.getConstructor().newInstance();
        Method push = psCls.getMethod("m_85836_");
        Method pop = psCls.getMethod("m_85849_");
        Method last = psCls.getMethod("m_85850_");
        Method translate = psCls.getMethod("m_252880_", float.class, float.class, float.class);
        Class<?> poseCls = vanillaTestCl.loadClass("com.mojang.blaze3d.vertex.PoseStack$Pose");
        Method getPoseMat = poseCls.getMethod("m_252922_");
        Method getNormMat = poseCls.getMethod("m_252943_");

        Object root = last.invoke(ps);
        push.invoke(ps);
        translate.invoke(ps, 1.0f, 2.0f, 3.0f);
        Object firstChild = last.invoke(ps);
        check(firstChild != root, "Pushed Pose must be distinct from root");
        Matrix4f mFirst = new Matrix4f((Matrix4f) getPoseMat.invoke(firstChild));
        check(mFirst.m30() == 1.0f && mFirst.m31() == 2.0f && mFirst.m32() == 3.0f, "Child translate failed");
        pop.invoke(ps);

        // Next push MUST reuse exact Pose instance AND reset its matrices to parent (root = identity)!
        push.invoke(ps);
        Object reusedChild = last.invoke(ps);
        check(reusedChild == firstChild, "Vanilla PoseStack pool must reuse popped Pose instance");
        Matrix4f mReused = (Matrix4f) getPoseMat.invoke(reusedChild);
        check(mReused.m30() == 0.0f && mReused.m31() == 0.0f && mReused.m32() == 0.0f,
                "Reused Pose must strictly copy parent Matrix4f (no stale translation)");
        Matrix3f nReused = (Matrix3f) getNormMat.invoke(reusedChild);
        check(nReused.m00() == 1.0f && nReused.m11() == 1.0f && nReused.m22() == 1.0f,
                "Reused Pose must strictly copy parent Matrix3f");
        pop.invoke(ps);

        // Bounded cap test: push 80 deep, pop 80 -> pool top must cap strictly at 64!
        for (int i = 0; i < 80; i++) push.invoke(ps);
        for (int i = 0; i < 80; i++) pop.invoke(ps);
        Field topField = psCls.getDeclaredField("stannum$posePoolTop");
        topField.setAccessible(true);
        check(topField.getInt(ps) == PoseStackPoolCompat.MAX_POOL_SIZE,
                "Vanilla pool must cap strictly at " + PoseStackPoolCompat.MAX_POOL_SIZE + ", got " + topField.getInt(ps));
        check(PoseStackPoolCompat.allocatePool().length == PoseStackPoolCompat.MAX_POOL_SIZE,
                "PoseStackPoolCompat.allocatePool length must match MAX_POOL_SIZE");

        // 2) Embeddium MatrixStackMixin path: merge real MatrixStackMixin into PoseStack, patch, load, execute!
        ClassNode embPs = cloneClass(fullProbe.findClass(PoseStackPoolPatcher.POSE_STACK));
        ClassNode matrixMixin = fullProbe.findClass("me.jellysquid.mods.sodium.mixin.core.render.MatrixStackMixin");
        check(matrixMixin != null, "Missing Embeddium MatrixStackMixin");
        mergeEmbeddiumMatrixStack(embPs, matrixMixin);

        check(PoseStackPoolPatcher.patch(embPs), "Embeddium-merged PoseStack must patch cleanly");
        byte[] embBytes = writeBytes(embPs, fullCl);
        ClassLoader embTestCl = poseStackLoader(fullCl, embBytes);
        Class<?> epsCls = embTestCl.loadClass("com.mojang.blaze3d.vertex.PoseStack");
        Object eps = epsCls.getConstructor().newInstance();
        Method epush = epsCls.getMethod("m_85836_");
        Method epop = epsCls.getMethod("m_85849_");
        Method elast = epsCls.getMethod("m_85850_");
        Method etranslate = epsCls.getMethod("m_252880_", float.class, float.class, float.class);
        Method esetCache = epsCls.getMethod("embeddium$setCachingEnabled", boolean.class);
        Class<?> eposeCls = embTestCl.loadClass("com.mojang.blaze3d.vertex.PoseStack$Pose");
        Method egetMat = eposeCls.getMethod("m_252922_");

        // Pooling active immediately with default cacheEnabled == 0!
        epush.invoke(eps);
        etranslate.invoke(eps, 5.0f, 6.0f, 7.0f);
        Object eChild1 = elast.invoke(eps);
        epop.invoke(eps);
        epush.invoke(eps);
        Object eChild2 = elast.invoke(eps);
        check(eChild2 == eChild1, "Embeddium PoseStack must reuse Pose even when cacheEnabled == 0");
        Matrix4f em2 = (Matrix4f) egetMat.invoke(eChild2);
        check(em2.m30() == 0.0f && em2.m31() == 0.0f && em2.m32() == 0.0f,
                "Embeddium reused Pose must reset matrix to parent");
        epop.invoke(eps);

        // Explicit opt-out (cacheEnabled becomes -1) disables caching cleanly
        esetCache.invoke(eps, false);
        epush.invoke(eps);
        Object uncached = elast.invoke(eps);
        check(uncached != eChild1, "Explicit negative cacheEnabled must bypass cache and allocate fresh Pose");
        epop.invoke(eps);
        esetCache.invoke(eps, true); // back to 0

        // Bounded cap test: push 80, pop 80 -> Embeddium cache Deque must cap strictly at 64!
        for (int i = 0; i < 80; i++) epush.invoke(eps);
        for (int i = 0; i < 80; i++) epop.invoke(eps);
        Field cacheField = epsCls.getDeclaredField("cache");
        cacheField.setAccessible(true);
        Deque<?> cacheDeque = (Deque<?>) cacheField.get(eps);
        check(cacheDeque.size() == PoseStackPoolCompat.MAX_POOL_SIZE,
                "Embeddium PoseStack cache must cap strictly at 64, got " + cacheDeque.size());
    }

    private static ClassLoader poseStackLoader(ClassLoader parent, byte[] patched) throws Exception {
        String stack = PoseStackPoolPatcher.POSE_STACK;
        String render = "com.mojang.blaze3d.systems.RenderSystem";
        Map<String, byte[]> classes = new HashMap<>();
        classes.put(stack, patched);
        for (String name : List.of(stack + "$Pose", render, render + "$AutoStorageIndexBuffer",
                render + "$AutoStorageIndexBuffer$IndexGenerator")) {
            try (var in = parent.getResourceAsStream(name.replace('.', '/') + ".class")) {
                classes.put(name, in.readAllBytes());
            }
        }
        ClassLoader loader = defineMap(parent, classes);
        Object camera = loader.loadClass(render).getMethod("getModelViewStack").invoke(null);
        Class<?> type = camera.getClass();
        Method push = type.getMethod("m_85836_"), pop = type.getMethod("m_85849_"), last = type.getMethod("m_85850_");
        push.invoke(camera);
        Object saved = last.invoke(camera);
        pop.invoke(camera);
        push.invoke(camera);
        check(last.invoke(camera) != saved, "Model-view push overwrote a retained camera pose");
        pop.invoke(camera);
        return loader;
    }

    private static void mergeEmbeddiumMatrixStack(ClassNode poseStack, ClassNode matrixMixin) {
        poseStack.interfaces.add("org/embeddedt/embeddium/render/matrix_stack/CachingPoseStack");
        poseStack.fields.add(new FieldNode(ACC_PRIVATE | ACC_FINAL, "cache", "Ljava/util/Deque;", null, null));
        poseStack.fields.add(new FieldNode(ACC_PRIVATE, "cacheEnabled", "I", null, null));

        // Initialize this.cache = new ArrayDeque<>() inside PoseStack.<init>()
        MethodNode ctor = findMethod(poseStack, "<init>", "()V");
        AbstractInsnNode ret = null;
        for (AbstractInsnNode n : ctor.instructions) {
            if (n.getOpcode() == RETURN) {
                ret = n;
                break;
            }
        }
        InsnList initCache = new InsnList();
        initCache.add(new VarInsnNode(ALOAD, 0));
        initCache.add(new TypeInsnNode(NEW, "java/util/ArrayDeque"));
        initCache.add(new InsnNode(DUP));
        initCache.add(new MethodInsnNode(INVOKESPECIAL, "java/util/ArrayDeque", "<init>", "()V", false));
        initCache.add(new FieldInsnNode(PUTFIELD, poseStack.name, "cache", "Ljava/util/Deque;"));
        initCache.add(new VarInsnNode(ALOAD, 0));
        initCache.add(new InsnNode(ICONST_0));
        initCache.add(new FieldInsnNode(PUTFIELD, poseStack.name, "cacheEnabled", "I"));
        ctor.instructions.insertBefore(ret, initCache);

        // Overwrite m_85836_, m_85849_, and add embeddium$setCachingEnabled from MatrixStackMixin
        poseStack.methods.removeIf(m -> "m_85836_".equals(m.name) || "m_85849_".equals(m.name));
        for (String name : List.of("m_85836_", "m_85849_", "embeddium$setCachingEnabled")) {
            MethodNode src = matrixMixin.methods.stream().filter(m -> name.equals(m.name)).findFirst().orElseThrow();
            poseStack.methods.add(cloneMethod(src, name, poseStack.name, matrixMixin.name));
        }
    }

    private static void testTarget3cBooleanStateZeroCi(BytecodeProbe fullProbe,
                                                       BytecodeProbe emptyProbe,
                                                       ClassLoader fullCl) {
        check(!BooleanStateCirPatcher.matches(emptyProbe), "BooleanStateCirPatcher must not match empty probe");
        check(BooleanStateCirPatcher.matches(fullProbe), "BooleanStateCirPatcher must match MC + Mekalus");

        ClassNode bs = cloneClass(fullProbe.findClass(BooleanStateCirPatcher.BOOLEAN_STATE));
        ClassNode mixinBs = fullProbe.findClass(BooleanStateCirPatcher.MIXIN_BOOLEAN_STATE);
        check(mixinBs != null, "Missing Mekalus MixinBooleanState");

        bs.fields.add(new FieldNode(ACC_PRIVATE, "stateUnknown", "Z", null, null));
        MethodNode srcHandler = findMethod(mixinBs, "iris$setUnknownState", "(ZL" + CI_INTERNAL + ";)V");
        MethodNode mergedHandler = cloneMethod(srcHandler, "handler$mk000$iris$setUnknownState", bs.name, mixinBs.name);
        annotateMixinMerged(mergedHandler, BooleanStateCirPatcher.MIXIN_BOOLEAN_STATE);
        bs.methods.add(mergedHandler);

        MethodNode setEnabled = findMethod(bs, "m_84590_", "(Z)V");
        LabelNode resume = new LabelNode();
        InsnList ciHead = new InsnList();
        ciHead.add(new TypeInsnNode(NEW, CI_INTERNAL));
        ciHead.add(new InsnNode(DUP));
        ciHead.add(new LdcInsnNode("m_84590_"));
        ciHead.add(new InsnNode(ICONST_1));
        ciHead.add(new MethodInsnNode(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
        ciHead.add(new VarInsnNode(ASTORE, 2));
        ciHead.add(new VarInsnNode(ALOAD, 0));
        ciHead.add(new VarInsnNode(ILOAD, 1));
        ciHead.add(new VarInsnNode(ALOAD, 2));
        ciHead.add(new MethodInsnNode(INVOKESPECIAL, bs.name, mergedHandler.name, mergedHandler.desc, false));
        ciHead.add(new VarInsnNode(ALOAD, 2));
        ciHead.add(new MethodInsnNode(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z", false));
        ciHead.add(new JumpInsnNode(IFEQ, resume));
        ciHead.add(new InsnNode(RETURN));
        ciHead.add(resume);
        setEnabled.instructions.insert(ciHead);

        // Structure mismatch check: mutate handler body -> must skip
        ClassNode mutatedBs = cloneClass(bs);
        MethodNode mutHandler = findMethod(mutatedBs, mergedHandler.name, mergedHandler.desc);
        mutHandler.instructions.insert(new InsnNode(ICONST_0));
        mutHandler.instructions.insert(new InsnNode(POP));
        check(!BooleanStateCirPatcher.patch(mutatedBs), "Mutated MixinBooleanState handler must skip cleanly");

        // Real match -> strips CI and inlines stateUnknown fast path!
        check(countNew(setEnabled, CI_INTERNAL) == 1, "Expected 1 CallbackInfo in BooleanState.m_84590_ before patch");
        check(BooleanStateCirPatcher.patch(bs), "BooleanStateCirPatcher must patch Mekalus MixinBooleanState");
        check(countNew(setEnabled, CI_INTERNAL) == 0, "Zero CallbackInfo must remain in BooleanState.m_84590_");
        boolean readsUnknown = false;
        for (AbstractInsnNode n : setEnabled.instructions) {
            if (n instanceof FieldInsnNode fi && "stateUnknown".equals(fi.name)) {
                readsUnknown = true;
            }
        }
        check(readsUnknown, "Patched BooleanState.m_84590_ must inline stateUnknown handling");
        verifyWritesCleanly(bs, fullCl);
    }

    // =========================================================================
    // Round 2 helpers & verification tests
    // =========================================================================

    private static void mergeFrustumFastPlanesMixin(ClassNode frustum, ClassNode mixin) {
        frustum.interfaces.add("io/github/stannummc/stannum/compat/FastFrustumPlanes");
        for (MethodNode method : mixin.methods) {
            if (method.name.startsWith("stannum$")) {
                frustum.methods.add(cloneMethod(method, method.name, frustum.name, mixin.name));
            }
        }
    }

    /**
     * Compiled runner loaded inside the woven Frustum ClassLoader so all four 10,000,000-call loops
     * execute in separate Tier-4 C2-compiled methods (no OSR artifact, zero reflection in inner loop)
     * over a realistic 16,384-particle pool after 4-pose camera rotation.
     */
    public static final class FrustumBenchRunner {
        private static int loopVanillaAabb(Frustum frustum, AABB[] boxes, int iters, int mask) {
            int c = 0;
            for (int i = 0; i < iters; i++) {
                if (frustum.m_113029_(boxes[i & mask])) c++;
            }
            return c;
        }

        private static int loopVanillaScalar(FastFrustumPlanes fast, AABB[] boxes, int iters, int mask) {
            int c = 0;
            for (int i = 0; i < iters; i++) {
                AABB b = boxes[i & mask];
                if (fast.stannum$testBoxVanilla(b.f_82288_, b.f_82289_, b.f_82290_, b.f_82291_, b.f_82292_, b.f_82293_)) c++;
            }
            return c;
        }

        private static int loopFastAabb(Frustum frustum, AABB[] boxes, int iters, int mask) {
            int c = 0;
            for (int i = 0; i < iters; i++) {
                if (SubtleEffectsFastCompat.isAabbVisible(frustum, boxes[i & mask])) c++;
            }
            return c;
        }

        private static int loopFastScalar(Frustum frustum, AABB[] boxes, int iters, int mask) {
            int c = 0;
            for (int i = 0; i < iters; i++) {
                AABB b = boxes[i & mask];
                if (SubtleEffectsFastCompat.isBoxVisibleScalar(frustum,
                        b.f_82288_, b.f_82289_, b.f_82290_, b.f_82291_, b.f_82292_, b.f_82293_)) c++;
            }
            return c;
        }

        public static double[] run10M() {
            Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0f / 9.0f, 0.05f, 256.0f);
            Matrix4f mv = new Matrix4f().rotateX(-0.2f).rotateY(0.85f);
            Frustum frustum = new Frustum(mv, proj);
            frustum.m_113002_(128.5, 64.0, -256.25);
            FastFrustumPlanes fast = (FastFrustumPlanes) (Object) frustum;

            // Realistic 16,384-particle pool (exceeds TAGE 1024-entry periodic memory, matching real MC rain/base)
            final int pool = 16384;
            final int mask = pool - 1;
            AABB[] boxes = new AABB[pool];
            Random rng = new Random(0xC0FFEE1234L);
            for (int i = 0; i < pool; i++) {
                double dx = (rng.nextDouble() - 0.5) * 200.0;
                double dy = (rng.nextDouble() - 0.5) * 100.0;
                double dz = (rng.nextDouble() - 0.5) * 200.0;
                boxes[i] = new AABB(128.5 + dx - 0.1, 64.0 + dy - 0.1, -256.25 + dz - 0.1,
                        128.5 + dx + 0.1, 64.0 + dy + 0.1, -256.25 + dz + 0.1);
            }

            // Multi-invocation warmup so every helper method compiles cleanly to Tier-4 C2 (no OSR)
            int sink = 0;
            for (int r = 0; r < 25; r++) {
                sink += loopVanillaAabb(frustum, boxes, 100_000, mask);
                sink += loopVanillaScalar(fast, boxes, 100_000, mask);
                sink += loopFastAabb(frustum, boxes, 100_000, mask);
                sink += loopFastScalar(frustum, boxes, 100_000, mask);
            }

            final int iters = 10_000_000;
            final int samples = 5;
            double[] aabbRuns = new double[samples];
            double[] scalarRuns = new double[samples];
            double[] fastAabbRuns = new double[samples];
            double[] fastScalarRuns = new double[samples];
            int lastCount = 0;
            for (int r = 0; r < samples; r++) {
                long t0 = System.nanoTime();
                int cVanillaAabb = loopVanillaAabb(frustum, boxes, iters, mask);
                long t1 = System.nanoTime();
                int cVanillaScalar = loopVanillaScalar(fast, boxes, iters, mask);
                long t2 = System.nanoTime();
                int cFastAabb = loopFastAabb(frustum, boxes, iters, mask);
                long t3 = System.nanoTime();
                int cFastScalar = loopFastScalar(frustum, boxes, iters, mask);
                long t4 = System.nanoTime();
                if (cVanillaAabb != cFastAabb || cVanillaAabb != cVanillaScalar || cVanillaAabb != cFastScalar || sink == -1) {
                    throw new AssertionError("10M microbench count mismatch: aabb=" + cVanillaAabb
                            + " scalar=" + cVanillaScalar + " fastAabb=" + cFastAabb + " fastScalar=" + cFastScalar);
                }
                aabbRuns[r] = (t1 - t0) / 1e6;
                scalarRuns[r] = (t2 - t1) / 1e6;
                fastAabbRuns[r] = (t3 - t2) / 1e6;
                fastScalarRuns[r] = (t4 - t3) / 1e6;
                lastCount = cFastAabb;
            }
            java.util.Arrays.sort(aabbRuns);
            java.util.Arrays.sort(scalarRuns);
            java.util.Arrays.sort(fastAabbRuns);
            java.util.Arrays.sort(fastScalarRuns);
            return new double[]{aabbRuns[2], scalarRuns[2], fastAabbRuns[2], fastScalarRuns[2], lastCount};
        }
    }

    private static void runFrustum10MMicrobench(ClassLoader frustumCl) throws Exception {
        String runnerName = FrustumBenchRunner.class.getName();
        byte[] runnerBytes;
        try (var in = ParticleAndAllocFixesSmokeTest.class.getClassLoader()
                .getResourceAsStream(runnerName.replace('.', '/') + ".class")) {
            check(in != null, "Missing FrustumBenchRunner class bytes");
            runnerBytes = in.readAllBytes();
        }
        Class<?> runnerCls = defineIsolated(frustumCl, runnerName, runnerBytes);
        double[] res = (double[]) runnerCls.getMethod("run10M").invoke(null);
        double aabbMs = res[0];
        double scalarMs = res[1];
        double fastAabbMs = res[2];
        double fastScalarMs = res[3];
        double speedupVsAabb = aabbMs / fastAabbMs;
        double speedupVsScalar = scalarMs / fastAabbMs;
        System.out.printf("  [Microbench 10M Frustum, pool=16384] m_113029_(AABB)=%.2f ms | m_113006_(scalar)=%.2f ms | "
                        + "isAabbVisible=%.2f ms (%.2fx vs m_113029_, %.2fx vs m_113006_) | "
                        + "isBoxVisibleScalar=%.2f ms (%.2fx vs m_113029_, visible=%d)%n",
                aabbMs, scalarMs, fastAabbMs, speedupVsAabb, speedupVsScalar,
                fastScalarMs, aabbMs / fastScalarMs, (int) res[4]);
    }

    private static void testRound2HierarchicalModelCache(BytecodeProbe fullProbe,
                                                         BytecodeProbe emptyProbe,
                                                         ClassLoader fullCl) throws Exception {
        check(!HierarchicalModelCachePatcher.matches(emptyProbe), "HierarchicalModelCache must not match when absent");
        check(HierarchicalModelCachePatcher.matches(fullProbe), "HierarchicalModelCache must match vanilla HierarchicalModel");

        // Mismatch fallback
        ClassNode mutated = cloneClass(fullProbe.findClass(HierarchicalModelCachePatcher.HIERARCHICAL_MODEL));
        MethodNode mDesc = findMethod(mutated, "m_233393_", "(Ljava/lang/String;)Ljava/util/Optional;");
        mDesc.instructions.insert(new InsnNode(NOP));
        check(!HierarchicalModelCachePatcher.patch(mutated), "Mutated HierarchicalModel.m_233393_ must skip cleanly");

        // Real patch + live execution with woven ModelPartDescendantCacheMixin
        ClassNode hmNode = cloneClass(fullProbe.findClass(HierarchicalModelCachePatcher.HIERARCHICAL_MODEL));
        check(HierarchicalModelCachePatcher.patch(hmNode), "HierarchicalModel.m_233393_ must patch cleanly");
        byte[] hmBytes = writeBytes(hmNode, fullCl);

        ClassNode mpNode = cloneClass(fullProbe.findClass(HierarchicalModelCachePatcher.MODEL_PART));
        ClassNode mpMixin = fullProbe.findClass("io.github.stannummc.stannum.mixin.vanilla.ModelPartDescendantCacheMixin");
        check(mpMixin != null, "Missing ModelPartDescendantCacheMixin");
        mpNode.interfaces.add("io/github/stannummc/stannum/compat/HierarchicalModelCacheCompat$DescendantCacheHolder");
        for (FieldNode f : mpMixin.fields) {
            if (f.name.startsWith("stannum$")) {
                mpNode.fields.add(new FieldNode(f.access, f.name, f.desc, f.signature, f.value));
            }
        }
        for (MethodNode m : mpMixin.methods) {
            if (m.name.startsWith("stannum$")) {
                mpNode.methods.add(cloneMethod(m, m.name, mpNode.name, mpMixin.name));
            }
        }
        byte[] mpBytes = writeBytes(mpNode, fullCl);

        ClassNode compatNode = cloneClass(fullProbe.findClass("io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat"));
        byte[] compatBytes = writeBytes(compatNode, fullCl);
        ClassNode idxNode = cloneClass(fullProbe.findClass("io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat$DescendantIndex"));
        byte[] idxBytes = writeBytes(idxNode, fullCl);

        Map<String, byte[]> isolatedClasses = Map.of(
                "net.minecraft.client.model.HierarchicalModel", hmBytes,
                "net.minecraft.client.model.geom.ModelPart", mpBytes,
                "io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat", compatBytes,
                "io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat$DescendantIndex", idxBytes);
        ClassLoader testCl = defineMap(fullCl, isolatedClasses);
        Class<?> mpCls = testCl.loadClass("net.minecraft.client.model.geom.ModelPart");
        Class<?> compatCls = testCl.loadClass("io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat");
        Constructor<?> mpCtor = mpCls.getConstructor(List.class, Map.class);
        Method lookupFromRoot = compatCls.getMethod("lookupFromRoot", mpCls, String.class);

        // Build multi-level tree with DUPLICATE bone names ("arm" under both leftBranch and rightBranch,
        // and a nested child literally named "root" under rightBranch!)
        Object armFirst = mpCtor.newInstance(List.of(), Map.of());
        Object armSecond = mpCtor.newInstance(List.of(), Map.of());
        Object nestedRoot = mpCtor.newInstance(List.of(), Map.of());
        Object hand = mpCtor.newInstance(List.of(), Map.of());

        Map<String, Object> leftChildren = new LinkedHashMap<>();
        leftChildren.put("arm", armFirst);
        leftChildren.put("hand", hand);
        Object leftBranch = mpCtor.newInstance(List.of(), leftChildren);

        Map<String, Object> rightChildren = new LinkedHashMap<>();
        rightChildren.put("arm", armSecond);
        rightChildren.put("root", nestedRoot);
        Object rightBranch = mpCtor.newInstance(List.of(), rightChildren);

        Map<String, Object> rootChildren = new LinkedHashMap<>();
        rootChildren.put("left", leftBranch);
        rootChildren.put("right", rightBranch);
        Object root = mpCtor.newInstance(List.of(), rootChildren);

        // Compare every lookup against vanilla ModelPart.m_171331_ pre-order DFS semantics!
        Optional<?> rRoot1 = (Optional<?>) lookupFromRoot.invoke(null, root, "root");
        Optional<?> rRoot2 = (Optional<?>) lookupFromRoot.invoke(null, root, "root");
        check(rRoot1.isPresent() && rRoot1.get() == root, "'root' must resolve to root itself (not nested child)");
        check(rRoot1 == rRoot2, "Cached 'root' lookup must return exact same Optional instance (0 alloc)");

        Optional<?> rArm1 = (Optional<?>) lookupFromRoot.invoke(null, root, "arm");
        Optional<?> rArm2 = (Optional<?>) lookupFromRoot.invoke(null, root, "arm");
        check(rArm1.isPresent() && rArm1.get() == armFirst,
                "Duplicate bone 'arm' must resolve to FIRST pre-order DFS match (armFirst)");
        check(rArm1 == rArm2, "Cached descendant lookup must return exact same Optional instance (0 alloc)");

        Optional<?> rHand = (Optional<?>) lookupFromRoot.invoke(null, root, "hand");
        check(rHand.isPresent() && rHand.get() == hand, "Deep descendant 'hand' lookup failed");

        Optional<?> rMiss = (Optional<?>) lookupFromRoot.invoke(null, root, "nonexistent_bone");
        check(rMiss == Optional.empty(), "Missing bone must return Optional.empty() singleton");

        boolean threwNpe = false;
        try {
            lookupFromRoot.invoke(null, root, (Object) null);
        } catch (InvocationTargetException ite) {
            threwNpe = ite.getCause() instanceof NullPointerException;
        }
        check(threwNpe, "null bone name must throw NullPointerException identically to vanilla");
    }

    private static void testRound2ParticleEngineLocalRef(BytecodeProbe fullProbe,
                                                         BytecodeProbe emptyProbe,
                                                         ClassLoader fullCl) {
        check(!ParticleEngineLocalRefPatcher.matches(emptyProbe), "ParticleEngineLocalRef must not match when absent");
        check(ParticleEngineLocalRefPatcher.matches(fullProbe), "ParticleEngineLocalRef must match Flerovium + ParticleEngine");

        String localRefImpl = "com/llamalad7/mixinextras/sugar/impl/ref/generated/LocalRefImpl";
        String localRefIface = "com/llamalad7/mixinextras/sugar/ref/LocalRef";
        ClassNode fleroviumPe = fullProbe.findClass(ParticleEngineLocalRefPatcher.FLEROVIUM_PARTICLE_ENGINE_MIXIN);
        check(fleroviumPe != null, "Missing Flerovium ParticleEngineMixin");

        // 1) Pattern A (EXACT live MixinExtras 0.5.4 instruction order: NEW..ASTORE -> ALOAD ref -> ALOAD ref; ALOAD 14; init -> bridge -> dispose)
        //    COMBINED with SubtleEffectsPatcher.patchParticleEnginePass on the SAME ParticleEngine class!
        ClassNode peA = buildWovenParticleEngine(fullProbe, fleroviumPe, localRefImpl, localRefIface, true);
        MethodNode renderA = findMethod(peA, "render",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                        + "Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F"
                        + "Lnet/minecraft/client/renderer/culling/Frustum;)V");
        check(SubtleEffectsPatcher.patchParticleEnginePass(peA),
                "SubtleEffectsPatcher.patchParticleEnginePass must apply cleanly alongside Flerovium LocalRef");
        check(countNew(renderA, localRefImpl) == 1, "Expected 1 Pattern-A LocalRefImpl allocation before patching");
        int strippedA = ParticleEngineLocalRefPatcher.patchDirect(peA);
        check(strippedA == 1, "Expected 1 Pattern-A LocalRefImpl eliminated, got " + strippedA);
        check(ParticleEngineLocalRefPatcher.patchDirect(peA) == 0, "Pattern-A LocalRef patcher must be idempotent");
        check(countNew(renderA, localRefImpl) == 0, "Zero LocalRefImpl allocations must remain (Pattern A)");
        verifyDirectFastCheckCall(renderA, "redirect$ccc000$FastFrustumCheck",
                "redirect$ccc000$FastFrustumCheck$mixinextras$bridge$62");
        verifyWritesCleanly(peA, fullCl);

        // 1b) Pattern A via live IExtension.export(...) callback path ALSO preserves raw StackMapTable frames
        ClassNode peRawA = buildWovenParticleEngine(fullProbe, fleroviumPe, localRefImpl, localRefIface, true);
        MethodNode renderRawA = findMethod(peRawA, "render", renderA.desc);
        ParticleEngineLocalRefPatcher.exportExtension().export(null, ParticleEngineLocalRefPatcher.PARTICLE_ENGINE, false, peRawA);
        check(countNew(renderRawA, localRefImpl) == 0,
                "IExtension.export callback must eliminate Pattern-A LocalRefImpl cleanly");
        verifyDirectFastCheckCall(renderRawA, "redirect$ccc000$FastFrustumCheck",
                "redirect$ccc000$FastFrustumCheck$mixinextras$bridge$62");
        byte[] rawBytesA = writeRawBytes(peRawA);
        check(rawBytesA.length > 0, "ClassWriter(0) must emit valid bytes with preserved frames (Pattern A)");
        verifyWritesCleanly(peRawA, fullCl);

        // 2) Pattern B (classic order: NEW..ASTORE -> init -> ALOAD ref -> bridge -> dispose)
        ClassNode peB = buildWovenParticleEngine(fullProbe, fleroviumPe, localRefImpl, localRefIface, false);
        MethodNode renderB = findMethod(peB, "render", renderA.desc);
        check(countNew(renderB, localRefImpl) == 1, "Expected 1 Pattern-B LocalRefImpl allocation before patching");
        int strippedB = ParticleEngineLocalRefPatcher.patch(peB);
        check(strippedB == 1, "Expected 1 Pattern-B LocalRefImpl eliminated, got " + strippedB);
        check(countNew(renderB, localRefImpl) == 0, "Zero LocalRefImpl allocations must remain (Pattern B)");
        verifyDirectFastCheckCall(renderB, "redirect$ccc000$FastFrustumCheck",
                "redirect$ccc000$FastFrustumCheck$mixinextras$bridge$62");
        verifyWritesCleanly(peB, fullCl);

        // 3) Safety mismatch test: a mutating bridge calling LocalRef.set MUST NOT be stripped!
        ClassNode mutPe = cloneClass(fullProbe.findClass(ParticleEngineLocalRefPatcher.PARTICLE_ENGINE));
        MethodNode mutBridge = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC,
                "redirect$ccc000$mutatingBridge",
                "(Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/world/phys/AABB;L" + localRefIface + ";)Z",
                null, null);
        mutBridge.instructions.add(new VarInsnNode(ALOAD, 3));
        mutBridge.instructions.add(new InsnNode(ACONST_NULL));
        mutBridge.instructions.add(new MethodInsnNode(INVOKEINTERFACE, localRefIface, "set", "(Ljava/lang/Object;)V", true));
        mutBridge.instructions.add(new InsnNode(ICONST_1));
        mutBridge.instructions.add(new InsnNode(IRETURN));
        mutPe.methods.add(mutBridge);
        MethodNode mutRender = findMethod(mutPe, "render", renderA.desc);
        weaveLocalRefRedirectInParticleEngine(mutRender, mutPe.name, mutBridge.name, mutBridge.desc, localRefImpl, 25, true);
        check(ParticleEngineLocalRefPatcher.patch(mutPe) == 0, "Mutating LocalRef bridge must be rejected");
        check(countNew(mutRender, localRefImpl) == 1, "Mutating LocalRefImpl must remain intact");

        // 4) Safety mismatch test: intervening write to localSlot (ASTORE 14) between callUse and dispose MUST be rejected!
        ClassNode writePe = buildWovenParticleEngine(fullProbe, fleroviumPe, localRefImpl, localRefIface, true);
        MethodNode writeRender = findMethod(writePe, "render", renderA.desc);
        for (AbstractInsnNode n : writeRender.instructions) {
            if (n instanceof MethodInsnNode mi && "init".equals(mi.name) && localRefImpl.equals(mi.owner)) {
                InsnList clobber = new InsnList();
                clobber.add(new VarInsnNode(ALOAD, 14));
                clobber.add(new VarInsnNode(ASTORE, 14));
                writeRender.instructions.insertBefore(n.getPrevious().getPrevious(), clobber);
                break;
            }
        }
        check(ParticleEngineLocalRefPatcher.patchDirect(writePe) == 0,
                "Intervening write to localSlot between callUse and init must be rejected");
    }

    private static ClassNode buildWovenParticleEngine(BytecodeProbe fullProbe, ClassNode fleroviumPe,
                                                      String localRefImpl, String localRefIface,
                                                      boolean patternA) {
        ClassNode pe = cloneClass(fullProbe.findClass(ParticleEngineLocalRefPatcher.PARTICLE_ENGINE));
        MethodNode fastCheck = cloneMethod(
                findMethod(fleroviumPe, "FastFrustumCheck",
                        "(Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/world/phys/AABB;"
                                + "Lnet/minecraft/client/particle/Particle;)Z"),
                "redirect$ccc000$FastFrustumCheck", pe.name, fleroviumPe.name);
        fastCheck.access = ACC_PRIVATE;
        pe.methods.add(fastCheck);

        MethodNode bridge = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC,
                "redirect$ccc000$FastFrustumCheck$mixinextras$bridge$62",
                "(Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/world/phys/AABB;L" + localRefIface + ";)Z",
                null, null);
        bridge.instructions.add(new VarInsnNode(ALOAD, 0));
        bridge.instructions.add(new VarInsnNode(ALOAD, 1));
        bridge.instructions.add(new VarInsnNode(ALOAD, 2));
        bridge.instructions.add(new VarInsnNode(ALOAD, 3));
        bridge.instructions.add(new MethodInsnNode(INVOKEINTERFACE, localRefIface, "get", "()Ljava/lang/Object;", true));
        bridge.instructions.add(new TypeInsnNode(CHECKCAST, "net/minecraft/client/particle/Particle"));
        bridge.instructions.add(new MethodInsnNode(INVOKESPECIAL, pe.name, fastCheck.name, fastCheck.desc, false));
        bridge.instructions.add(new InsnNode(IRETURN));
        pe.methods.add(bridge);

        MethodNode render = findMethod(pe, "render",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"
                        + "Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F"
                        + "Lnet/minecraft/client/renderer/culling/Frustum;)V");
        weaveLocalRefRedirectInParticleEngine(render, pe.name, bridge.name, bridge.desc, localRefImpl, 25, patternA);
        return pe;
    }

    private static void verifyDirectFastCheckCall(MethodNode render, String fastCheckName, String bridgeName) {
        boolean callsFastDirect = false;
        for (AbstractInsnNode n : render.instructions) {
            if (n instanceof MethodInsnNode mi && fastCheckName.equals(mi.name)) {
                callsFastDirect = true;
            }
            check(!(n instanceof MethodInsnNode mi && bridgeName.equals(mi.name)),
                    "Bridge call must be bypassed completely");
        }
        check(callsFastDirect, "ParticleEngine.render must call Flerovium FastFrustumCheck directly");
    }

    private static void weaveLocalRefRedirectInParticleEngine(MethodNode render, String owner,
                                                              String bridgeName, String bridgeDesc,
                                                              String localRefImpl, int refSlot,
                                                              boolean patternA) {
        MethodInsnNode isVisibleCall = null;
        for (AbstractInsnNode n : render.instructions) {
            if (n instanceof MethodInsnNode mi
                    && "net/minecraft/client/renderer/culling/Frustum".equals(mi.owner)
                    && "m_113029_".equals(mi.name)) {
                isVisibleCall = mi;
                break;
            }
        }
        check(isVisibleCall != null, "Frustum.m_113029_ not found in ParticleEngine.render");

        // Locate aload 6 (Frustum) right before m_113029_ to insert receiver aload 0 + LocalRef alloc cleanly
        AbstractInsnNode loadFrustum = isVisibleCall;
        while (loadFrustum != null && !(loadFrustum instanceof VarInsnNode v && v.getOpcode() == ALOAD && v.var == 6)) {
            loadFrustum = loadFrustum.getPrevious();
        }
        check(loadFrustum != null, "ALOAD 6 (Frustum) not found before m_113029_");

        InsnList before = new InsnList();
        before.add(new TypeInsnNode(NEW, localRefImpl));
        before.add(new InsnNode(DUP));
        before.add(new MethodInsnNode(INVOKESPECIAL, localRefImpl, "<init>", "()V", false));
        before.add(new VarInsnNode(ASTORE, refSlot));
        if (!patternA) {
            // Classic Pattern B: init precedes ALOAD refSlot arg
            before.add(new VarInsnNode(ALOAD, refSlot));
            before.add(new VarInsnNode(ALOAD, 14));
            before.add(new MethodInsnNode(INVOKEVIRTUAL, localRefImpl, "init", "(Ljava/lang/Object;)V", false));
        }
        before.add(new VarInsnNode(ALOAD, 0)); // redirect receiver
        render.instructions.insertBefore(loadFrustum, before);

        render.instructions.insertBefore(isVisibleCall, new VarInsnNode(ALOAD, refSlot));
        if (patternA) {
            // Live MixinExtras 0.5.4 Pattern A: SugarPostProcessingExtension inserts init AFTER ALOAD refSlot,
            // immediately before INVOKESPECIAL bridge!
            InsnList lateInit = new InsnList();
            lateInit.add(new VarInsnNode(ALOAD, refSlot));
            lateInit.add(new VarInsnNode(ALOAD, 14));
            lateInit.add(new MethodInsnNode(INVOKEVIRTUAL, localRefImpl, "init", "(Ljava/lang/Object;)V", false));
            render.instructions.insertBefore(isVisibleCall, lateInit);
        }
        MethodInsnNode callBridge = new MethodInsnNode(INVOKESPECIAL, owner, bridgeName, bridgeDesc, false);
        render.instructions.set(isVisibleCall, callBridge);

        InsnList dispose = new InsnList();
        dispose.add(new VarInsnNode(ALOAD, refSlot));
        dispose.add(new MethodInsnNode(INVOKEVIRTUAL, localRefImpl, "dispose", "()Ljava/lang/Object;", false));
        dispose.add(new TypeInsnNode(CHECKCAST, "net/minecraft/client/particle/Particle"));
        dispose.add(new VarInsnNode(ASTORE, 14));
        render.instructions.insert(callBridge, dispose);
    }

    private static void testRound2EntityRendererZeroAllocCull(BytecodeProbe fullProbe,
                                                              BytecodeProbe emptyProbe,
                                                              ClassLoader fullCl) {
        check(!EntityRendererCullPatcher.matches(emptyProbe), "EntityRendererCull must not match when absent");
        check(EntityRendererCullPatcher.matches(fullProbe), "EntityRendererCull must match vanilla EntityRenderer");

        // Weave BOTH Iron's Spellbooks HEAD + Embeddium/Mekalus AFTER-isVisible injections into real EntityRenderer.m_5523_
        ClassNode er = cloneClass(fullProbe.findClass(EntityRendererCullPatcher.ENTITY_RENDERER));
        MethodNode sr = findMethod(er, "m_5523_",
                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z");

        // Add synthetic HEAD marker & AFTER-isVisible marker to ensure BOTH survive patching intact
        MethodNode headMarker = new MethodNode(ACC_PRIVATE, "handler$isb000$renderRayOverride", "()V", null, null);
        headMarker.instructions.add(new InsnNode(RETURN));
        er.methods.add(headMarker);
        MethodNode afterMarker = new MethodNode(ACC_PRIVATE, "handler$emb000$preShouldRender", "()V", null, null);
        afterMarker.instructions.add(new InsnNode(RETURN));
        er.methods.add(afterMarker);

        InsnList headCall = new InsnList();
        headCall.add(new VarInsnNode(ALOAD, 0));
        headCall.add(new MethodInsnNode(INVOKESPECIAL, er.name, headMarker.name, "()V", false));
        sr.instructions.insert(headCall);

        AbstractInsnNode isVis = null;
        for (AbstractInsnNode n : sr.instructions) {
            if (n instanceof MethodInsnNode mi && "m_113029_".equals(mi.name)) {
                isVis = n;
                break;
            }
        }
        check(isVis != null, "Frustum.m_113029_ missing in EntityRenderer.m_5523_");
        InsnList afterCall = new InsnList();
        afterCall.add(new VarInsnNode(ALOAD, 0));
        afterCall.add(new MethodInsnNode(INVOKESPECIAL, er.name, afterMarker.name, "()V", false));
        sr.instructions.insert(isVis, afterCall);

        check(EntityRendererCullPatcher.patch(er), "EntityRenderer.m_5523_ must patch cleanly with HEAD & AFTER mixins");
        boolean callsCompat = false;
        boolean keptHead = false;
        boolean keptAfter = false;
        for (AbstractInsnNode n : sr.instructions) {
            check(!(n instanceof MethodInsnNode mi && "m_82400_".equals(mi.name)),
                    "AABB.inflate (m_82400_) must be eliminated from EntityRenderer.m_5523_");
            check(!(n instanceof TypeInsnNode t && t.getOpcode() == NEW && "net/minecraft/world/phys/AABB".equals(t.desc)),
                    "new AABB fallback must be eliminated from EntityRenderer.m_5523_");
            if (n instanceof MethodInsnNode mi && "isEntityVisible".equals(mi.name)) callsCompat = true;
            if (n instanceof MethodInsnNode mi && headMarker.name.equals(mi.name)) keptHead = true;
            if (n instanceof MethodInsnNode mi && afterMarker.name.equals(mi.name)) keptAfter = true;
        }
        check(callsCompat && keptHead && keptAfter,
                "Expected isEntityVisible + preserved HEAD and AFTER injections");
        verifyWritesCleanly(er, fullCl);

        // Structure mismatch fallback
        ClassNode mutatedEr = cloneClass(fullProbe.findClass(EntityRendererCullPatcher.ENTITY_RENDERER));
        MethodNode mutSr = findMethod(mutatedEr, "m_5523_", sr.desc);
        for (AbstractInsnNode n : mutSr.instructions) {
            if (n instanceof LdcInsnNode ldc && Double.valueOf(0.5D).equals(ldc.cst)) {
                ldc.cst = 1.0D;
            }
        }
        check(!EntityRendererCullPatcher.patch(mutatedEr), "Mutated inflate radius must skip cleanly");
    }

    private static void testRound3LivingEntityRendererZeroCi(BytecodeProbe fullProbe,
                                                             BytecodeProbe emptyProbe,
                                                             ClassLoader fullCl) throws Exception {
        check(!LivingEntityRendererZeroCiPatcher.matches(emptyProbe),
                "LivingEntityRendererZeroCi must not match when absent");
        check(LivingEntityRendererZeroCiPatcher.matches(fullProbe),
                "LivingEntityRendererZeroCi must match real modpack LivingEntityRenderer + mixins");

        ClassNode ler = cloneClass(fullProbe.findClass(LivingEntityRendererZeroCiPatcher.TARGET));
        ClassNode etfMixin = fullProbe.findClass("traben.entity_texture_features.mixin.entity.renderer.MixinLivingEntityRenderer");
        ClassNode emfMixin = fullProbe.findClass("traben.entity_model_features.mixin.rendering.MixinLivingEntityRenderer");
        ClassNode citadelMixin = fullProbe.findClass("com.github.alexthe666.citadel.mixin.client.LivingEntityRendererMixin");
        ClassNode afopMixin = fullProbe.findClass("cn.star.afop.mixin.minecraft.client.LivingEntityRendererAlexsMobsMixin");
        ClassNode iaMixin = fullProbe.findClass("immersive_aircraft.mixin.client.LivingEntityRendererMixin");
        check(etfMixin != null && emfMixin != null && citadelMixin != null && afopMixin != null && iaMixin != null,
                "Missing one or more real modpack LivingEntityRenderer mixins");

        // Add mixin-merged fields referenced by cloned real handler bodies
        ler.fields.add(new FieldNode(ACC_PRIVATE, "etf$heldEntity",
                "Ltraben/entity_texture_features/utils/ETFEntity;", null, null));
        ler.fields.add(new FieldNode(ACC_PRIVATE, "emf$heldIteration",
                "Ltraben/entity_model_features/models/animation/EMFAnimationEntityContext$IterationContext;", null, null));
        ler.fields.add(new FieldNode(ACC_PRIVATE, "afop$currentEntity",
                "Lnet/minecraft/world/entity/LivingEntity;", null, null));
        ler.fields.add(new FieldNode(ACC_PRIVATE, "afop$currentMainRenderType",
                "Lnet/minecraft/client/renderer/RenderType;", null, null));

        // Clone REAL handlers from modpack JARs into LivingEntityRenderer
        MethodNode etfStart = cloneMethod(findMethod(etfMixin, "etf$markFeatures", "(L" + CI_INTERNAL + ";)V"),
                "handler$etf000$etf$markFeatures", ler.name, etfMixin.name);
        MethodNode etfLoop = cloneMethod(findMethod(etfMixin, "etf$markFeaturesLoopEnd", "(L" + CI_INTERNAL + ";)V"),
                "handler$etf001$etf$markFeaturesLoopEnd", ler.name, etfMixin.name);
        String fullArgsCiDesc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;IL" + CI_INTERNAL + ";)V";
        MethodNode emfLoop = cloneMethod(findMethod(emfMixin, "emf$eachFeatureLoop", fullArgsCiDesc),
                "handler$emf000$emf$eachFeatureLoop", ler.name, emfMixin.name);
        MethodNode citadelBefore = cloneMethod(findMethod(citadelMixin, "citadel_render_setupAnim_before", fullArgsCiDesc),
                "handler$cit000$citadel_render_setupAnim_before", ler.name, citadelMixin.name);
        annotateMixinMerged(citadelBefore, "com.github.alexthe666.citadel.mixin.client.LivingEntityRendererMixin");
        MethodNode afopCap = cloneMethod(findMethod(afopMixin, "afop$captureEntity", fullArgsCiDesc),
                "handler$afop000$afop$captureEntity", ler.name, afopMixin.name);

        // Synthetic LocalCapture unused-CI handler (extra RenderLayer param AFTER CallbackInfo!)
        MethodNode localCapUnused = new MethodNode(ACC_PRIVATE, "handler$lc000$unusedWithLocal",
                "(L" + CI_INTERNAL + ";Lnet/minecraft/client/renderer/entity/layers/RenderLayer;)V", null, null);
        localCapUnused.instructions.add(new VarInsnNode(ALOAD, 2));
        localCapUnused.instructions.add(new InsnNode(POP));
        localCapUnused.instructions.add(new InsnNode(RETURN));

        // Control 1: cancellable handler (MUST KEEP its CallbackInfo!)
        MethodNode cancellableHandler = new MethodNode(ACC_PRIVATE, "handler$ctrl000$cancellable",
                "(L" + CI_INTERNAL + ";)V", null, null);
        cancellableHandler.instructions.add(new VarInsnNode(ALOAD, 1));
        cancellableHandler.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, CI_INTERNAL, "cancel", "()V", false));
        cancellableHandler.instructions.add(new InsnNode(RETURN));

        // Control 2: non-cancellable handler that ACTUALLY READS CallbackInfo.getId() (MUST KEEP!)
        MethodNode readingHandler = new MethodNode(ACC_PRIVATE, "handler$ctrl001$readsCi",
                "(L" + CI_INTERNAL + ";)V", null, null);
        readingHandler.instructions.add(new VarInsnNode(ALOAD, 1));
        readingHandler.instructions.add(new MethodInsnNode(INVOKEVIRTUAL, CI_INTERNAL, "getId", "()Ljava/lang/String;", false));
        readingHandler.instructions.add(new InsnNode(POP));
        readingHandler.instructions.add(new InsnNode(RETURN));

        // SetupRotations handlers (Citadel protected + immersive_aircraft public)
        String setupCiDesc = "(Lnet/minecraft/world/entity/LivingEntity;Lcom/mojang/blaze3d/vertex/PoseStack;FFFL"
                + CI_INTERNAL + ";)V";
        MethodNode citadelSetup = cloneMethod(findMethod(citadelMixin, "citadel_setupRotations", setupCiDesc),
                "handler$cit001$citadel_setupRotations", ler.name, citadelMixin.name);
        annotateMixinMerged(citadelSetup, "com.github.alexthe666.citadel.mixin.client.LivingEntityRendererMixin");
        MethodNode iaSetup = cloneMethod(findMethod(iaMixin, "render", setupCiDesc),
                "handler$ia000$render", ler.name, iaMixin.name);
        annotateMixinMerged(iaSetup, "immersive_aircraft.mixin.client.LivingEntityRendererMixin");

        ler.methods.addAll(List.of(etfStart, etfLoop, emfLoop, citadelBefore, afopCap,
                localCapUnused, cancellableHandler, readingHandler, citadelSetup, iaSetup));

        // Weave call sites into real LivingEntityRenderer.m_7392_ (5 unused + 2 controls)
        MethodNode render = findMethod(ler, LivingEntityRendererZeroCiPatcher.RENDER_NAME,
                LivingEntityRendererZeroCiPatcher.RENDER_DESC);
        AbstractInsnNode renderLayerCall = null;
        int renderLayerSlot = -1;
        for (AbstractInsnNode n : render.instructions) {
            if (n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST
                    && "net/minecraft/client/renderer/entity/layers/RenderLayer".equals(t.desc)
                    && t.getNext() instanceof VarInsnNode v && v.getOpcode() == ASTORE) {
                renderLayerSlot = v.var;
            }
            if (n instanceof MethodInsnNode mi && "m_6494_".equals(mi.name)) {
                renderLayerCall = n;
                break;
            }
        }
        check(renderLayerCall != null && renderLayerSlot >= 0,
                "RenderLayer.m_6494_ / local slot not found in LivingEntityRenderer.m_7392_");

        // Head injections: shared lazy stored-local CI (slot 26) -> citadelBefore & afopCap + inline etfStart + 2 controls
        int sharedCiSlot = 26;
        InsnList headInjects = new InsnList();
        headInjects.add(new InsnNode(ACONST_NULL));
        headInjects.add(new VarInsnNode(ASTORE, sharedCiSlot));
        // Lazy shared non-cancellable CI alloc #1 -> used by citadelBefore and afopCap
        LabelNode hasCi = new LabelNode();
        headInjects.add(new VarInsnNode(ALOAD, sharedCiSlot));
        headInjects.add(new JumpInsnNode(IFNONNULL, hasCi));
        appendCiAlloc(headInjects, "m_7392_", false);
        headInjects.add(new VarInsnNode(ASTORE, sharedCiSlot));
        headInjects.add(hasCi);
        appendFullRenderArgs(headInjects);
        headInjects.add(new VarInsnNode(ALOAD, sharedCiSlot));
        headInjects.add(new MethodInsnNode(INVOKEVIRTUAL, ler.name, citadelBefore.name, citadelBefore.desc, false));
        appendFullRenderArgs(headInjects);
        headInjects.add(new VarInsnNode(ALOAD, sharedCiSlot));
        headInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, afopCap.name, afopCap.desc, false));
        // Inline non-cancellable CI alloc #2 -> etfStart
        headInjects.add(new VarInsnNode(ALOAD, 0));
        appendCiAlloc(headInjects, "m_7392_", false);
        headInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, etfStart.name, etfStart.desc, false));
        // Control 1: cancellable CI (ICONST_1)
        headInjects.add(new VarInsnNode(ALOAD, 0));
        appendCiAlloc(headInjects, "m_7392_", true);
        headInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, cancellableHandler.name, cancellableHandler.desc, false));
        // Control 2: non-cancellable CI that IS read
        headInjects.add(new VarInsnNode(ALOAD, 0));
        appendCiAlloc(headInjects, "m_7392_", false);
        headInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, readingHandler.name, readingHandler.desc, false));
        render.instructions.insert(headInjects);

        // Inside RenderLayer loop: inline etfLoop (#3), inline emfLoop (#4), inline LocalCapture unused (#5)
        InsnList loopInjects = new InsnList();
        loopInjects.add(new VarInsnNode(ALOAD, 0));
        appendCiAlloc(loopInjects, "m_7392_", false);
        loopInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, etfLoop.name, etfLoop.desc, false));
        appendFullRenderArgs(loopInjects);
        appendCiAlloc(loopInjects, "m_7392_", false);
        loopInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, emfLoop.name, emfLoop.desc, false));
        loopInjects.add(new VarInsnNode(ALOAD, 0));
        appendCiAlloc(loopInjects, "m_7392_", false);
        loopInjects.add(new VarInsnNode(ALOAD, renderLayerSlot)); // RenderLayer local captured AFTER CallbackInfo
        loopInjects.add(new MethodInsnNode(INVOKESPECIAL, ler.name, localCapUnused.name, localCapUnused.desc, false));
        render.instructions.insert(renderLayerCall, loopInjects);

        // Weave call sites into LivingEntityRenderer.m_7523_ (setupRotations): #6 citadelSetup, #7 iaSetup
        MethodNode setupRot = findMethod(ler, LivingEntityRendererZeroCiPatcher.SETUP_ROTATIONS_NAME,
                LivingEntityRendererZeroCiPatcher.SETUP_ROTATIONS_DESC);
        InsnList setupInjects = new InsnList();
        for (MethodNode h : List.of(citadelSetup, iaSetup)) {
            setupInjects.add(new VarInsnNode(ALOAD, 0));
            setupInjects.add(new VarInsnNode(ALOAD, 1));
            setupInjects.add(new VarInsnNode(ALOAD, 2));
            setupInjects.add(new VarInsnNode(FLOAD, 3));
            setupInjects.add(new VarInsnNode(FLOAD, 4));
            setupInjects.add(new VarInsnNode(FLOAD, 5));
            appendCiAlloc(setupInjects, "m_7523_", false);
            setupInjects.add(new MethodInsnNode(INVOKEVIRTUAL, ler.name, h.name, h.desc, false));
        }
        setupRot.instructions.insert(setupInjects);

        check(countNew(render, CI_INTERNAL) == 7, "Expected 7 CallbackInfo allocs in m_7392_ before patch");
        check(countNew(setupRot, CI_INTERNAL) == 2, "Expected 2 CallbackInfo allocs in m_7523_ before patch");

        int stripped = LivingEntityRendererZeroCiPatcher.patch(ler);
        check(stripped == 7, "Expected 7 unused CallbackInfo allocs eliminated (5 in m_7392_ + 2 in m_7523_), got " + stripped);
        check(LivingEntityRendererZeroCiPatcher.patch(ler) == 0, "LivingEntityRendererZeroCiPatcher must be idempotent");
        check(countNew(render, CI_INTERNAL) == 2,
                "Exactly 2 control CallbackInfo allocs (cancellable + CI-reading) must remain in m_7392_");
        check(countNew(setupRot, CI_INTERNAL) == 0,
                "Zero unused CallbackInfo allocs must remain in m_7523_");

        // Verify under BOTH COMPUTE_FRAMES and live ClassLoader verification (-Xverify:all)
        byte[] lerBytes = writeBytes(ler, fullCl);
        Class<?> verifiedLer = defineIsolated(fullCl, LivingEntityRendererZeroCiPatcher.TARGET, lerBytes);
        check(verifiedLer.getDeclaredMethods().length > 0, "Patched LivingEntityRenderer must verify & link cleanly");
    }

    private static void appendCiAlloc(InsnList list, String id, boolean cancellable) {
        list.add(new TypeInsnNode(NEW, CI_INTERNAL));
        list.add(new InsnNode(DUP));
        list.add(new LdcInsnNode(id));
        list.add(new InsnNode(cancellable ? ICONST_1 : ICONST_0));
        list.add(new MethodInsnNode(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V", false));
    }

    private static void appendFullRenderArgs(InsnList list) {
        list.add(new VarInsnNode(ALOAD, 0));
        list.add(new VarInsnNode(ALOAD, 1));
        list.add(new VarInsnNode(FLOAD, 2));
        list.add(new VarInsnNode(FLOAD, 3));
        list.add(new VarInsnNode(ALOAD, 4));
        list.add(new VarInsnNode(ALOAD, 5));
        list.add(new VarInsnNode(ILOAD, 6));
    }

    private static byte[] writeRawBytes(ClassNode node) {
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static ClassLoader defineMap(ClassLoader parent, Map<String, byte[]> classes) {
        return new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                byte[] b = classes.get(name);
                if (b != null) {
                    Class<?> c = findLoadedClass(name);
                    if (c == null) {
                        c = defineClass(name, b, 0, b.length);
                    }
                    if (resolve) resolveClass(c);
                    return c;
                }
                return super.loadClass(name, resolve);
            }
        };
    }

    private static int countNew(MethodNode method, String internalType) {
        int count = 0;
        for (AbstractInsnNode n : method.instructions) {
            if (n instanceof TypeInsnNode t && t.getOpcode() == NEW && internalType.equals(t.desc)) {
                count++;
            }
        }
        return count;
    }

    private static ClassNode cloneClass(ClassNode original) {
        check(original != null, "ClassNode must not be null");
        ClassNode copy = new ClassNode();
        original.accept(copy);
        return copy;
    }

    private static MethodNode cloneMethod(MethodNode src, String newName, String newOwner, String oldOwner) {
        MethodNode copy = new MethodNode(src.access, newName, src.desc, src.signature,
                src.exceptions == null ? null : src.exceptions.toArray(String[]::new));
        src.accept(copy);
        copy.name = newName;
        for (AbstractInsnNode n : copy.instructions) {
            if (n instanceof FieldInsnNode fi && oldOwner.equals(fi.owner)) {
                fi.owner = newOwner;
            } else if (n instanceof MethodInsnNode mi && oldOwner.equals(mi.owner)) {
                mi.owner = newOwner;
            }
        }
        return copy;
    }

    private static void annotateMixinMerged(MethodNode method, String mixinName) {
        AnnotationVisitor av = method.visitAnnotation(MIXIN_MERGED_DESC, false);
        av.visit("mixin", mixinName);
        av.visitEnd();
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        for (MethodNode m : owner.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        throw new AssertionError("Method not found: " + owner.name + "." + name + desc);
    }

    private static byte[] writeBytes(ClassNode node, ClassLoader loader) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected ClassLoader getClassLoader() {
                return loader;
            }
        };
        node.accept(writer);
        return writer.toByteArray();
    }

    private static void verifyWritesCleanly(ClassNode node, ClassLoader loader) {
        byte[] bytes = writeBytes(node, loader);
        check(bytes.length > 0, "ClassWriter emitted empty bytes for " + node.name);
        // Re-read to confirm structural integrity
        ClassNode reread = new ClassNode();
        new ClassReader(bytes).accept(reread, 0);
        check(node.name.equals(reread.name), "Re-read class name mismatch");
    }

    private static Class<?> defineIsolated(ClassLoader parent, String className, byte[] bytes) throws Exception {
        return new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (className.equals(name)) {
                    Class<?> c = findLoadedClass(name);
                    if (c == null) {
                        c = defineClass(name, bytes, 0, bytes.length);
                    }
                    if (resolve) resolveClass(c);
                    return c;
                }
                return super.loadClass(name, resolve);
            }
        }.loadClass(className);
    }

    private static ClassLoader definePair(ClassLoader parent,
                                          String name1, byte[] bytes1,
                                          String name2, byte[] bytes2) {
        return new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name1.equals(name) || name2.equals(name)) {
                    Class<?> c = findLoadedClass(name);
                    if (c == null) {
                        byte[] b = name1.equals(name) ? bytes1 : bytes2;
                        c = defineClass(name, b, 0, b.length);
                    }
                    if (resolve) resolveClass(c);
                    return c;
                }
                return super.loadClass(name, resolve);
            }
        };
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
