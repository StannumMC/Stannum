package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import it.hurts.octostudios.octolib.modules.particles.trail.TrailProvider;
import net.exmo.meteor_shower.config.data.TrailConfigData;
import net.exmo.meteor_shower.content.entity.FallenStarEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Offline parity, frustum culling, camera-LOD, ASM patcher, circuit-breaker, and {@link BytecodeProbe}
 * verification suite for {@link MeteorShowerTrailCompat} and {@link MeteorParticleTrailPatcher}.
 */
public final class MeteorShowerTrailSmokeTest {
    private static final int STRIDE = MeteorShowerTrailCompat.POSITION_COLOR_STRIDE;

    public static void main(String[] args) throws Exception {
        if ("checkDisabledFlag".equals(args.length > 0 ? args[0] : "")) {
            check(!MeteorShowerTrailCompat.ENABLED,
                    "Expected MeteorShowerTrailCompat.ENABLED=false when -Dstannum.meteorShowerFastTrail=false");
            check(MeteorShowerTrailCompat.tryComputeCameraDistanceSq(null) < 0.0D,
                    "Disabled camera distance must return < 0");
            check(!MeteorShowerTrailCompat.tryRenderLevelStage(null),
                    "Disabled tryRenderLevelStage must return false");
            check(!MeteorShowerTrailCompat.shouldSkipParticleTrailLookup(),
                    "Disabled shouldSkipParticleTrailLookup must return false");
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(MeteorShowerTrailSmokeTest.class.getClassLoader());
            check(!MeteorParticleTrailPatcher.isCompatible(probe),
                    "Disabled MeteorParticleTrailPatcher.isCompatible must return false");
            check(!MeteorParticleTrailPatcher.patch(new ClassNode()),
                    "Disabled MeteorParticleTrailPatcher.patch must return false");
            System.out.println("PASS: -Dstannum.meteorShowerFastTrail=false cleanly disables all meteor trail hooks.");
            return;
        }

        verifyRealJarBytecodeContracts();
        markBootstrapped();
        verifyCameraDistanceLodTiers();
        verifyFrustumCulling();
        int interpChecks = verifyInterpolationAndSamplingParity();
        int vertexChecks = verifyRibbonAndHeadFlareByteParity();
        verifyParticleTrailAsmPatcher();
        verifyScratchReuse();
        int faultVertices = verifyFaultInjectionAndCircuitBreakers();

        System.out.println("PASS: MeteorShower fast trail verified: real meteor_shower 0.0.4.2 + OctoLib 0.5.0.1 "
                + "BytecodeProbe contracts, 6 LOD tiers (20m..1000m), real Frustum culling, "
                + interpChecks + " interpolation/sampling parity points, "
                + vertexChecks + " byte-exact 16B direct + scalar fallback vertices vs FallenStarEntity, "
                + "ASM ParticleEngine guard patching, and "
                + faultVertices + " fault-injected circuit-breaker fallback vertices.");
    }

    private static void verifyRealJarBytecodeContracts() {
        ClassLoader cl = MeteorShowerTrailSmokeTest.class.getClassLoader();
        BytecodeProbe realProbe = BytecodeProbe.fromClassLoader(cl);
        check(MeteorShowerTrailCompat.matchesTrailContracts(realProbe),
                "Real meteor_shower 0.0.4.2 + OctoLib 0.5.0.1 must satisfy matchesTrailContracts");
        check(MeteorShowerTrailCompat.matchesConfigManagerContract(realProbe),
                "Real meteor_shower 0.0.4.2 must satisfy matchesConfigManagerContract");
        check(MeteorParticleTrailPatcher.isCompatible(realProbe),
                "Real meteor_shower 0.0.4.2 + OctoLib 0.5.0.1 must satisfy MeteorParticleTrailPatcher.isCompatible");
        check(realProbe.hasMethod("net.minecraft.client.renderer.culling.Frustum", "m_113006_", "(DDDDDD)Z"),
                "Real MC 1.20.1 Frustum must expose m_113006_(DDDDDD)Z");

        // Negative 1: missing meteor_shower
        BytecodeProbe missingMeteor = new BytecodeProbe(name ->
                name.startsWith("net.exmo.meteor_shower.") ? null : readClassNode(cl, name));
        check(!MeteorShowerTrailCompat.matchesTrailContracts(missingMeteor),
                "Missing meteor_shower must fail matchesTrailContracts");
        check(!MeteorShowerTrailCompat.matchesConfigManagerContract(missingMeteor),
                "Missing meteor_shower must fail matchesConfigManagerContract");
        check(!MeteorParticleTrailPatcher.isCompatible(missingMeteor),
                "Missing meteor_shower must fail MeteorParticleTrailPatcher.isCompatible");

        // Negative 2: missing OctoLib
        BytecodeProbe missingOcto = new BytecodeProbe(name ->
                name.startsWith("it.hurts.octostudios.octolib.") ? null : readClassNode(cl, name));
        check(!MeteorShowerTrailCompat.matchesTrailContracts(missingOcto),
                "Missing OctoLib must fail matchesTrailContracts");
        check(!MeteorParticleTrailPatcher.isCompatible(missingOcto),
                "Missing OctoLib must fail MeteorParticleTrailPatcher.isCompatible");

        // Negative 3: mutated FallenStarEntity.getViewerDistanceSq name
        BytecodeProbe mutatedStar = new BytecodeProbe(name -> {
            ClassNode node = readClassNode(cl, name);
            if (node == null || !"net.exmo.meteor_shower.content.entity.FallenStarEntity".equals(name)) {
                return node;
            }
            for (MethodNode m : node.methods) {
                if ("getViewerDistanceSq".equals(m.name)) {
                    m.name = "getViewerDistanceSqRenamed";
                }
            }
            return node;
        });
        check(!MeteorShowerTrailCompat.matchesTrailContracts(mutatedStar),
                "Renamed FallenStarEntity.getViewerDistanceSq must fail matchesTrailContracts");

        // Negative 4: mutated DefaultTrailBuffer.points field
        BytecodeProbe mutatedBuffer = new BytecodeProbe(name -> {
            ClassNode node = readClassNode(cl, name);
            if (node == null
                    || !"it.hurts.octostudios.octolib.modules.particles.trail.DefaultTrailBuffer".equals(name)) {
                return node;
            }
            node.fields.removeIf(f -> "points".equals(f.name));
            return node;
        });
        check(!MeteorShowerTrailCompat.matchesTrailContracts(mutatedBuffer),
                "Missing DefaultTrailBuffer.points must fail matchesTrailContracts");

        // Negative 5: missing mutation hook would leave the particle lookup decision stale.
        BytecodeProbe mutatedConfig = new BytecodeProbe(name -> {
            ClassNode node = readClassNode(cl, name);
            if (node == null || !"net.exmo.meteor_shower.config.TrailConfigManager".equals(name)) {
                return node;
            }
            node.methods.removeIf(m -> "setEntityTrail".equals(m.name));
            return node;
        });
        check(!MeteorShowerTrailCompat.matchesConfigManagerContract(mutatedConfig),
                "Missing TrailConfigManager.setEntityTrail must fail matchesConfigManagerContract");
    }

    private static void verifyCameraDistanceLodTiers() {
        // 20m -> HIGH (56, 1.0, cross=true, flare=true, width=1.0)
        var p20 = MeteorShowerTrailCompat.resolveQualityProfile(
                MeteorShowerTrailCompat.computeDistanceSq(20, 0, 0, 0, 0, 0));
        check(p20.maxPoints == 56 && p20.alphaScale == 1.0F && p20.crossRibbon
                && p20.drawHeadFlare && p20.widthScale == 1.0F, "20m LOD mismatch");
        check(p20 == MeteorShowerTrailCompat.resolveQualityProfile(55.0 * 55.0),
                "55m boundary must reuse singleton HIGH profile");

        // 60m -> MEDIUM (38, 0.86, cross=false, flare=true, width=0.92)
        var p60 = MeteorShowerTrailCompat.resolveQualityProfile(60.0 * 60.0);
        check(p60.maxPoints == 38 && p60.alphaScale == 0.86F && !p60.crossRibbon
                && p60.drawHeadFlare && p60.widthScale == 0.92F, "60m LOD mismatch");

        // 100m -> LOW (24, 0.72, cross=false, flare=false, width=0.82)
        var p100 = MeteorShowerTrailCompat.resolveQualityProfile(100.0 * 100.0);
        check(p100.maxPoints == 24 && p100.alphaScale == 0.72F && !p100.crossRibbon
                && !p100.drawHeadFlare && p100.widthScale == 0.82F, "100m LOD mismatch");

        // 200m -> FAR (24, 0.55, cross=false, flare=false, width=0.72)
        var p200 = MeteorShowerTrailCompat.resolveQualityProfile(200.0 * 200.0);
        check(p200.maxPoints == 24 && p200.alphaScale == 0.55F && !p200.crossRibbon
                && !p200.drawHeadFlare && p200.widthScale == 0.72F, "200m LOD mismatch");

        // 300m -> SKY_FAR (12, 0.55, cross=false, flare=false, width=0.72)
        var p300 = MeteorShowerTrailCompat.resolveQualityProfile(300.0 * 300.0);
        check(p300.maxPoints == 12 && p300.alphaScale == 0.55F && !p300.crossRibbon
                && !p300.drawHeadFlare && p300.widthScale == 0.72F, "300m LOD mismatch");

        // 600m & 1000m -> SKY_ULTRA_FAR (8, 0.55, cross=false, flare=false, width=0.72)
        var p600 = MeteorShowerTrailCompat.resolveQualityProfile(600.0 * 600.0);
        var p1000 = MeteorShowerTrailCompat.resolveQualityProfile(1000.0 * 1000.0);
        check(p600 == p1000 && p1000.maxPoints == 8 && p1000.alphaScale == 0.55F
                && !p1000.crossRibbon && !p1000.drawHeadFlare && p1000.widthScale == 0.72F,
                "600m/1000m LOD mismatch");
    }

    private static void verifyFrustumCulling() {
        // Real MC Frustum at camera (100, 70, 200) looking down -Z with 70 deg FOV, aspect 16:9, far=512
        Matrix4f modelView = new Matrix4f().identity();
        Matrix4f projection = new Matrix4f().perspective((float) Math.toRadians(70.0), 16.0F / 9.0F, 0.05F, 512.0F);
        Frustum frustum = new Frustum(modelView, projection);
        frustum.m_113002_(100.0D, 70.0D, 200.0D);

        // 1. Meteor strictly in front of camera (z = 100, 100m ahead along -Z)
        check(MeteorShowerTrailCompat.isBoxVisible(frustum, 95, 65, 90, 105, 85, 110),
                "Meteor in front of camera must be visible");

        // 2. Meteor behind camera (z = 260..320, behind +Z)
        check(!MeteorShowerTrailCompat.isBoxVisible(frustum, 95, 65, 260, 105, 85, 320),
                "Meteor strictly behind camera must be culled");

        // 3. Meteor far outside right side of frustum
        check(!MeteorShowerTrailCompat.isBoxVisible(frustum, 380, 65, 140, 420, 85, 160),
                "Meteor outside lateral FOV must be culled");

        // 4. Meteor whose head is off-screen left (x=0), but trail extends into frustum (x=100, z=100)
        check(MeteorShowerTrailCompat.isBoxVisible(frustum, 0, 68, 95, 105, 75, 105),
                "Meteor with trail crossing into frustum must NOT be culled");

        // 5. Null frustum conservatively visible
        check(MeteorShowerTrailCompat.isBoxVisible(null, 9999, 9999, 9999, 10000, 10000, 10000),
                "Null frustum must conservatively treat trail as visible");
    }

    private static int verifyInterpolationAndSamplingParity() throws Exception {
        TrailProvider dummyProvider = allocateDummyFallenStar();
        Method sampleMethod = FallenStarEntity.class.getDeclaredMethod("sampleTrailPoints", List.class, int.class);
        sampleMethod.setAccessible(true);

        Random rng = new Random(0x57A1_BEEFL);
        double[] rawX = new double[128], rawY = new double[128], rawZ = new double[128];
        double[] outX = new double[128], outY = new double[128], outZ = new double[128];
        double[] sampX = new double[128], sampY = new double[128], sampZ = new double[128];
        int totalChecked = 0;

        int[] rawSizes = {0, 1, 2, 3, 4, 5, 10, 25, 56, 96, 97};
        float[] partialTicks = {0.0F, 0.25F, 0.5F, 0.73F, 1.0F};
        int[] maxPointCaps = {8, 12, 24, 38, 56};

        for (int size : rawSizes) {
            List<Vec3> rawList = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                double x = (rng.nextDouble() - 0.5D) * 200.0D;
                double y = (rng.nextDouble() - 0.5D) * 200.0D;
                double z = (rng.nextDouble() - 0.5D) * 200.0D;
                rawList.add(new Vec3(x, y, z));
                rawX[i] = x;
                rawY[i] = y;
                rawZ[i] = z;
            }
            for (float pt : partialTicks) {
                List<Vec3> refInterp = dummyProvider.getTrailRenderPositions(rawList, pt);
                int optCount = MeteorShowerTrailCompat.interpolateTrailPositions(
                        rawX, rawY, rawZ, size, pt, outX, outY, outZ);
                check(optCount == refInterp.size(),
                        "Interpolation count mismatch for size=" + size + " pt=" + pt
                                + ": expected=" + refInterp.size() + " actual=" + optCount);
                for (int i = 0; i < optCount; i++) {
                    Vec3 r = refInterp.get(i);
                    check(Double.doubleToRawLongBits(outX[i]) == Double.doubleToRawLongBits(r.f_82479_)
                                    && Double.doubleToRawLongBits(outY[i]) == Double.doubleToRawLongBits(r.f_82480_)
                                    && Double.doubleToRawLongBits(outZ[i]) == Double.doubleToRawLongBits(r.f_82481_),
                            "Bitwise interpolation mismatch at i=" + i + " size=" + size + " pt=" + pt);
                    totalChecked++;
                }

                for (int cap : maxPointCaps) {
                    @SuppressWarnings("unchecked")
                    List<Vec3> refSampled = (List<Vec3>) sampleMethod.invoke(null, refInterp, cap);
                    int optSampled = MeteorShowerTrailCompat.sampleTrailPoints(
                            outX, outY, outZ, optCount, cap, sampX, sampY, sampZ);
                    check(optSampled == refSampled.size(),
                            "Sample count mismatch for size=" + optCount + " cap=" + cap);
                    for (int i = 0; i < optSampled; i++) {
                        Vec3 r = refSampled.get(i);
                        check(Double.doubleToRawLongBits(sampX[i]) == Double.doubleToRawLongBits(r.f_82479_)
                                        && Double.doubleToRawLongBits(sampY[i]) == Double.doubleToRawLongBits(r.f_82480_)
                                        && Double.doubleToRawLongBits(sampZ[i]) == Double.doubleToRawLongBits(r.f_82481_),
                                "Bitwise sample mismatch at i=" + i);
                        totalChecked++;
                    }
                }
            }
        }
        return totalChecked;
    }

    private static int verifyRibbonAndHeadFlareByteParity() throws Exception {
        FallenStarEntity star = allocateDummyFallenStar();
        TrailConfigData data = new TrailConfigData();
        data.setSize(1.35F);
        data.setMaxPoints(96);
        data.setFadeInColor("#EE44AAFF");
        data.setFadeOutColor("#10FF8822");
        star.setTrailConfigData(data);
        star.m_20256_(new Vec3(0.45D, -1.2D, -0.8D));

        // Access REAL FallenStarEntity geometry methods via reflection (avoids offline AT-protected
        // TesselatorUtils.<clinit> while exercising 100% real FallenStarEntity ribbon & head-flare code!)
        Method mNormalize = FallenStarEntity.class.getDeclaredMethod("normalizeOrNull", Vec3.class);
        Method mOrtho = FallenStarEntity.class.getDeclaredMethod("orthogonalVector", Vec3.class, Vec3.class, Vec3.class);
        Method mWidth = FallenStarEntity.class.getDeclaredMethod("computeTrailWidth", float.class, float.class);
        Method mLerp = FallenStarEntity.class.getDeclaredMethod("lerpArgb", int.class, int.class, float.class);
        Method mScaleAlpha = FallenStarEntity.class.getDeclaredMethod("scaleAlpha", int.class, float.class);
        Method mDrawRibbon = FallenStarEntity.class.getDeclaredMethod("drawRibbonQuad",
                VertexConsumer.class, Matrix4f.class, Vec3.class, Vec3.class, Vec3.class,
                float.class, float.class, int.class, int.class);
        Method mDrawHeadFlare = FallenStarEntity.class.getDeclaredMethod("drawHeadFlare",
                VertexConsumer.class, Matrix4f.class, Vec3.class, Vec3.class, float.class, int.class);
        mNormalize.setAccessible(true);
        mOrtho.setAccessible(true);
        mWidth.setAccessible(true);
        mLerp.setAccessible(true);
        mScaleAlpha.setAccessible(true);
        mDrawRibbon.setAccessible(true);
        mDrawHeadFlare.setAccessible(true);

        Vec3 worldUp = new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 worldForward = new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 worldRight = new Vec3(1.0D, 0.0D, 0.0D);

        int fadeIn = star.getTrailFadeInColor();
        int fadeOut = star.getTrailFadeOutColor();
        double trailScale = star.getTrailScale();

        // Exercise all distinct LOD profiles: HIGH (20m), MEDIUM (70m), LOW (110m), SKY_ULTRA_FAR (600m)
        MeteorShowerTrailCompat.QualityProfile[] profiles = {
                MeteorShowerTrailCompat.resolveQualityProfile(20.0D * 20.0D),
                MeteorShowerTrailCompat.resolveQualityProfile(70.0D * 70.0D),
                MeteorShowerTrailCompat.resolveQualityProfile(110.0D * 110.0D),
                MeteorShowerTrailCompat.resolveQualityProfile(600.0D * 600.0D)
        };

        List<Matrix4f> matrices = List.of(
                new Matrix4f().identity(),
                new Matrix4f().translation(-12.5F, 48.25F, -91.75F).rotateXYZ(0.42F, -1.15F, 0.27F),
                new Matrix4f().perspective(1.22F, 1.77F, 0.05F, 512.0F).translate(4.0F, -2.5F, -30.0F)
        );

        // Diverse trails: diagonal, 95-pt long, pure vertical (WORLD_FORWARD fallback!), duplicate point (skip!)
        List<List<Vec3>> trails = new ArrayList<>();
        trails.add(buildLinearTrail(12, new Vec3(0, 0, 0), new Vec3(0.6, -1.1, -0.9)));
        trails.add(buildLinearTrail(95, new Vec3(0, 0, 0), new Vec3(-0.9, -0.4, 0.7)));
        trails.add(buildLinearTrail(20, new Vec3(0, 0, 0), new Vec3(0.0, -1.5, 0.0)));
        List<Vec3> withDup = new ArrayList<>(buildLinearTrail(16, new Vec3(0, 0, 0), new Vec3(0.3, -0.8, 0.5)));
        withDup.add(5, withDup.get(5));
        trails.add(withDup);

        int totalVertices = 0;
        Vector4f scratchVec = new Vector4f();

        for (int pIdx = 0; pIdx < profiles.length; pIdx++) {
            var profile = profiles[pIdx];
            float baseWidth = (float) (trailScale * (double) profile.widthScale);
            for (int tIdx = 0; tIdx < trails.size(); tIdx++) {
                List<Vec3> rawTrail = trails.get(tIdx);
                double[] xs = new double[rawTrail.size()];
                double[] ys = new double[rawTrail.size()];
                double[] zs = new double[rawTrail.size()];
                for (int i = 0; i < rawTrail.size(); i++) {
                    xs[i] = rawTrail.get(i).f_82479_;
                    ys[i] = rawTrail.get(i).f_82480_;
                    zs[i] = rawTrail.get(i).f_82481_;
                }
                double[] sampX = new double[rawTrail.size()];
                double[] sampY = new double[rawTrail.size()];
                double[] sampZ = new double[rawTrail.size()];
                int sampledCount = MeteorShowerTrailCompat.sampleTrailPoints(
                        xs, ys, zs, rawTrail.size(), profile.maxPoints, sampX, sampY, sampZ);
                List<Vec3> sampledList = new ArrayList<>(sampledCount);
                for (int i = 0; i < sampledCount; i++) {
                    sampledList.add(new Vec3(sampX[i], sampY[i], sampZ[i]));
                }

                for (int mIdx = 0; mIdx < matrices.size(); mIdx++) {
                    Matrix4f mat = new Matrix4f(matrices.get(mIdx));
                    int cap = 1024 * STRIDE + 128;

                    // 1. Reference: execute exact FallenStarEntity.draw3dTrail logic calling REAL FallenStarEntity methods
                    ByteBuffer refBuf = allocateSentinelBuffer(cap);
                    ReferencePositionColorConsumer refConsumer = new ReferencePositionColorConsumer(refBuf, 0);
                    int startColor = (int) mScaleAlpha.invoke(null, fadeIn, profile.alphaScale);
                    int endColor = (int) mScaleAlpha.invoke(null, fadeOut, profile.alphaScale);
                    int segCount = sampledList.size() - 1;
                    for (int i = 0; i < segCount; i++) {
                        Vec3 pos0 = sampledList.get(i);
                        Vec3 pos1 = sampledList.get(i + 1);
                        Vec3 tangent = (Vec3) mNormalize.invoke(null, pos1.m_82546_(pos0));
                        if (tangent == null) {
                            continue;
                        }
                        Vec3 normal = (Vec3) mOrtho.invoke(null, tangent, worldUp, worldForward);
                        Vec3 binormal = (Vec3) mOrtho.invoke(null, tangent, normal != null ? normal : worldRight, worldRight);
                        if (normal == null || binormal == null) {
                            continue;
                        }
                        float progress0 = (float) i / (float) segCount;
                        float progress1 = (float) (i + 1) / (float) segCount;
                        float w0 = (float) mWidth.invoke(null, baseWidth, progress0);
                        float w1 = (float) mWidth.invoke(null, baseWidth, progress1);
                        int c0 = (int) mLerp.invoke(null, startColor, endColor, progress0);
                        int c1 = (int) mLerp.invoke(null, startColor, endColor, progress1);
                        mDrawRibbon.invoke(star, refConsumer, mat, pos0, pos1, normal, w0, w1, c0, c1);
                        if (profile.crossRibbon) {
                            mDrawRibbon.invoke(star, refConsumer, mat, pos0, pos1, binormal,
                                    w0 * 0.92F, w1 * 0.92F, c0, c1);
                        }
                    }
                    if (profile.drawHeadFlare && !sampledList.isEmpty()) {
                        Vec3 headPos = sampledList.get(0);
                        Vec3 headDir = sampledList.size() > 1
                                ? sampledList.get(1).m_82546_(headPos) : star.m_20184_();
                        int headColor = (int) mScaleAlpha.invoke(null, fadeIn, Math.min(1.0F, profile.alphaScale * 1.2F));
                        mDrawHeadFlare.invoke(star, refConsumer, mat, headPos, headDir, baseWidth * 1.3F, headColor);
                    }
                    check(refConsumer.vertices > 0 && (refConsumer.vertices & 3) == 0,
                            "Expected non-empty quad vertices from real FallenStarEntity methods");

                    // 2. Optimized Path A: Direct 16B off-heap writer
                    MockPositionColorBuffer directTarget = new MockPositionColorBuffer(cap);
                    ReferencePositionColorConsumer unusedFallback = new ReferencePositionColorConsumer(
                            allocateSentinelBuffer(128), 0);
                    MeteorShowerTrailCompat.emitTrailGeometry(unusedFallback, directTarget, mat,
                            sampX, sampY, sampZ, sampledCount, profile,
                            fadeIn, fadeOut, baseWidth, 0.45D, -1.2D, -0.8D, scratchVec);
                    check(unusedFallback.vertices == 0, "Direct 16B path must not touch slow consumer");
                    check(directTarget.vertices == refConsumer.vertices,
                            "Direct vertex count mismatch on profile=" + pIdx + " trail=" + tIdx + " mat=" + mIdx
                                    + ": expected=" + refConsumer.vertices + " actual=" + directTarget.vertices);
                    assertBufferPrefixEqual("direct-16B-p" + pIdx + "-t" + tIdx + "-m" + mIdx,
                            refBuf, directTarget.buffer, refConsumer.vertices * STRIDE);
                    totalVertices += directTarget.vertices;

                    // 3. Optimized Path B: Shader / wrapped consumer scalar fallback (directTarget == null)
                    ByteBuffer scalarBuf = allocateSentinelBuffer(cap);
                    ReferencePositionColorConsumer scalarConsumer = new ReferencePositionColorConsumer(scalarBuf, 0);
                    MeteorShowerTrailCompat.emitTrailGeometry(scalarConsumer, null, mat,
                            sampX, sampY, sampZ, sampledCount, profile,
                            fadeIn, fadeOut, baseWidth, 0.45D, -1.2D, -0.8D, scratchVec);
                    check(scalarConsumer.vertices == refConsumer.vertices,
                            "Scalar fallback vertex count mismatch");
                    assertBufferPrefixEqual("scalar-fallback-p" + pIdx + "-t" + tIdx + "-m" + mIdx,
                            refBuf, scalarBuf, refConsumer.vertices * STRIDE);
                    totalVertices += scalarConsumer.vertices;
                }
            }
        }
        return totalVertices;
    }

    private static void verifyParticleTrailAsmPatcher() throws Exception {
        ClassLoader cl = MeteorShowerTrailSmokeTest.class.getClassLoader();
        byte[] mixinBytes = readClassBytes(cl, "net.exmo.meteor_shower.mixin.trails.particle.ParticleEngineMixin");
        check(mixinBytes != null, "Expected meteor_shower ParticleEngineMixin on classpath");

        ClassNode mixinNode = new ClassNode();
        new ClassReader(mixinBytes).accept(mixinNode, 0);
        MethodNode realCreateParticle = null;
        for (MethodNode m : mixinNode.methods) {
            if ("createParticle".equals(m.name)) {
                realCreateParticle = m;
                break;
            }
        }
        check(realCreateParticle != null, "Expected createParticle method in meteor_shower ParticleEngineMixin");

        // Build synthetic ParticleEngine target ClassNode containing merged handler$zba000$createParticle
        ClassNode syntheticEngine = new ClassNode();
        syntheticEngine.version = Opcodes.V17;
        syntheticEngine.access = Opcodes.ACC_PUBLIC;
        syntheticEngine.name = "io/github/stannummc/stannum/compat/SyntheticParticleEngineTest";
        syntheticEngine.superName = "java/lang/Object";

        MethodNode merged = new MethodNode(Opcodes.ACC_PRIVATE, "handler$zba000$createParticle",
                realCreateParticle.desc, null, null);
        realCreateParticle.accept(merged);
        syntheticEngine.methods.add(merged);

        int beforeCount = merged.instructions.size();
        check(MeteorParticleTrailPatcher.patch(syntheticEngine),
                "MeteorParticleTrailPatcher.patch must succeed on real merged ParticleEngineMixin handler");
        check(merged.instructions.size() > beforeCount, "Guard instructions must be prepended");
        check(!MeteorParticleTrailPatcher.patch(syntheticEngine),
                "Second patch call must be idempotent and return false");

        // Verify the first instruction is INVOKESTATIC MeteorShowerTrailCompat.shouldSkipParticleTrailLookup()Z
        AbstractInsnNode first = merged.instructions.getFirst();
        check(first instanceof MethodInsnNode call
                        && "io/github/stannummc/stannum/compat/MeteorShowerTrailCompat".equals(call.owner)
                        && "shouldSkipParticleTrailLookup".equals(call.name),
                "First instruction must be shouldSkipParticleTrailLookup guard");

        // Emit valid bytecode with COMPUTE_FRAMES and verify via real JVM ClassLoader load!
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        syntheticEngine.accept(cw);
        byte[] patchedBytes = cw.toByteArray();
        Class<?> defined = new ClassLoader(cl) {
            Class<?> define(byte[] b) {
                return defineClass("io.github.stannummc.stannum.compat.SyntheticParticleEngineTest", b, 0, b.length);
            }
        }.define(patchedBytes);
        check(defined.getDeclaredMethods().length == 1, "Patched class must load cleanly into JVM");

        // Negative: empty ClassNode -> returns false cleanly
        ClassNode empty = new ClassNode();
        empty.methods = new ArrayList<>();
        check(!MeteorParticleTrailPatcher.patch(empty), "Empty ClassNode must return false");

        // Negative: ambiguous duplicate handlers -> refuses to mutate either!
        ClassNode dup = new ClassNode();
        dup.methods = new ArrayList<>();
        MethodNode m1 = new MethodNode(Opcodes.ACC_PRIVATE, "handler$a$createParticle", realCreateParticle.desc, null, null);
        MethodNode m2 = new MethodNode(Opcodes.ACC_PRIVATE, "handler$b$createParticle", realCreateParticle.desc, null, null);
        realCreateParticle.accept(m1);
        realCreateParticle.accept(m2);
        int origM1 = m1.instructions.size();
        int origM2 = m2.instructions.size();
        dup.methods.add(m1);
        dup.methods.add(m2);
        check(!MeteorParticleTrailPatcher.patch(dup), "Ambiguous duplicate handlers must be rejected");
        check(m1.instructions.size() == origM1 && m2.instructions.size() == origM2,
                "Rejected ClassNode must not be mutated");
    }

    private static void verifyScratchReuse() {
        MeteorShowerTrailCompat.TrailScratch scratch = new MeteorShowerTrailCompat.TrailScratch();
        double[] initialRaw = scratch.rawX;
        scratch.ensureCapacity(97);
        check(scratch.rawX == initialRaw, "Scratch must reuse array for <= 128 points");
        scratch.ensureCapacity(200);
        check(scratch.rawX.length >= 200 && scratch.interpZ.length >= 200 && scratch.sampledZ.length >= 200,
                "Scratch must grow all primitive arrays together");
        double[] grownRaw = scratch.rawX;
        scratch.ensureCapacity(200);
        check(scratch.rawX == grownRaw, "Scratch must reuse grown array without reallocating");
    }

    private static int verifyFaultInjectionAndCircuitBreakers() {
        check(!MeteorShowerTrailCompat.isDirectWriteTripped(), "Direct breaker must start untripped");
        check(!MeteorShowerTrailCompat.isTrailRenderTripped(), "Trail render breaker must start untripped");

        // Inject LinkageError inside ShaderEntityBufferAccess.stannum$reserveQuads during emitTrailGeometry
        List<Vec3> trail = buildLinearTrail(14, new Vec3(0, 0, 0), new Vec3(0.5, -0.9, -0.4));
        double[] xs = new double[trail.size()], ys = new double[trail.size()], zs = new double[trail.size()];
        for (int i = 0; i < trail.size(); i++) {
            xs[i] = trail.get(i).f_82479_;
            ys[i] = trail.get(i).f_82480_;
            zs[i] = trail.get(i).f_82481_;
        }
        Matrix4f mat = new Matrix4f().translation(5F, 12F, -40F).rotateY(0.6F);
        var profile = MeteorShowerTrailCompat.resolveQualityProfile(0.0D);
        int fadeIn = 0xEE44AAFF, fadeOut = 0x10FF8822;
        int cap = 512 * STRIDE;

        // Expected bytes via clean scalar consumer
        ByteBuffer refBuf = allocateSentinelBuffer(cap);
        ReferencePositionColorConsumer refConsumer = new ReferencePositionColorConsumer(refBuf, 0);
        MeteorShowerTrailCompat.emitTrailGeometry(refConsumer, null, mat, xs, ys, zs, trail.size(),
                profile, fadeIn, fadeOut, 1.2F, 0.5, -0.9, -0.4, new Vector4f());

        // Faulty direct target throws LinkageError -> trips directWriteTripped, commits 0 direct verts,
        // and recovers 100% byte-identically into fallback consumer!
        MockPositionColorBuffer throwingDirect = new MockPositionColorBuffer(cap);
        throwingDirect.throwOnReserve = true;
        ByteBuffer recoveredBuf = allocateSentinelBuffer(cap);
        ReferencePositionColorConsumer recoveredConsumer = new ReferencePositionColorConsumer(recoveredBuf, 0);
        MeteorShowerTrailCompat.emitTrailGeometry(recoveredConsumer, throwingDirect, mat, xs, ys, zs, trail.size(),
                profile, fadeIn, fadeOut, 1.2F, 0.5, -0.9, -0.4, new Vector4f());

        check(MeteorShowerTrailCompat.isDirectWriteTripped(),
                "Throwable during direct reserve must trip directWriteTripped breaker");
        check(throwingDirect.vertices == 0,
                "Throwing direct buffer must have 0 committed vertices");
        check(recoveredConsumer.vertices == refConsumer.vertices,
                "Recovered fallback consumer must emit all vertices");
        assertBufferPrefixEqual("fault-direct-fallback", refBuf, recoveredBuf, refConsumer.vertices * STRIDE);
        check(hasWarning("meteorShowerDirectBuffer"),
                "Direct write fault must record OptimizationWarnings notice");

        // Verify remaining circuit breakers + lockout semantics
        MeteorShowerTrailCompat.tripDistanceLod("test.distance", new IllegalStateException("sim-lod"));
        check(MeteorShowerTrailCompat.isDistanceLodTripped() && hasWarning("meteorShowerDistanceLod"),
                "Distance LOD circuit breaker failed");
        check(MeteorShowerTrailCompat.tryComputeCameraDistanceSq(null) < 0.0D,
                "Tripped distance LOD must return < 0");

        MeteorShowerTrailCompat.tripParticleSkip("test.particle", new IllegalStateException("sim-particle"));
        check(MeteorShowerTrailCompat.isParticleSkipTripped()
                        && !MeteorShowerTrailCompat.shouldSkipParticleTrailLookup()
                        && hasWarning("meteorShowerParticleTrailSkip"),
                "Particle skip circuit breaker failed");

        MeteorShowerTrailCompat.tripTrailRender("test.render", new IllegalStateException("sim-render"));
        check(MeteorShowerTrailCompat.isTrailRenderTripped()
                        && !MeteorShowerTrailCompat.tryRenderLevelStage(null)
                        && hasWarning("meteorShowerFastTrail"),
                "Trail render circuit breaker failed");

        return recoveredConsumer.vertices;
    }

    private static List<Vec3> buildLinearTrail(int count, Vec3 start, Vec3 step) {
        List<Vec3> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(new Vec3(start.f_82479_ + step.f_82479_ * i,
                    start.f_82480_ + step.f_82480_ * i,
                    start.f_82481_ + step.f_82481_ * i));
        }
        return out;
    }

    private static ClassNode readClassNode(ClassLoader cl, String className) {
        byte[] bytes = readClassBytes(cl, className);
        if (bytes == null) {
            return null;
        }
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static byte[] readClassBytes(ClassLoader cl, String className) {
        try (var stream = cl.getResourceAsStream(className.replace('.', '/') + ".class")) {
            return stream != null ? stream.readAllBytes() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void markBootstrapped() throws Exception {
        net.minecraft.SharedConstants.m_142977_();
        Field bootstrapped = net.minecraft.server.Bootstrap.class.getDeclaredField("f_135867_");
        bootstrapped.setAccessible(true);
        bootstrapped.setBoolean(null, true);
        Class.forName("net.minecraft.core.registries.BuiltInRegistries");
    }

    private static FallenStarEntity allocateDummyFallenStar() throws Exception {
        return (FallenStarEntity) allocateInstance(FallenStarEntity.class);
    }

    private static Object allocateInstance(Class<?> cls) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);
        return allocate.invoke(unsafe, cls);
    }

    private static ByteBuffer allocateSentinelBuffer(int capacity) {
        ByteBuffer buf = ByteBuffer.allocateDirect(capacity).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < capacity; i++) {
            buf.put(i, (byte) ((i * 29 + 0x5A) & 0xFF));
        }
        return buf;
    }

    private static void assertBufferPrefixEqual(String label, ByteBuffer expected, ByteBuffer actual, int length) {
        for (int i = 0; i < length; i++) {
            byte eb = expected.get(i);
            byte ab = actual.get(i);
            if (eb != ab) {
                throw new AssertionError("Byte mismatch (" + label + ") at byte " + i
                        + " (v=" + (i / STRIDE) + ", off=" + (i % STRIDE) + "): expected=0x"
                        + Integer.toHexString(eb & 0xFF) + " actual=0x" + Integer.toHexString(ab & 0xFF));
            }
        }
    }

    private static boolean hasWarning(String optimization) {
        for (OptimizationWarnings.Notice n : OptimizationWarnings.snapshot()) {
            if (optimization.equals(n.optimization())) {
                return true;
            }
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class ReferencePositionColorConsumer implements VertexConsumer {
        final ByteBuffer buffer;
        int nextByte;
        int vertices;

        ReferencePositionColorConsumer(ByteBuffer buffer, int startByte) {
            this.buffer = buffer;
            this.nextByte = startByte;
        }

        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            buffer.putFloat(nextByte, (float) x);
            buffer.putFloat(nextByte + 4, (float) y);
            buffer.putFloat(nextByte + 8, (float) z);
            nextByte += 12;
            return this;
        }

        @Override
        public VertexConsumer m_6122_(int r, int g, int b, int a) {
            buffer.put(nextByte, (byte) r);
            buffer.put(nextByte + 1, (byte) g);
            buffer.put(nextByte + 2, (byte) b);
            buffer.put(nextByte + 3, (byte) a);
            nextByte += 4;
            return this;
        }

        @Override public VertexConsumer m_7421_(float u, float v) { return this; }
        @Override public VertexConsumer m_7122_(int u, int v) { return this; }
        @Override public VertexConsumer m_7120_(int u, int v) { return this; }
        @Override public VertexConsumer m_5601_(float x, float y, float z) { return this; }
        @Override public void m_5752_() { vertices++; }
        @Override public void m_7404_(int r, int g, int b, int a) {}
        @Override public void m_141991_() {}
    }

    private static final class MockPositionColorBuffer implements ShaderEntityBufferAccess {
        final ByteBuffer buffer;
        int nextByte;
        int vertices;
        boolean throwOnReserve;

        MockPositionColorBuffer(int capacity) {
            this.buffer = allocateSentinelBuffer(capacity);
        }

        @Override
        public long stannum$reserveQuads(VertexFormat expectedFormat, int stride, int count) {
            if (throwOnReserve) {
                throw new LinkageError("Simulated POSITION_COLOR direct reserve fault");
            }
            if (expectedFormat != DefaultVertexFormat.f_85815_ || stride != STRIDE
                    || count <= 0 || (count & 3) != 0 || count > 1024) {
                return 0L;
            }
            if (nextByte + (count + 1) * stride > buffer.capacity()) {
                return 0L;
            }
            return MemoryUtil.memAddress(buffer, nextByte);
        }

        @Override
        public void stannum$commitQuads(int stride, int count) {
            check(stride == STRIDE, "Unexpected stride commit: " + stride);
            nextByte += count * stride;
            vertices += count;
        }
    }
}
