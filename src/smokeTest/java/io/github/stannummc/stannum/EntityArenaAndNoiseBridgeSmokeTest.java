package io.github.stannummc.stannum;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubePerFace;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.pojo.FaceItem;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.pojo.FaceUVsItem;
import com.github.tartaricacid.simplebedrockmodel.client.compat.sodium.SodiumBedrockCubeBox;
import com.github.tartaricacid.simplebedrockmodel.client.compat.sodium.SodiumBedrockCubePerFace;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import com.tacz.guns.client.model.bedrock.BedrockVertex;
import io.github.stannummc.stannum.compat.BatchNoiseCompat;
import io.github.stannummc.stannum.compat.FastBiomeBatchCompat;
import io.github.stannummc.stannum.compat.PackedGeckoLibGeometry;
import io.github.stannummc.stannum.compat.PackedLlibraryGeometry;
import io.github.stannummc.stannum.compat.PackedMaidBedrockGeometry;
import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;
import io.github.stannummc.stannum.compat.embeddium.DirectQuadSortCompat;
import io.github.stannummc.stannum.compat.embeddium.XhfpTerrainBatchCompat;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import io.github.stannummc.stannum.engine.AdvancedModelBoxArenaPatcher;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.GeckoLibArenaPatcher;
import io.github.stannummc.stannum.engine.MaidBedrockArenaPatcher;
import io.github.stannummc.stannum.engine.terrain.DirectQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.XhfpTerrainBatchPatcher;
import io.github.stannummc.stannum.engine.worldgen.BatchNoisePatcher;
import io.github.stannummc.stannum.engine.worldgen.FastBiomeBatchPatcher;
import io.github.stannummc.stannum.natives.NativeEntityArena;
import io.github.stannummc.stannum.natives.NativeKernels;
import io.github.stannummc.stannum.natives.NativeNoiseBatch;
import io.github.stannummc.stannum.natives.NativeTerrain;
import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import io.github.stannummc.stannum.resources.PackedTacZGeometry;
import io.github.stannummc.stannum.resources.ShaderEntityQuadWriter;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBufferSorter;
import me.jellysquid.mods.sodium.client.util.NativeBuffer;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.irisshaders.iris.vertices.NormalHelper;
import net.irisshaders.iris.vertices.views.QuadView;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.phys.Vec3;
import org.embeddedt.embeddium.render.chunk.sorting.TranslucentQuadAnalyzer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Offline verification suite for ABI 7 zero-copy entity arena bridges (TacZ, Citadel/Lionfish,
 * LLibrary/Mowzie's Mobs), vanilla worldgen batch noise ({@link BatchNoiseCompat}), Oculus XHFP
 * deferred terrain finalizer ({@link XhfpTerrainBatchCompat}), and Embeddium zero-copy quad sort
 * ({@link DirectQuadSortCompat}).
 *
 * <p>Supports modes via CLI arg:
 * <ul>
 *   <li>{@code --mode=native} (default): requires ABI 7 DLL loaded and verifies full native + fallback parity.</li>
 *   <li>{@code --mode=no-native}: requires {@code -Dstannum.native=false} and verifies graceful fallback.</li>
 *   <li>{@code --mode=kill-switches}: requires all bridge kill-switches {@code =false} and verifies clean bypass.</li>
 * </ul>
 */
public final class EntityArenaAndNoiseBridgeSmokeTest {
    private static final Path DEFAULT_MC_DIR = TestPaths.minecraft();
    private static final double NOISE_EPS = 1e-12;

    public static void main(String[] args) throws Exception {
        String mode = "native";
        for (String arg : args) {
            if (arg.startsWith("--mode=")) {
                mode = arg.substring("--mode=".length());
            }
        }
        net.minecraft.SharedConstants.m_142977_();
        net.minecraft.server.Bootstrap.m_135870_();
        bootstrapOfflineModelVertex();

        if ("kill-switches".equals(mode)) {
            verifyKillSwitches();
            System.out.println("PASS: EntityArenaAndNoiseBridgeSmokeTest (--mode=kill-switches)");
            return;
        }

        if ("no-native".equals(mode)) {
            require(!NativeKernels.isAvailable(), "Expected NativeKernels unavailable in --mode=no-native");
            verifyBytecodeContractsAndPatchers();
            verifyCitadelDeoptHardeningParity();
            verifyLlibraryFallbackAndGuards();
            verifyGeckoLibUnavailableFallback();
            verifyMaidBedrockUnavailableFallback();
            verifyXhfpJavaFallbackAndParity(false);
            verifyNoiseUnavailableFallback();
            verifyFlatCacheAndCache2DMissMemo();
            verifyFastBiomeBatchParityAndSpeedup(false);
            verifyDirectSortUnavailableFallback();
            System.out.println("PASS: EntityArenaAndNoiseBridgeSmokeTest (--mode=no-native)");
            return;
        }

        // Full native ABI 8 mode
        require(NativeKernels.isAvailable(), "NativeKernels must be loaded in --mode=native");
        require(NativeKernels.getAbiVersion() == 8, "Expected ABI 8, got " + NativeKernels.getAbiVersion());
        require(NativeEntityArena.isAvailable(), "NativeEntityArena must be available");
        require(NativeNoiseBatch.isAvailable(), "NativeNoiseBatch must be available");
        require(NativeTerrain.isXhfpAvailable(), "NativeTerrain XHFP must be available");
        require(NativeTerrain.isSortDirectAvailable(), "NativeTerrain direct sort must be available");

        verifyBytecodeContractsAndPatchers();
        verifyCitadelDeoptHardeningParity();
        verifyEntityArenaBridgesParity();
        verifyLlibraryFallbackAndGuards();
        verifyBatchNoiseParity();
        verifyFlatCacheAndCache2DMissMemo();
        verifyFastBiomeBatchParityAndSpeedup(true);
        verifyXhfpJavaFallbackAndParity(true);
        verifyDirectQuadSortParity();

        System.out.println("PASS: EntityArenaAndNoiseBridgeSmokeTest (--mode=native, ABI="
                + NativeKernels.getAbiVersion() + ", AVX2+FMA=" + NativeKernels.hasAvx2Fma() + ")");
    }

    // ============================= 1. BYTECODE CONTRACTS & PATCHERS =============================

    private static void verifyBytecodeContractsAndPatchers() throws Exception {
        Path modsDir = TestPaths.mods(DEFAULT_MC_DIR);
        Path srgJar = DEFAULT_MC_DIR.resolve(
                "libraries/net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar");
        Path mowzieJar = modsDir.resolve("mowziesmobs-1.7.2.jar");
        Path geckoJar = modsDir.resolve("geckolib-forge-1.20.1-4.4.9.jar");
        Path maidJar = modsDir.resolve("touhoulittlemaid-1.5.2-forge+mc1.20.1.jar");
        Path mekalusJar = modsDir.resolve("mekalus-mc1.20.1-1.8.0.1.jar");
        Path embeddiumJar = modsDir.resolve("embeddium-0.3.31+mc1.20.1.jar");
        Path noiseBoostJar = modsDir.resolve("noise_boost-1.2.2.jar");

        require(Files.isRegularFile(srgJar), "Missing vanilla SRG JAR: " + srgJar);
        require(Files.isRegularFile(mowzieJar), "Missing mowziesmobs JAR: " + mowzieJar);
        require(Files.isRegularFile(geckoJar), "Missing geckolib JAR: " + geckoJar);
        require(Files.isRegularFile(maidJar), "Missing touhoulittlemaid JAR: " + maidJar);
        require(Files.isRegularFile(mekalusJar), "Missing mekalus JAR: " + mekalusJar);
        require(Files.isRegularFile(embeddiumJar), "Missing embeddium JAR: " + embeddiumJar);
        require(Files.isRegularFile(noiseBoostJar), "Missing noise_boost JAR: " + noiseBoostJar);

        verifyLlibraryPatcherContracts(mowzieJar, embeddiumJar);
        verifyGeckoLibPatcherContracts(geckoJar, embeddiumJar);
        verifyMaidBedrockPatcherContracts(maidJar, embeddiumJar);
        verifyBatchNoisePatcherContracts(srgJar, noiseBoostJar);
        verifyFastBiomeBatchPatcherContracts(srgJar, noiseBoostJar);
        verifyXhfpPatcherContracts(mekalusJar, embeddiumJar);
        verifyDirectSortPatcherContracts(embeddiumJar);
    }

    private static void verifyLlibraryPatcherContracts(Path mowzieJar, Path embeddiumJar) throws Exception {
        // Dependency missing -> false (both empty and missing Embeddium ModelVertex API)
        require(!AdvancedModelBoxArenaPatcher.matches(probeForJars()),
                "AdvancedModelBoxArenaPatcher must return false when mowziesmobs is absent");
        require(!AdvancedModelBoxArenaPatcher.matches(probeForJars(mowzieJar)),
                "AdvancedModelBoxArenaPatcher must return false when Embeddium/Sodium ModelVertex is absent");

        BytecodeProbe probe = probeForJars(mowzieJar, embeddiumJar);
        require(AdvancedModelBoxArenaPatcher.matches(probe),
                "AdvancedModelBoxArenaPatcher must match real mowziesmobs-1.7.2.jar + embeddium");

        // Patch real ModelBox, AdvancedModelRenderer, BasicModelRenderer
        ClassNode modelBox = readClassFromJar(mowzieJar, AdvancedModelBoxArenaPatcher.MODEL_BOX_TARGET);
        require(AdvancedModelBoxArenaPatcher.patchModelBox(modelBox), "patchModelBox failed");
        require(AdvancedModelBoxArenaPatcher.patchModelBox(modelBox), "patchModelBox must be idempotent");
        require(modelBox.interfaces.contains("io/github/stannummc/stannum/compat/PackedLlibraryGeometry$Holder"),
                "ModelBox must implement PackedLlibraryGeometry$Holder");
        require(hasMethod(modelBox, "stannum$packedGeometry", "()[F"), "Missing packedGeometry accessor");
        require(hasMethod(modelBox, "stannum$isStandardModelBox", "()Z"), "Missing isStandardModelBox guard");
        require(countStaticCalls(findMethod(modelBox, "<init>", "(IIFFFFFFFFFZFF)V"),
                "io/github/stannummc/stannum/compat/PackedLlibraryGeometry", "packBox") == 1,
                "ModelBox.<init> must invoke packBox exactly once");
        verifyWritableClass(modelBox);

        ClassNode advRenderer = readClassFromJar(mowzieJar, AdvancedModelBoxArenaPatcher.ADVANCED_RENDERER_TARGET);
        require(AdvancedModelBoxArenaPatcher.patchAdvancedRenderer(advRenderer), "patchAdvancedRenderer failed");
        require(AdvancedModelBoxArenaPatcher.patchAdvancedRenderer(advRenderer), "patchAdvancedRenderer idempotent");
        MethodNode doRender = findMethodByName(advRenderer, "doRender");
        require(doRender != null, "Missing AdvancedModelRenderer.doRender");
        require(countStaticCalls(doRender, "io/github/stannummc/stannum/compat/PackedLlibraryGeometry", "renderCubes") == 1,
                "AdvancedModelRenderer.doRender must invoke renderCubes exactly once");
        // Verify renderCubes runs AFTER mat4Override / mat3Override writes to locals 9 & 10
        int lastOverrideStore = -1;
        int renderCubesIdx = -1;
        AbstractInsnNode[] insns = doRender.instructions.toArray();
        for (int i = 0; i < insns.length; i++) {
            if (insns[i] instanceof VarInsnNode v && v.getOpcode() == Opcodes.ASTORE && (v.var == 9 || v.var == 10)) {
                lastOverrideStore = i;
            }
            if (insns[i] instanceof MethodInsnNode m
                    && "io/github/stannummc/stannum/compat/PackedLlibraryGeometry".equals(m.owner)
                    && "renderCubes".equals(m.name)) {
                renderCubesIdx = i;
            }
        }
        require(lastOverrideStore >= 0 && renderCubesIdx > lastOverrideStore,
                "renderCubes hook must execute AFTER mat4Override/mat3Override stores (override="
                        + lastOverrideStore + ", hook=" + renderCubesIdx + ")");
        verifyWritableClass(advRenderer);

        ClassNode basicRenderer = readClassFromJar(mowzieJar, AdvancedModelBoxArenaPatcher.BASIC_RENDERER_TARGET);
        require(AdvancedModelBoxArenaPatcher.patchBasicRenderer(basicRenderer), "patchBasicRenderer failed");
        require(AdvancedModelBoxArenaPatcher.patchBasicRenderer(basicRenderer), "patchBasicRenderer idempotent");
        verifyWritableClass(basicRenderer);

        // Mutated structure -> must decline cleanly
        ClassNode mutatedBox = readClassFromJar(mowzieJar, AdvancedModelBoxArenaPatcher.MODEL_BOX_TARGET);
        mutatedBox.fields.removeIf(f -> "posX1".equals(f.name));
        require(!AdvancedModelBoxArenaPatcher.patchModelBox(mutatedBox),
                "Mutated ModelBox without posX1 must decline patch");

        ClassNode mutatedRenderer = readClassFromJar(mowzieJar, AdvancedModelBoxArenaPatcher.ADVANCED_RENDERER_TARGET);
        mutatedRenderer.fields.removeIf(f -> "cubeList".equals(f.name));
        require(!AdvancedModelBoxArenaPatcher.patchAdvancedRenderer(mutatedRenderer),
                "Mutated AdvancedModelRenderer without cubeList must decline patch");
    }

    private static void verifyGeckoLibPatcherContracts(Path geckoJar, Path embeddiumJar) throws Exception {
        require(!GeckoLibArenaPatcher.matches(probeForJars()),
                "GeckoLibArenaPatcher must return false when geckolib is absent");
        require(!GeckoLibArenaPatcher.matches(probeForJars(geckoJar)),
                "GeckoLibArenaPatcher must return false when Embeddium/Sodium ModelVertex is absent");

        BytecodeProbe probe = probeForJars(geckoJar, embeddiumJar);
        require(GeckoLibArenaPatcher.matches(probe),
                "GeckoLibArenaPatcher must match real geckolib-forge-1.20.1-4.4.9.jar + embeddium");

        ClassNode geoRenderer = readClassFromJar(geckoJar, GeckoLibArenaPatcher.TARGET);
        require(GeckoLibArenaPatcher.patchGeoRenderer(geoRenderer), "patchGeoRenderer failed");
        require(GeckoLibArenaPatcher.patchGeoRenderer(geoRenderer), "patchGeoRenderer must be idempotent");
        MethodNode renderCubes = findMethodByName(geoRenderer, "renderCubesOfBone");
        require(renderCubes != null, "Missing GeoRenderer.renderCubesOfBone");
        require(countStaticCalls(renderCubes, "io/github/stannummc/stannum/compat/PackedGeckoLibGeometry",
                "renderCubesOfBone") == 1, "GeoRenderer.renderCubesOfBone must call helper exactly once");
        verifyWritableClass(geoRenderer);

        ClassNode mutated = readClassFromJar(geckoJar, GeckoLibArenaPatcher.TARGET);
        mutated.methods.removeIf(m -> "renderCube".equals(m.name));
        require(!GeckoLibArenaPatcher.patchGeoRenderer(mutated),
                "Mutated GeoRenderer without renderCube must decline patch");
    }

    private static void verifyMaidBedrockPatcherContracts(Path maidJar, Path embeddiumJar) throws Exception {
        require(!MaidBedrockArenaPatcher.matches(probeForJars()),
                "MaidBedrockArenaPatcher must return false when touhoulittlemaid is absent");
        require(!MaidBedrockArenaPatcher.matches(probeForJars(maidJar)),
                "MaidBedrockArenaPatcher must return false when Embeddium/Sodium ModelVertex is absent");

        BytecodeProbe probe = probeForJars(maidJar, embeddiumJar);
        require(MaidBedrockArenaPatcher.matches(probe),
                "MaidBedrockArenaPatcher must match real touhoulittlemaid-1.5.2 + embeddium");

        ClassNode bedrockPart = readClassFromJar(maidJar, MaidBedrockArenaPatcher.TARGET);
        require(MaidBedrockArenaPatcher.patchBedrockPart(bedrockPart), "patchBedrockPart failed");
        require(MaidBedrockArenaPatcher.patchBedrockPart(bedrockPart), "patchBedrockPart must be idempotent");
        MethodNode compile = findMethodByName(bedrockPart, "compile");
        require(compile != null, "Missing BedrockPart.compile");
        require(countStaticCalls(compile, "io/github/stannummc/stannum/compat/PackedMaidBedrockGeometry",
                "compilePart") == 1, "BedrockPart.compile must invoke compilePart exactly once");
        byte[] patchedBytes = writeAndVerifyClassBytes(bedrockPart);

        // Verify JVM bytecode verifier accepts the patched BedrockPart class under -Xverify:all
        ClassLoader isolated = new ClassLoader(EntityArenaAndNoiseBridgeSmokeTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (MaidBedrockArenaPatcher.TARGET.equals(name)) {
                    Class<?> defined = defineClass(name, patchedBytes, 0, patchedBytes.length);
                    if (resolve) {
                        resolveClass(defined);
                    }
                    return defined;
                }
                return super.loadClass(name, resolve);
            }
        };
        Class<?> verifiedClass = isolated.loadClass(MaidBedrockArenaPatcher.TARGET);
        require(verifiedClass.getDeclaredConstructor().newInstance() != null,
                "Patched BedrockPart must verify and instantiate cleanly");

        ClassNode mutated = readClassFromJar(maidJar, MaidBedrockArenaPatcher.TARGET);
        mutated.methods.removeIf(m -> "compile".equals(m.name));
        require(!MaidBedrockArenaPatcher.patchBedrockPart(mutated),
                "Mutated BedrockPart without compile must decline patch");
        ClassNode changedBody = readClassFromJar(maidJar, MaidBedrockArenaPatcher.TARGET);
        findMethodByName(changedBody, "compile").instructions.insert(new InsnNode(Opcodes.NOP));
        require(!MaidBedrockArenaPatcher.patchBedrockPart(changedBody),
                "BedrockPart with a changed compile body must retain its original loop");
    }

    private static void verifyBatchNoisePatcherContracts(Path srgJar, Path noiseBoostJar) throws Exception {
        BytecodeProbe emptyProbe = probeForJars();
        require(!BatchNoisePatcher.matches(emptyProbe),
                "BatchNoisePatcher must return false when vanilla classes are absent");

        BytecodeProbe probe = probeForJars(srgJar);
        require(BatchNoisePatcher.matches(probe),
                "BatchNoisePatcher must match real client-1.20.1 SRG JAR");

        // Verify BatchNoiseMixin priority=1500 so postApply runs AFTER noise_boost's @Overwrite (priority 1000)
        try (InputStream mixinIn = EntityArenaAndNoiseBridgeSmokeTest.class.getResourceAsStream(
                "/io/github/stannummc/stannum/mixin/vanilla/BatchNoiseMixin.class")) {
            require(mixinIn != null, "Missing compiled BatchNoiseMixin.class on classpath");
            ClassNode mixinNode = new ClassNode();
            new ClassReader(mixinIn.readAllBytes()).accept(mixinNode, 0);
            int priority = 1000;
            if (mixinNode.invisibleAnnotations != null) {
                for (AnnotationNode ann : mixinNode.invisibleAnnotations) {
                    if ("Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc) && ann.values != null) {
                        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                            if ("priority".equals(ann.values.get(i))) {
                                priority = ((Number) ann.values.get(i + 1)).intValue();
                            }
                        }
                    }
                }
            }
            require(priority >= 1500, "BatchNoiseMixin priority must be >= 1500 to beat noise_boost, got " + priority);
        }

        String[] targets = {
                BatchNoisePatcher.BLENDED_NOISE,
                BatchNoisePatcher.DF_NOISE,
                BatchNoisePatcher.DF_SHIFTED,
                BatchNoisePatcher.DF_SHIFT_A,
                BatchNoisePatcher.DF_SHIFT_B,
                BatchNoisePatcher.DF_SHIFT,
                BatchNoisePatcher.DF_WEIRD,
                BatchNoisePatcher.DF_AP2,
                BatchNoisePatcher.DF_RANGE_CHOICE,
                BatchNoisePatcher.DF_SPLINE,
                BatchNoisePatcher.FLAT_CACHE,
                BatchNoisePatcher.CACHE_ONCE,
                BatchNoisePatcher.CACHE_ALL_IN_CELL
        };
        for (String target : targets) {
            ClassNode node = readClassFromJar(srgJar, target);
            require(BatchNoisePatcher.patch(target, node), "BatchNoisePatcher failed on " + target);
            require(BatchNoisePatcher.patch(target, node), "BatchNoisePatcher must be idempotent on " + target);
            MethodNode fill = findMethod(node, "m_207362_",
                    "([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V");
            require(fill != null, "Missing m_207362_ after patch on " + target);
            int helperCalls = 0;
            for (AbstractInsnNode insn : fill.instructions) {
                if (insn instanceof MethodInsnNode call
                        && "io/github/stannummc/stannum/compat/BatchNoiseCompat".equals(call.owner)) {
                    helperCalls++;
                }
            }
            require(helperCalls == 1, "Expected 1 BatchNoiseCompat call in m_207362_ on " + target
                    + ", got " + helperCalls);
            verifyWritableClass(node);
        }

        // Verify Ap2 coexistence after noise_boost's @Overwrite replaces m_207362_ body!
        ClassNode ap2AfterNoiseBoost = readClassFromJar(srgJar, BatchNoisePatcher.DF_AP2);
        ClassNode nbMixin = readClassFromJar(noiseBoostJar,
                "cn.star.noise_boost.mixin.perf.noise.DensityFunctionsAp2Mixin");
        MethodNode nbOverwrite = findMethod(nbMixin, "m_207362_",
                "([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V");
        require(nbOverwrite != null, "Expected noise_boost DensityFunctionsAp2Mixin.m_207362_ @Overwrite");
        // Simulate Mixin @Overwrite replacing Ap2.m_207362_ instructions with noise_boost's body before priority=1500 postApply
        MethodNode ap2TargetFill = findMethod(ap2AfterNoiseBoost, "m_207362_",
                "([DLnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;)V");
        require(ap2TargetFill != null, "Missing Ap2.m_207362_");
        ap2TargetFill.instructions.clear();
        ap2TargetFill.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        ap2TargetFill.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.POP));
        ap2TargetFill.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));
        require(BatchNoisePatcher.patchAp2(ap2AfterNoiseBoost), "patchAp2 failed after simulated noise_boost @Overwrite");
        require(countStaticCalls(ap2TargetFill, "io/github/stannummc/stannum/compat/BatchNoiseCompat", "tryFillAp2") == 1,
                "Ap2 must invoke tryFillAp2 once after simulated @Overwrite");
        verifyWritableClass(ap2AfterNoiseBoost);

        // Verify NoiseChunk$FlatCache fast-path preserves byepregen's @At("RETURN") injection AND patches m_207362_!
        ClassNode flatCache = readClassFromJar(srgJar, BatchNoisePatcher.FLAT_CACHE);
        MethodNode flatInit = findMethod(flatCache, "<init>",
                "(Lnet/minecraft/world/level/levelgen/NoiseChunk;Lnet/minecraft/world/level/levelgen/DensityFunction;Z)V");
        require(flatInit != null, "Missing FlatCache.<init>");
        AbstractInsnNode retInsn = null;
        for (AbstractInsnNode insn : flatInit.instructions) {
            if (insn.getOpcode() == Opcodes.RETURN) {
                retInsn = insn;
                break;
            }
        }
        require(retInsn != null, "Missing RETURN in FlatCache.<init>");
        MethodInsnNode fakeByepregen = new MethodInsnNode(
                Opcodes.INVOKESTATIC, "example/ByepregenDensityFlatCacheHook", "onReturn", "()V", false);
        flatInit.instructions.insertBefore(retInsn, fakeByepregen);

        require(BatchNoisePatcher.patchFlatCache(flatCache), "patchFlatCache failed with synthetic @At(RETURN)");
        require(BatchNoisePatcher.patchFlatCache(flatCache), "patchFlatCache must be idempotent");
        MethodNode flatCompute = findMethod(flatCache, "m_207386_",
                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D");
        require(countStaticCalls(flatCompute, "io/github/stannummc/stannum/compat/BatchNoiseCompat", "initMissMemo") == 1,
                "FlatCache.m_207386_ must call BatchNoiseCompat.initMissMemo exactly once");
        require(flatCache.fields.stream().anyMatch(f -> "stannum$missMemo".equals(f.name)),
                "FlatCache must gain synthetic stannum$missMemo field");
        verifyWritableClass(flatCache);

        // Verify NoiseChunk$Cache2D miss-memo patch + idempotency + COMPUTE_FRAMES
        ClassNode cache2D = readClassFromJar(srgJar, BatchNoisePatcher.CACHE_2D);
        require(BatchNoisePatcher.matchesCache2D(cache2D), "matchesCache2D must match real 1.20.1 SRG Cache2D");
        require(BatchNoisePatcher.patch(BatchNoisePatcher.CACHE_2D, cache2D), "patchCache2D failed");
        require(BatchNoisePatcher.patch(BatchNoisePatcher.CACHE_2D, cache2D), "patchCache2D must be idempotent");
        MethodNode cache2DCompute = findMethod(cache2D, "m_207386_",
                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D");
        require(countStaticCalls(cache2DCompute, "io/github/stannummc/stannum/compat/BatchNoiseCompat",
                "initMissMemoWithSeed") == 1,
                "Cache2D.m_207386_ must call BatchNoiseCompat.initMissMemoWithSeed exactly once");
        require(cache2D.fields.stream().anyMatch(f -> "stannum$missMemo".equals(f.name)),
                "Cache2D must gain synthetic stannum$missMemo field");
        verifyWritableClass(cache2D);

        AbstractInsnNode[] code = flatInit.instructions.toArray();
        int jumpTargetIdx = -1;
        int byepregenIdx = -1;
        JumpInsnNode fastJump = null;
        for (int i = 0; i < code.length; i++) {
            if (code[i] instanceof MethodInsnNode m
                    && "io/github/stannummc/stannum/compat/BatchNoiseCompat".equals(m.owner)
                    && "tryFillFlatCache".equals(m.name)
                    && i + 1 < code.length
                    && code[i + 1] instanceof JumpInsnNode j
                    && j.getOpcode() == Opcodes.IFNE) {
                fastJump = j;
            }
            if (code[i] == fakeByepregen) {
                byepregenIdx = i;
            }
        }
        require(fastJump != null && byepregenIdx >= 0, "Missing fast-path jump or synthetic byepregen call");
        for (int i = 0; i < code.length; i++) {
            if (code[i] == fastJump.label) {
                jumpTargetIdx = i;
                break;
            }
        }
        require(jumpTargetIdx >= 0 && jumpTargetIdx <= byepregenIdx,
                "FlatCache fast-path MUST jump at or before @At(RETURN) hook (target="
                        + jumpTargetIdx + ", byepregen=" + byepregenIdx + ")");

        // Mutated structures -> must decline cleanly
        ClassNode mutatedBlended = readClassFromJar(srgJar, BatchNoisePatcher.BLENDED_NOISE);
        mutatedBlended.fields.removeIf(f -> "f_164290_".equals(f.name));
        require(!BatchNoisePatcher.patch(BatchNoisePatcher.BLENDED_NOISE, mutatedBlended),
                "Mutated BlendedNoise without f_164290_ must decline");

        ClassNode mutatedAp2 = readClassFromJar(srgJar, BatchNoisePatcher.DF_AP2);
        mutatedAp2.fields.removeIf(f -> "f_208397_".equals(f.name));
        require(!BatchNoisePatcher.patch(BatchNoisePatcher.DF_AP2, mutatedAp2),
                "Mutated Ap2 without f_208397_ must decline");

        ClassNode mutatedRange = readClassFromJar(srgJar, BatchNoisePatcher.DF_RANGE_CHOICE);
        mutatedRange.fields.removeIf(f -> "f_208826_".equals(f.name));
        require(!BatchNoisePatcher.patch(BatchNoisePatcher.DF_RANGE_CHOICE, mutatedRange),
                "Mutated RangeChoice without f_208826_ must decline");

        ClassNode mutatedSpline = readClassFromJar(srgJar, BatchNoisePatcher.DF_SPLINE);
        mutatedSpline.fields.removeIf(f -> "f_211702_".equals(f.name));
        require(!BatchNoisePatcher.patch(BatchNoisePatcher.DF_SPLINE, mutatedSpline),
                "Mutated Spline without f_211702_ must decline");

        ClassNode mutatedCacheOnce = readClassFromJar(srgJar, BatchNoisePatcher.CACHE_ONCE);
        mutatedCacheOnce.fields.removeIf(f -> "f_209314_".equals(f.name));
        require(!BatchNoisePatcher.patch(BatchNoisePatcher.CACHE_ONCE, mutatedCacheOnce),
                "Mutated CacheOnce without f_209314_ must decline");

        ClassNode mutatedFlatCompute = readClassFromJar(srgJar, BatchNoisePatcher.FLAT_CACHE);
        MethodNode mutFlatCompM = findMethod(mutatedFlatCompute, "m_207386_",
                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D");
        mutFlatCompM.instructions.clear();
        mutFlatCompM.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.DCONST_0));
        mutFlatCompM.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.DRETURN));
        require(!BatchNoisePatcher.matchesFlatCacheCompute(mutatedFlatCompute),
                "Mutated FlatCache.m_207386_ must decline matchesFlatCacheCompute");
        require(!BatchNoisePatcher.patchFlatCacheCompute(mutatedFlatCompute),
                "Mutated FlatCache.m_207386_ must decline patchFlatCacheCompute");

        ClassNode mutatedCache2D = readClassFromJar(srgJar, BatchNoisePatcher.CACHE_2D);
        mutatedCache2D.fields.removeIf(f -> "f_209285_".equals(f.name));
        require(!BatchNoisePatcher.matchesCache2D(mutatedCache2D),
                "Mutated Cache2D without f_209285_ must decline matchesCache2D");
        require(!BatchNoisePatcher.patch(BatchNoisePatcher.CACHE_2D, mutatedCache2D),
                "Mutated Cache2D without f_209285_ must decline patchCache2D");
    }

    private static void verifyFastBiomeBatchPatcherContracts(Path srgJar, Path noiseBoostJar) throws Exception {
        // Dependency missing -> false (both SRG-only and noise_boost-only)
        require(!FastBiomeBatchPatcher.matches(probeForJars(srgJar)),
                "FastBiomeBatchPatcher must return false when noise_boost is absent");
        require(!FastBiomeBatchPatcher.matches(probeForJars(noiseBoostJar)),
                "FastBiomeBatchPatcher must return false when vanilla Climate$Sampler is absent");
        require(FastBiomeBatchPatcher.matches(probeForJars(srgJar, noiseBoostJar)),
                "FastBiomeBatchPatcher must match real client-1.20.1-srg.jar + noise_boost-1.2.2.jar");

        ClassNode fastWorldgen = readClassFromJar(noiseBoostJar, FastBiomeBatchPatcher.FAST_WORLDGEN);
        require(FastBiomeBatchPatcher.patch(FastBiomeBatchPatcher.FAST_WORLDGEN, fastWorldgen),
                "patchFastWorldgen failed");
        require(FastBiomeBatchPatcher.patch(FastBiomeBatchPatcher.FAST_WORLDGEN, fastWorldgen),
                "patchFastWorldgen must be idempotent");
        MethodNode wgByResolver = findMethod(fastWorldgen, "populateBiomes",
                "(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/biome/BiomeResolver;"
                        + "Lnet/minecraft/world/level/biome/Climate$Sampler;)V");
        MethodNode wgByParams = findMethod(fastWorldgen, "populateBiomes",
                "(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/biome/Climate$ParameterList;"
                        + "Lnet/minecraft/world/level/biome/Climate$Sampler;)V");
        require(countStaticCalls(wgByResolver, "io/github/stannummc/stannum/compat/FastBiomeBatchCompat",
                "tryPopulateChunkBiomes") == 1,
                "FastWorldgen.populateBiomes(ChunkAccess, BiomeResolver, Sampler) must call tryPopulateChunkBiomes once");
        require(countStaticCalls(wgByParams, "io/github/stannummc/stannum/compat/FastBiomeBatchCompat",
                "tryPopulateChunkBiomesWithParams") == 1,
                "FastWorldgen.populateBiomes(ChunkAccess, ParameterList, Sampler) must call tryPopulateChunkBiomesWithParams once");
        byte[] wgBytes = writeAndVerifyClassBytes(fastWorldgen);

        ClassNode fastBiomeGen = readClassFromJar(noiseBoostJar, FastBiomeBatchPatcher.FAST_BIOME_GEN);
        require(FastBiomeBatchPatcher.patch(FastBiomeBatchPatcher.FAST_BIOME_GEN, fastBiomeGen),
                "patchFastBiomeGen failed");
        require(FastBiomeBatchPatcher.patch(FastBiomeBatchPatcher.FAST_BIOME_GEN, fastBiomeGen),
                "patchFastBiomeGen must be idempotent");
        MethodNode bgByResolver = findMethod(fastBiomeGen, "populateBiomes",
                "(Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/biome/BiomeResolver;"
                        + "Lnet/minecraft/world/level/biome/Climate$Sampler;III[Lnet/minecraft/core/Holder;[B)V");
        require(countStaticCalls(bgByResolver, "io/github/stannummc/stannum/compat/FastBiomeBatchCompat",
                "tryPopulateSectionBiomes") == 1,
                "FastBiomeGen.populateBiomes(section, resolver, ...) must call tryPopulateSectionBiomes once");
        byte[] bgBytes = writeAndVerifyClassBytes(fastBiomeGen);

        // Real JVM bytecode verification (-Xverify:all) by defining both patched classes in an isolated child loader!
        PatchedNoiseBoostLoader verifyLoader = new PatchedNoiseBoostLoader(
                EntityArenaAndNoiseBridgeSmokeTest.class.getClassLoader(), wgBytes, bgBytes);
        Class<?> verifiedWg = verifyLoader.loadClass(FastBiomeBatchPatcher.FAST_WORLDGEN);
        Class<?> verifiedBg = verifyLoader.loadClass(FastBiomeBatchPatcher.FAST_BIOME_GEN);
        require(verifiedWg.getDeclaredMethods().length >= 2 && verifiedBg.getDeclaredMethods().length >= 3,
                "Loaded patched FastWorldgen / FastBiomeGen must resolve cleanly under -Xverify:all");

        // Mutated structures -> must decline cleanly
        ClassNode mutatedWg = readClassFromJar(noiseBoostJar, FastBiomeBatchPatcher.FAST_WORLDGEN);
        mutatedWg.methods.removeIf(m -> "populateBiomes".equals(m.name));
        require(!FastBiomeBatchPatcher.matchesFastWorldgen(mutatedWg),
                "Mutated FastWorldgen without populateBiomes must decline");
        require(!FastBiomeBatchPatcher.patchFastWorldgen(mutatedWg),
                "patchFastWorldgen must decline mutated FastWorldgen");

        ClassNode mutatedBg = readClassFromJar(noiseBoostJar, FastBiomeBatchPatcher.FAST_BIOME_GEN);
        MethodNode mutBgMethod = findMethod(mutatedBg, "populateBiomes",
                "(Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/biome/BiomeResolver;"
                        + "Lnet/minecraft/world/level/biome/Climate$Sampler;III[Lnet/minecraft/core/Holder;[B)V");
        mutBgMethod.instructions.clear();
        mutBgMethod.instructions.add(new org.objectweb.asm.tree.InsnNode(Opcodes.RETURN));
        require(!FastBiomeBatchPatcher.matchesFastBiomeGen(mutatedBg),
                "Mutated FastBiomeGen without storeBiomes call must decline");
        require(!FastBiomeBatchPatcher.patchFastBiomeGen(mutatedBg),
                "patchFastBiomeGen must decline mutated FastBiomeGen");
    }

    private static void verifyXhfpPatcherContracts(Path mekalusJar, Path embeddiumJar) throws Exception {
        // Cross-mod guard: missing either mod must return false
        require(!XhfpTerrainBatchPatcher.matches(probeForJars(mekalusJar)),
                "XhfpTerrainBatchPatcher must return false when Embeddium is absent");
        require(!XhfpTerrainBatchPatcher.matches(probeForJars(embeddiumJar)),
                "XhfpTerrainBatchPatcher must return false when Oculus/Mekalus is absent");
        require(XhfpTerrainBatchPatcher.matches(probeForJars(mekalusJar, embeddiumJar)),
                "XhfpTerrainBatchPatcher must match when both Mekalus 1.8 and Embeddium 0.3.31 are present");

        ClassNode xhfpNode = readClassFromJar(mekalusJar, XhfpTerrainBatchPatcher.XHFP_TARGET);
        require(XhfpTerrainBatchPatcher.patchXhfpVertex(xhfpNode), "patchXhfpVertex failed");
        require(XhfpTerrainBatchPatcher.patchXhfpVertex(xhfpNode), "patchXhfpVertex must be idempotent");
        require(xhfpNode.interfaces.contains("io/github/stannummc/stannum/compat/embeddium/XhfpTerrainBatchCompat$DeferredXhfpEncoder"),
                "XHFPTerrainVertex must implement DeferredXhfpEncoder");
        verifyWritableClass(xhfpNode);

        ClassNode builderNode = readClassFromJar(embeddiumJar, XhfpTerrainBatchPatcher.BUILDER_TARGET);
        require(XhfpTerrainBatchPatcher.patchChunkMeshBufferBuilder(builderNode),
                "patchChunkMeshBufferBuilder failed");
        require(XhfpTerrainBatchPatcher.patchChunkMeshBufferBuilder(builderNode),
                "patchChunkMeshBufferBuilder must be idempotent");
        MethodNode slice = findMethod(builderNode, "slice", "()Ljava/nio/ByteBuffer;");
        require(slice != null, "Missing ChunkMeshBufferBuilder.slice()");
        int flushIdx = -1;
        int memSliceIdx = -1;
        AbstractInsnNode[] sliceInsns = slice.instructions.toArray();
        for (int i = 0; i < sliceInsns.length; i++) {
            if (sliceInsns[i] instanceof MethodInsnNode m) {
                if ("io/github/stannummc/stannum/compat/embeddium/XhfpTerrainBatchCompat".equals(m.owner)
                        && "flushOnSlice".equals(m.name)) {
                    flushIdx = i;
                } else if ("org/lwjgl/system/MemoryUtil".equals(m.owner) && "memSlice".equals(m.name)) {
                    memSliceIdx = i;
                }
            }
        }
        require(flushIdx >= 0 && memSliceIdx > flushIdx,
                "flushOnSlice must execute BEFORE MemoryUtil.memSlice (flush=" + flushIdx
                        + ", memSlice=" + memSliceIdx + ")");
        verifyWritableClass(builderNode);

        // Mutated structure -> must decline cleanly
        ClassNode mutatedXhfp = readClassFromJar(mekalusJar, XhfpTerrainBatchPatcher.XHFP_TARGET);
        mutatedXhfp.fields.removeIf(f -> "flipUpcomingNormal".equals(f.name));
        require(!XhfpTerrainBatchPatcher.patchXhfpVertex(mutatedXhfp),
                "Mutated XHFPTerrainVertex without flipUpcomingNormal must decline");
    }

    private static void verifyDirectSortPatcherContracts(Path embeddiumJar) throws Exception {
        Path fastutilJar = DEFAULT_MC_DIR.resolve(
                "libraries/it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar");
        Class<?> embSortClass = Class.forName("io.github.stannummc.stannum.engine.terrain.EmbeddiumQuadSortPatcher");
        Method embMatches = embSortClass.getDeclaredMethod("matchesChunks", BytecodeProbe.class);
        Method embPatch = embSortClass.getDeclaredMethod("patch", ClassNode.class, BytecodeProbe.class);
        embMatches.setAccessible(true);
        embPatch.setAccessible(true);

        BytecodeProbe emptyProbe = probeForJars();
        require(!DirectQuadSortPatcher.matches(emptyProbe),
                "DirectQuadSortPatcher must return false when Embeddium is absent");

        BytecodeProbe probe = probeForJars(embeddiumJar, fastutilJar);
        require(DirectQuadSortPatcher.matches(probe),
                "DirectQuadSortPatcher must match real Embeddium ChunkBufferSorter");
        require((boolean) embMatches.invoke(null, probe),
                "EmbeddiumQuadSortPatcher must also match real Embeddium ChunkBufferSorter");

        // Order A: DirectQuadSortPatcher then EmbeddiumQuadSortPatcher
        ClassNode orderA = readClassFromJar(embeddiumJar, DirectQuadSortPatcher.TARGET);
        require(DirectQuadSortPatcher.patch(orderA), "DirectQuadSortPatcher.patch failed (order A)");
        require(DirectQuadSortPatcher.patch(orderA), "DirectQuadSortPatcher.patch must be idempotent");
        require((boolean) embPatch.invoke(null, orderA, probe), "EmbeddiumQuadSortPatcher must coexist (order A)");
        verifyWritableClass(orderA);

        // Order B: EmbeddiumQuadSortPatcher then DirectQuadSortPatcher
        ClassNode orderB = readClassFromJar(embeddiumJar, DirectQuadSortPatcher.TARGET);
        require((boolean) embPatch.invoke(null, orderB, probe), "EmbeddiumQuadSortPatcher failed (order B)");
        require(DirectQuadSortPatcher.patch(orderB), "DirectQuadSortPatcher must coexist (order B)");
        verifyWritableClass(orderB);

        // Mutated structure -> must decline cleanly
        ClassNode mutated = readClassFromJar(embeddiumJar, DirectQuadSortPatcher.TARGET);
        mutated.methods.removeIf(m -> "sort".equals(m.name));
        require(!DirectQuadSortPatcher.patch(mutated), "Mutated ChunkBufferSorter without sort must decline");
    }

    // ============================= 2. ENTITY ARENA BRIDGES PARITY =============================

    private static void verifyEntityArenaBridgesParity() throws Exception {
        Constructor<PoseStack.Pose> poseCtor = PoseStack.Pose.class.getDeclaredConstructor(Matrix4f.class, Matrix3f.class);
        poseCtor.setAccessible(true);
        Matrix4f posMat = new Matrix4f()
                .translation(2.25f, -1.75f, 3.5f)
                .rotateXYZ(0.42f, -0.73f, 0.19f)
                .scale(1.15f, 0.92f, 1.08f);
        Matrix3f normMat = new Matrix3f().rotationXYZ(0.42f, -0.73f, 0.19f);
        PoseStack.Pose pose = poseCtor.newInstance(posMat, normMat);

        verifyTacZSharedAndExpandedParity(pose, posMat, normMat);
        verifyCitadelMultiChunkParity(pose, posMat, normMat);
        verifyLlibraryDirectParity(posMat, normMat);
        verifyGeckoLibParityAndGuards(pose, posMat, normMat);
        verifyMaidBedrockParityAndGuards(pose, posMat, normMat);
    }

    private static void verifyTacZSharedAndExpandedParity(PoseStack.Pose pose, Matrix4f posMat, Matrix3f normMat)
            throws Exception {
        // Construct 1 shared cube (6 faces = 100f) + 1 expanded cube (6 faces = 138f, exercises fixed copy-tax path!)
        float[] sharedGeom = PackedTacZGeometry.pack(buildCubePolygons(1f, 2f, 3f, 5f, 6f, 7f, false));
        require(sharedGeom != null && sharedGeom.length == 100, "Expected 100f TacZ shared cube");
        float[] expandedGeom = makeExpandedTacZGeometry(6);
        require(expandedGeom.length == 6 * 23, "Expected 138f TacZ expanded cube");

        AtomicInteger fallbackCount = new AtomicInteger();
        ObjectArrayList<BedrockCube> mixedCubes = new ObjectArrayList<>();
        mixedCubes.add(new FakeTacZCube(sharedGeom, false, fallbackCount));
        mixedCubes.add(new FakeTacZCube(expandedGeom, false, fallbackCount));

        int totalVerts = 48; // 2 cubes * 24 vertices
        float r = 0.85f, g = 0.65f, b = 0.95f, a = 0.90f;
        int color = ColorABGR.pack(r, g, b, a);
        int light = 0x00F000A0;
        int overlay = 0x000A0000;
        int entityIds = 0x00030007;
        short itemId = 19;

        // 2A-1: TacZ 56B Shader path (NativeEntityArena vs pure Java ShaderEntityQuadWriter)
        ByteBuffer act56 = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget target56 = new FakeShaderTarget(act56, DefaultVertexFormat.f_85812_, 56);
        Method mRenderShader = PackedTacZGeometry.class.getDeclaredMethod(
                "renderPartCubesShader", List.class, int.class, PoseStack.Pose.class, VertexConsumer.class,
                ShaderEntityBufferAccess.class, VertexFormat.class, int.class, short.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mRenderShader.setAccessible(true);
        mRenderShader.invoke(null, mixedCubes, mixedCubes.size(), pose, nullConsumer(),
                target56, DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(target56.committedVertices == totalVerts, "TacZ 56B committed vertices mismatch");
        require(fallbackCount.get() == 0, "TacZ 56B should not fall back");

        ByteBuffer exp56 = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        writeJavaReferenceShader56(sharedGeom, posMat, MemoryUtil.memAddress(exp56), color, overlay, light, entityIds, itemId);
        writeJavaReferenceExpanded56(expandedGeom, posMat, MemoryUtil.memAddress(exp56) + 24L * 56L,
                color, overlay, light, entityIds, itemId);
        assertShader56Parity("TacZ shared+expanded 56B", exp56, act56, totalVerts);

        // 2A-2: TacZ 56B + 20B Foil path
        ByteBuffer act56Dual = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20Dual = ByteBuffer.allocateDirect(totalVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget target56Dual = new FakeShaderTarget(act56Dual, DefaultVertexFormat.f_85812_, 56);
        FakeShaderTarget target20Dual = new FakeShaderTarget(act20Dual, DefaultVertexFormat.f_85817_, 20);
        Method mRenderDualShader = PackedTacZGeometry.class.getDeclaredMethod(
                "renderDualPartCubesShader", List.class, int.class, PoseStack.Pose.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class,
                VertexFormat.class, int.class, short.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mRenderDualShader.setAccessible(true);
        mRenderDualShader.invoke(null, mixedCubes, mixedCubes.size(), pose,
                nullConsumer(), target20Dual, nullConsumer(), target56Dual,
                DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(target56Dual.committedVertices == totalVerts && target20Dual.committedVertices == totalVerts,
                "TacZ dual 56B+20B committed mismatch");
        assertShader56Parity("TacZ dual 56B", exp56, act56Dual, totalVerts);
        assertFoil20MatchesEntity56("TacZ dual 20B foil", exp56, act20Dual, totalVerts);

        // 2A-3: TacZ 36B Vanilla NEW_ENTITY path (shared + expanded!)
        ByteBuffer act36 = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget target36 = new FakeModelTarget(act36);
        Method mRenderVanilla = PackedTacZGeometry.class.getDeclaredMethod(
                "renderPartCubes", List.class, int.class, PoseStack.Pose.class, VertexConsumer.class,
                TacZModelBuffer.class, int.class, int.class, float.class, float.class, float.class, float.class);
        mRenderVanilla.setAccessible(true);
        mRenderVanilla.invoke(null, mixedCubes, mixedCubes.size(), pose, nullConsumer(),
                target36, light, overlay, r, g, b, a);
        require(target36.committedVertices == totalVerts, "TacZ 36B committed vertices mismatch");

        ByteBuffer exp36 = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        writeJavaReferenceTacZ36(sharedGeom, posMat, normMat, MemoryUtil.memAddress(exp36), color, overlay, light);
        writeJavaReferenceTacZExpanded36(expandedGeom, posMat, normMat,
                MemoryUtil.memAddress(exp36) + 24L * 36L, color, overlay, light);
        assertVanilla36Parity("TacZ shared+expanded 36B", exp36, act36, totalVerts);

        // 2A-4: Dynamic Arcana null-return guard (cube returning null packed geometry falls back cleanly!)
        AtomicInteger dynamicFallback = new AtomicInteger();
        ObjectArrayList<BedrockCube> dynamicCubes = new ObjectArrayList<>();
        dynamicCubes.add(new FakeTacZCube(sharedGeom, false, dynamicFallback));
        dynamicCubes.add(new FakeTacZCube(null, true, dynamicFallback));
        ByteBuffer dyn56 = ByteBuffer.allocateDirect(24 * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget dynTarget = new FakeShaderTarget(dyn56, DefaultVertexFormat.f_85812_, 56);
        mRenderShader.invoke(null, dynamicCubes, dynamicCubes.size(), pose, nullConsumer(),
                dynTarget, DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(dynTarget.committedVertices == 24 && dynamicFallback.get() == 1,
                "Dynamic null cube must fallback cleanly (committed=" + dynTarget.committedVertices
                        + ", fallbacks=" + dynamicFallback.get() + ")");
    }

    private static void verifyCitadelMultiChunkParity(PoseStack.Pose pose, Matrix4f posMat, Matrix3f normMat)
            throws Exception {
        // 12 cubes (> MAX_BATCH_CUBES = 10) mixing mirrored & non-mirrored boxes!
        int cubeCount = 12;
        int totalVerts = cubeCount * 24;
        ObjectArrayList<Object> cubes = new ObjectArrayList<>(cubeCount);
        float[][] rawGeoms = new float[cubeCount][];
        for (int i = 0; i < cubeCount; i++) {
            float[] geom = PackedCitadelGeometry.pack(
                    i * 4, i * 2, -4f + i * 0.5f, -2f, -3f,
                    4f + (i % 3), 5f + (i % 2), 3f + (i % 4),
                    0.125f, 0.25f, 0.0f, (i & 1) != 0, 64f, 64f);
            rawGeoms[i] = geom;
            cubes.add((PackedCitadelGeometry.Holder) () -> geom);
        }

        float r = 0.75f, g = 0.90f, b = 0.55f, a = 1.0f;
        int color = ColorABGR.pack(r, g, b, a);
        int light = 0x00C000E0;
        int overlay = 0x000A0001;
        int entityIds = 0x00110022;
        short itemId = 7;

        // 56B Shader
        ByteBuffer act56 = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget target56 = new FakeShaderTarget(act56, DefaultVertexFormat.f_85812_, 56);
        Method mShader = PackedCitadelGeometry.class.getDeclaredMethod(
                "renderShaderCubes", ObjectList.class, PoseStack.Pose.class, VertexConsumer.class,
                ShaderEntityBufferAccess.class, VertexFormat.class, int.class, short.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mShader.setAccessible(true);
        boolean ok = (boolean) mShader.invoke(null, cubes, pose, nullConsumer(),
                target56, DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(ok && target56.committedVertices == totalVerts, "Citadel 12-cube 56B failed");

        ByteBuffer exp56 = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        long ptr = MemoryUtil.memAddress(exp56);
        for (float[] geom : rawGeoms) {
            ptr = writeJavaReferenceCitadel56(geom, posMat, ptr, color, overlay, light, entityIds, itemId);
        }
        assertShader56Parity("Citadel 12-cube 56B", exp56, act56, totalVerts);

        // 56B + 20B Foil
        ByteBuffer act56Dual = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20Dual = ByteBuffer.allocateDirect(totalVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56 = new FakeShaderTarget(act56Dual, DefaultVertexFormat.f_85812_, 56);
        FakeShaderTarget t20 = new FakeShaderTarget(act20Dual, DefaultVertexFormat.f_85817_, 20);
        Method mDualShader = PackedCitadelGeometry.class.getDeclaredMethod(
                "renderDualShaderCubes", ObjectList.class, PoseStack.Pose.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class, boolean.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class,
                VertexFormat.class, int.class, short.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mDualShader.setAccessible(true);
        boolean okDual = (boolean) mDualShader.invoke(null, cubes, pose,
                nullConsumer(), t20, true, nullConsumer(), t56,
                DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(okDual && t56.committedVertices == totalVerts && t20.committedVertices == totalVerts,
                "Citadel 12-cube dual 56B+20B failed");
        assertShader56Parity("Citadel 12-cube dual 56B", exp56, act56Dual, totalVerts);
        assertFoil20MatchesEntity56("Citadel 12-cube dual 20B", exp56, act20Dual, totalVerts);

        // 36B Vanilla
        ByteBuffer act36 = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget target36 = new FakeModelTarget(act36);
        Method mVanilla = PackedCitadelGeometry.class.getDeclaredMethod(
                "renderCubes", ObjectList.class, PoseStack.Pose.class, VertexConsumer.class,
                TacZModelBuffer.class, int.class, int.class, float.class, float.class, float.class, float.class);
        mVanilla.setAccessible(true);
        boolean ok36 = (boolean) mVanilla.invoke(null, cubes, pose, nullConsumer(),
                target36, light, overlay, r, g, b, a);
        require(ok36 && target36.committedVertices == totalVerts, "Citadel 12-cube 36B failed");

        ByteBuffer exp36 = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        long ptr36 = MemoryUtil.memAddress(exp36);
        for (float[] geom : rawGeoms) {
            ptr36 = writeJavaReferenceCitadel36(geom, posMat, normMat, ptr36, color, overlay, light);
        }
        assertVanilla36Parity("Citadel 12-cube 36B", exp36, act36, totalVerts);
    }

    private static void verifyLlibraryDirectParity(Matrix4f posMat, Matrix3f normMat) throws Exception {
        int cubeCount = 12;
        int totalVerts = cubeCount * 24;
        ObjectArrayList<Object> cubes = new ObjectArrayList<>(cubeCount);
        float[][] rawGeoms = new float[cubeCount][];
        for (int i = 0; i < cubeCount; i++) {
            float[] geom = PackedLlibraryGeometry.packBox(
                    i * 3, i * 5, -3f + i * 0.25f, 0.5f, -2f,
                    5f, 6f + (i % 3), 4f, 0.2f, 0.1f, 0.3f, (i & 1) == 0, 128f, 64f);
            float[] citadel = PackedCitadelGeometry.pack(
                    i * 3, i * 5, -3f + i * 0.25f, 0.5f, -2f,
                    5f, 6f + (i % 3), 4f, 0.2f, 0.1f, 0.3f, (i & 1) == 0, 128f, 64f);
            require(Arrays.equals(geom, citadel), "PackedLlibraryGeometry.packBox must match Citadel pack bit-for-bit");
            rawGeoms[i] = geom;
            cubes.add(new FakeLlibraryBox(geom, true));
        }

        float r = 0.6f, g = 0.8f, b = 1.0f, a = 0.75f;
        int color = ColorABGR.pack(r, g, b, a);
        int light = 0x00F000F0;
        int overlay = 0x000A0000;
        int entityIds = 0x00050009;
        short itemId = 3;

        ByteBuffer exp56 = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        long p56 = MemoryUtil.memAddress(exp56);
        for (float[] geom : rawGeoms) {
            p56 = writeJavaReferenceCitadel56(geom, posMat, p56, color, overlay, light, entityIds, itemId);
        }
        ByteBuffer exp36 = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        long p36 = MemoryUtil.memAddress(exp36);
        for (float[] geom : rawGeoms) {
            p36 = writeJavaReferenceCitadel36(geom, posMat, normMat, p36, color, overlay, light);
        }

        // LLibrary 56B
        ByteBuffer act56 = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56 = new FakeShaderTarget(act56, DefaultVertexFormat.f_85812_, 56);
        Method mShader = PackedLlibraryGeometry.class.getDeclaredMethod(
                "renderShaderCubes", ObjectList.class, int.class, Matrix4f.class, Matrix3f.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class, VertexFormat.class,
                int.class, short.class, int.class, int.class, float.class, float.class, float.class, float.class);
        mShader.setAccessible(true);
        boolean ok56 = (boolean) mShader.invoke(null, cubes, cubeCount, posMat, normMat, nullConsumer(),
                t56, DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(ok56 && t56.committedVertices == totalVerts, "LLibrary 12-cube 56B failed");
        assertShader56Parity("LLibrary 12-cube 56B", exp56, act56, totalVerts);

        // LLibrary 56B + 20B Foil
        ByteBuffer act56D = ByteBuffer.allocateDirect(totalVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20D = ByteBuffer.allocateDirect(totalVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56D = new FakeShaderTarget(act56D, DefaultVertexFormat.f_85812_, 56);
        FakeShaderTarget t20D = new FakeShaderTarget(act20D, DefaultVertexFormat.f_85817_, 20);
        Method mDualShader = PackedLlibraryGeometry.class.getDeclaredMethod(
                "renderDualShaderCubes", ObjectList.class, int.class, Matrix4f.class, Matrix3f.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class,
                VertexFormat.class, int.class, short.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mDualShader.setAccessible(true);
        boolean ok56D = (boolean) mDualShader.invoke(null, cubes, cubeCount, posMat, normMat,
                nullConsumer(), t20D, nullConsumer(), t56D,
                DefaultVertexFormat.f_85812_, entityIds, itemId, light, overlay, r, g, b, a);
        require(ok56D && t56D.committedVertices == totalVerts && t20D.committedVertices == totalVerts,
                "LLibrary 12-cube dual 56B+20B failed");
        assertShader56Parity("LLibrary 12-cube dual 56B", exp56, act56D, totalVerts);
        assertFoil20MatchesEntity56("LLibrary 12-cube dual 20B", exp56, act20D, totalVerts);

        // LLibrary 36B Vanilla
        ByteBuffer act36 = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget t36 = new FakeModelTarget(act36);
        Method mVanilla = PackedLlibraryGeometry.class.getDeclaredMethod(
                "renderVanillaCubes", ObjectList.class, int.class, Matrix4f.class, Matrix3f.class,
                VertexConsumer.class, TacZModelBuffer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mVanilla.setAccessible(true);
        boolean ok36 = (boolean) mVanilla.invoke(null, cubes, cubeCount, posMat, normMat,
                nullConsumer(), t36, light, overlay, r, g, b, a);
        require(ok36 && t36.committedVertices == totalVerts, "LLibrary 12-cube 36B failed");
        assertVanilla36Parity("LLibrary 12-cube 36B", exp36, act36, totalVerts);

        // LLibrary 36B + 20B Foil
        ByteBuffer act36D = ByteBuffer.allocateDirect(totalVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20V = ByteBuffer.allocateDirect(totalVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget t36D = new FakeModelTarget(act36D);
        FakeShaderTarget t20V = new FakeShaderTarget(act20V, DefaultVertexFormat.f_85817_, 20);
        Method mDualVanilla = PackedLlibraryGeometry.class.getDeclaredMethod(
                "renderDualVanillaCubes", ObjectList.class, int.class, Matrix4f.class, Matrix3f.class,
                VertexConsumer.class, ShaderEntityBufferAccess.class,
                VertexConsumer.class, TacZModelBuffer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mDualVanilla.setAccessible(true);
        boolean ok36D = (boolean) mDualVanilla.invoke(null, cubes, cubeCount, posMat, normMat,
                nullConsumer(), t20V, nullConsumer(), t36D, light, overlay, r, g, b, a);
        require(ok36D && t36D.committedVertices == totalVerts && t20V.committedVertices == totalVerts,
                "LLibrary 12-cube dual 36B+20B failed");
        assertVanilla36Parity("LLibrary 12-cube dual 36B", exp36, act36D, totalVerts);
        assertFoil20MatchesEntity56("LLibrary 12-cube dual 20B (36B)", exp56, act20V, totalVerts);

        // Mid-batch reserve failure partial-commit fallback (batch 1 commits 10 cubes = 240v, batch 2 falls back to consumer = 48v!)
        ByteBuffer partial36 = ByteBuffer.allocateDirect(10 * 24 * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget partialTarget = new FakeModelTarget(partial36);
        AtomicInteger fallbackVerts = new AtomicInteger();
        VertexConsumer countingConsumer = countingConsumer(fallbackVerts);
        boolean okPartial = (boolean) mVanilla.invoke(null, cubes, cubeCount, posMat, normMat,
                countingConsumer, partialTarget, light, overlay, r, g, b, a);
        require(okPartial && partialTarget.committedVertices == 240 && fallbackVerts.get() == 48,
                "LLibrary mid-batch partial commit must emit remaining 48v to consumer (direct="
                        + partialTarget.committedVertices + ", fallback=" + fallbackVerts.get() + ")");
    }

    private static void verifyGeckoLibParityAndGuards(PoseStack.Pose pose, Matrix4f posMat, Matrix3f normMat)
            throws Exception {
        // Multi-cube GeoBone mixing rotated+pivoted cubes, mirrored UVs, zero-rotation cube, and a null quad slot.
        GeoBone bone = new GeoBone(null, "test_arm", false, null, false, false);
        GeoCube cube0 = makeGeoCube(-0.25f, -0.5f, -0.25f, 0.35f, 0.45f, 0.30f,
                new Vec3(3.5, -2.0, 4.25), new Vec3(0.35, -0.62, 0.48), new Vec3(6, 10, 5), false, false);
        GeoCube cube1 = makeGeoCube(0.10f, 0.0f, -0.15f, 0.60f, 0.55f, 0.40f,
                new Vec3(-1.5, 4.0, 2.0), new Vec3(-0.25, 0.41, -0.73), new Vec3(8, 9, 9), true, false);
        GeoCube cube2 = makeGeoCube(-0.40f, 0.20f, 0.10f, 0.10f, 0.70f, 0.50f,
                new Vec3(0.0, 0.0, 0.0), new Vec3(0.0, 0.0, 0.0), new Vec3(8, 8, 6), false, true);
        bone.getCubes().add(cube0);
        bone.getCubes().add(cube1);
        bone.getCubes().add(cube2);
        int expectedQuads = 6 + 6 + 5; // cube2 has 1 null quad skipped
        int expectedVerts = expectedQuads * 4;

        float r = 0.80f, g = 0.70f, b = 0.90f, a = 0.95f;
        int light = 0x00F000C0;
        int overlay = 0x000A0002;
        int entityIds = 0x0007000B;
        short itemId = 11;

        // Reference via REAL unmodified GeoRenderer.renderCubesOfBone!
        StandardTestGeoRenderer stdRenderer = new StandardTestGeoRenderer();
        require(PackedGeckoLibGeometry.isStandardRenderer(stdRenderer),
                "Standard GeoRenderer subclass must pass isStandardRenderer");
        require(!PackedGeckoLibGeometry.isStandardRenderer(new CustomRenderCubeGeoRenderer()),
                "Subclass overriding renderCube must fail isStandardRenderer");
        require(!PackedGeckoLibGeometry.isStandardRenderer(new CustomCreateVertsGeoRenderer()),
                "Subclass overriding createVerticesOfQuad must fail isStandardRenderer");

        PoseStack refStack = new PoseStack();
        refStack.m_85850_().m_252922_().set(posMat);
        refStack.m_85850_().m_252943_().set(normMat);
        RecordingGeoConsumer rec = new RecordingGeoConsumer(expectedVerts, entityIds, itemId);
        stdRenderer.renderCubesOfBone(refStack, bone, rec.asConsumer(), light, overlay, r, g, b, a);
        require(rec.vertexCount == expectedVerts,
                "GeoRenderer reference vertex count mismatch: " + rec.vertexCount + " vs " + expectedVerts);
        rec.finishShader56Quads();

        // Bake & render via PackedGeckoLibGeometry (ABI 8 uploadExpandedPart!)
        Method mResolve = PackedGeckoLibGeometry.class.getDeclaredMethod("resolveBakedBone", GeoBone.class, List.class);
        mResolve.setAccessible(true);
        Object baked = mResolve.invoke(null, bone, bone.getCubes());
        require(baked != null, "resolveBakedBone returned null");
        Class<?> entryClass = baked.getClass();

        // 2D-1: 56B Iris Shader
        ByteBuffer act56 = ByteBuffer.allocateDirect(expectedVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56 = new FakeShaderTarget(act56, DefaultVertexFormat.f_85812_, 56);
        Method mShader = PackedGeckoLibGeometry.class.getDeclaredMethod("renderShaderBone",
                entryClass, Matrix4f.class, ShaderEntityBufferAccess.class, VertexFormat.class,
                int.class, short.class, int.class, int.class, float.class, float.class, float.class, float.class);
        mShader.setAccessible(true);
        require((boolean) mShader.invoke(null, baked, posMat, t56, DefaultVertexFormat.f_85812_,
                entityIds, itemId, light, overlay, r, g, b, a), "GeckoLib 56B renderShaderBone failed");
        require(t56.committedVertices == expectedVerts, "GeckoLib 56B committed mismatch");
        assertShader56Parity("GeckoLib 56B", rec.ref56, act56, expectedVerts);

        // 2D-2: 56B + 20B Foil
        ByteBuffer act56D = ByteBuffer.allocateDirect(expectedVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20D = ByteBuffer.allocateDirect(expectedVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56D = new FakeShaderTarget(act56D, DefaultVertexFormat.f_85812_, 56);
        FakeShaderTarget t20D = new FakeShaderTarget(act20D, DefaultVertexFormat.f_85817_, 20);
        Method mDualShader = PackedGeckoLibGeometry.class.getDeclaredMethod("renderDualShaderBone",
                entryClass, Matrix4f.class, ShaderEntityBufferAccess.class, ShaderEntityBufferAccess.class,
                VertexFormat.class, int.class, short.class, int.class, int.class,
                float.class, float.class, float.class, float.class);
        mDualShader.setAccessible(true);
        require((boolean) mDualShader.invoke(null, baked, posMat, t20D, t56D, DefaultVertexFormat.f_85812_,
                entityIds, itemId, light, overlay, r, g, b, a), "GeckoLib dual 56B+20B failed");
        require(t56D.committedVertices == expectedVerts && t20D.committedVertices == expectedVerts,
                "GeckoLib dual 56B+20B committed mismatch");
        assertShader56Parity("GeckoLib dual 56B", rec.ref56, act56D, expectedVerts);
        assertFoil20MatchesEntity56("GeckoLib dual 20B", rec.ref56, act20D, expectedVerts);

        // 2D-3: 36B Vanilla NEW_ENTITY
        ByteBuffer act36 = ByteBuffer.allocateDirect(expectedVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget t36 = new FakeModelTarget(act36);
        Method mVanilla = PackedGeckoLibGeometry.class.getDeclaredMethod("renderVanillaBone",
                entryClass, Matrix4f.class, Matrix3f.class, TacZModelBuffer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mVanilla.setAccessible(true);
        require((boolean) mVanilla.invoke(null, baked, posMat, normMat, t36, light, overlay, r, g, b, a),
                "GeckoLib 36B renderVanillaBone failed");
        require(t36.committedVertices == expectedVerts, "GeckoLib 36B committed mismatch");
        assertVanilla36Parity("GeckoLib 36B", rec.ref36, act36, expectedVerts);

        // 2D-4: 36B + 20B Foil
        ByteBuffer act36D = ByteBuffer.allocateDirect(expectedVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20V = ByteBuffer.allocateDirect(expectedVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget t36D = new FakeModelTarget(act36D);
        FakeShaderTarget t20V = new FakeShaderTarget(act20V, DefaultVertexFormat.f_85817_, 20);
        Method mDualVanilla = PackedGeckoLibGeometry.class.getDeclaredMethod("renderDualVanillaBone",
                entryClass, Matrix4f.class, Matrix3f.class, ShaderEntityBufferAccess.class, TacZModelBuffer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mDualVanilla.setAccessible(true);
        require((boolean) mDualVanilla.invoke(null, baked, posMat, normMat, t20V, t36D, light, overlay, r, g, b, a),
                "GeckoLib dual 36B+20B failed");
        require(t36D.committedVertices == expectedVerts && t20V.committedVertices == expectedVerts,
                "GeckoLib dual 36B+20B committed mismatch");
        assertVanilla36Parity("GeckoLib dual 36B", rec.ref36, act36D, expectedVerts);
        assertFoil20MatchesEntity56("GeckoLib dual 20B (36B)", rec.ref56, act20V, expectedVerts);

        // 2D-5: Flat cube safety guard (size.y == 0): 56B shader succeeds, 36B vanilla safely falls back!
        GeoBone flatBone = new GeoBone(null, "flat_wing", false, null, false, false);
        GeoCube flatCube = makeGeoCube(-0.5f, 0.0f, -0.5f, 0.5f, 0.0f, 0.5f,
                new Vec3(1.0, 0.0, 1.0), new Vec3(0.2, 0.3, 0.1), new Vec3(16, 0, 16), false, false);
        flatBone.getCubes().add(flatCube);
        Object flatBaked = mResolve.invoke(null, flatBone, flatBone.getCubes());
        require(flatBaked != null, "Flat bone bake returned null");
        ByteBuffer flat56 = ByteBuffer.allocateDirect(24 * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget flatT56 = new FakeShaderTarget(flat56, DefaultVertexFormat.f_85812_, 56);
        require((boolean) mShader.invoke(null, flatBaked, posMat, flatT56, DefaultVertexFormat.f_85812_,
                entityIds, itemId, light, overlay, r, g, b, a), "Flat bone 56B shader must succeed");
        ByteBuffer flat36 = ByteBuffer.allocateDirect(24 * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget flatT36 = new FakeModelTarget(flat36);
        require(!(boolean) mVanilla.invoke(null, flatBaked, posMat, normMat, flatT36, light, overlay, r, g, b, a),
                "Flat bone 36B vanilla must fall back so fixInvertedFlatCube runs");
        require(flatT36.committedVertices == 0, "Flat bone 36B fallback must not commit vertices");

        // 2D-6: Dynamic cube mutation invalidates cached bone snapshot cleanly!
        GeoCube replacement = makeGeoCube(-0.1f, -0.2f, -0.3f, 0.4f, 0.3f, 0.2f,
                new Vec3(0, 0, 0), new Vec3(0.1, 0.2, 0.3), new Vec3(8, 8, 8), false, false);
        bone.getCubes().set(0, replacement);
        Object rebaked = mResolve.invoke(null, bone, bone.getCubes());
        require(rebaked != null && rebaked != baked, "Mutated GeoBone cube list must trigger re-bake");

        // 2D-7: Entry-point safety guards (hidden bone, custom subclass, non-direct VertexConsumer)
        AtomicInteger customVerts = new AtomicInteger();
        VertexConsumer customConsumer = countingConsumer(customVerts);
        require(!PackedGeckoLibGeometry.renderCubesOfBone(
                new CustomRenderCubeGeoRenderer(), refStack, bone, customConsumer, light, overlay, r, g, b, a),
                "Custom renderCube GeoRenderer must return false");
        Field boneCacheField = PackedGeckoLibGeometry.class.getDeclaredField("BONE_CACHE");
        boneCacheField.setAccessible(true);
        Map<?, ?> boneCache = (Map<?, ?>) boneCacheField.get(null);
        int cachedBones = boneCache.size();
        GeoBone uncachedBone = new GeoBone(null, "non_direct", false, null, false, false);
        uncachedBone.getCubes().add(cube0);
        require(!PackedGeckoLibGeometry.renderCubesOfBone(
                stdRenderer, refStack, uncachedBone, customConsumer, light, overlay, r, g, b, a),
                "Non-direct VertexConsumer must return false");
        require(boneCache.size() == cachedBones, "Non-direct VertexConsumer must not bake or cache geometry");
        require(customVerts.get() == 0, "Fallback guards must emit 0 vertices");

        GeoBone hiddenBone = new GeoBone(null, "hidden_part", false, null, false, false);
        hiddenBone.getCubes().add(cube0);
        hiddenBone.setHidden(true);
        require(PackedGeckoLibGeometry.renderCubesOfBone(
                stdRenderer, refStack, hiddenBone, customConsumer, light, overlay, r, g, b, a),
                "Hidden GeoBone must return true immediately");
        require(customVerts.get() == 0, "Hidden GeoBone must emit 0 vertices");
    }

    private static void verifyGeckoLibUnavailableFallback() {
        GeoBone bone = new GeoBone(null, "test", false, null, false, false);
        bone.getCubes().add(makeGeoCube(0f, 0f, 0f, 0.5f, 0.5f, 0.5f,
                Vec3.f_82478_, Vec3.f_82478_, new Vec3(8, 8, 8), false, false));
        PoseStack stack = new PoseStack();
        require(!PackedGeckoLibGeometry.renderCubesOfBone(
                new StandardTestGeoRenderer(), stack, bone, nullConsumer(), 240, 10, 1f, 1f, 1f, 1f),
                "PackedGeckoLibGeometry must return false when native is unavailable");
    }

    private static void verifyMaidBedrockParityAndGuards(PoseStack.Pose pose, Matrix4f posMat, Matrix3f normMat)
            throws Exception {
        PackedMaidBedrockGeometry.clearNativeArenaCache();

        // Build a BedrockPart mixing ALL 4 supported Maid cube classes:
        // 1) BedrockCubeBox (non-mirrored, 6 faces)
        // 2) BedrockCubeBox (mirrored, 6 faces)
        // 3) SodiumBedrockCubeBox (mirrored, 6 faces)
        // 4) BedrockCubePerFace (4 active faces; DOWN=null and EAST=zero-size skipped via emptyFacesMask!)
        // 5) SodiumBedrockCubePerFace (5 active faces; NORTH=null skipped via emptyFacesMask!)
        BedrockPart part = new BedrockPart();
        BedrockCubeBox box0 = new BedrockCubeBox(0f, 0f, -4f, -2f, -3f, 8f, 6f, 5f, 0.25f, false, 64f, 64f);
        BedrockCubeBox box1 = new BedrockCubeBox(16f, 8f, 1f, -3f, -2f, 5f, 7f, 4f, 0.0f, true, 64f, 64f);
        SodiumBedrockCubeBox sbox = new SodiumBedrockCubeBox(8f, 16f, -3f, 2f, -1f, 6f, 4f, 6f, 0.5f, true, 128f, 64f);
        FaceUVsItem uvs1 = new FaceUVsItem(
                new FaceItem(new float[]{0f, 0f}, new float[]{8f, 6f}),   // north
                new FaceItem(new float[]{8f, 0f}, new float[]{0f, 0f}),   // east (zero size -> empty!)
                new FaceItem(new float[]{16f, 4f}, new float[]{8f, 6f}),  // south
                new FaceItem(new float[]{24f, 4f}, new float[]{5f, 6f}),  // west
                new FaceItem(new float[]{4f, 12f}, new float[]{8f, 5f}),  // up
                null                                                      // down (null -> empty!)
        );
        BedrockCubePerFace pf0 = new BedrockCubePerFace(-2f, -1f, -4f, 6f, 5f, 4f, 0.125f, 64f, 64f, uvs1);
        FaceUVsItem uvs2 = new FaceUVsItem(
                null,                                                     // north (null -> empty!)
                new FaceItem(new float[]{4f, 2f}, new float[]{4f, 8f}),   // east
                new FaceItem(new float[]{10f, 2f}, new float[]{6f, 8f}),  // south
                new FaceItem(new float[]{18f, 2f}, new float[]{4f, 8f}),  // west
                new FaceItem(new float[]{24f, 2f}, new float[]{6f, 4f}),  // up
                new FaceItem(new float[]{32f, 2f}, new float[]{6f, 4f})   // down
        );
        SodiumBedrockCubePerFace spf = new SodiumBedrockCubePerFace(2f, 0.5f, 1f, 5f, 8f, 3f, 0.0f, 64f, 32f, uvs2);

        part.cubes.add(box0);
        part.cubes.add(box1);
        part.cubes.add(sbox);
        part.cubes.add(pf0);
        part.cubes.add(spf);

        int expectedQuads = 6 + 6 + 6 + 4 + 5;
        int expectedVerts = expectedQuads * 4;

        float r = 0.85f, g = 0.72f, b = 0.96f, a = 0.90f;
        int light = 0x00F000B0;
        int overlay = 0x000A0003;
        int entityIds = 0x00090013;
        short itemId = 23;

        // Ground-truth reference via REAL unmodified BedrockPart.compile(...)
        RecordingGeoConsumer rec = new RecordingGeoConsumer(expectedVerts, entityIds, itemId);
        Method realCompile = BedrockPart.class.getDeclaredMethod("compile",
                PoseStack.Pose.class, VertexConsumer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        realCompile.setAccessible(true);
        realCompile.invoke(part, pose, rec.asConsumer(), light, overlay, r, g, b, a);
        require(rec.vertexCount == expectedVerts,
                "BedrockPart reference vertex count mismatch: " + rec.vertexCount + " vs " + expectedVerts);
        rec.finishShader56Quads();

        // Bake & verify persistent handle cache hit
        Method mResolve = PackedMaidBedrockGeometry.class.getDeclaredMethod(
                "resolveBakedPart", BedrockPart.class, ObjectList.class);
        mResolve.setAccessible(true);
        Object baked = mResolve.invoke(null, part, part.cubes);
        require(baked != null, "resolveBakedPart returned null");
        require(mResolve.invoke(null, part, part.cubes) == baked,
                "Second resolveBakedPart must return cached BakedPartEntry");
        Class<?> entryClass = baked.getClass();

        // 2E-1: 56B Iris Entity Shader
        ByteBuffer act56 = ByteBuffer.allocateDirect(expectedVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56 = new FakeShaderTarget(act56, DefaultVertexFormat.f_85812_, 56);
        Method mShader = PackedMaidBedrockGeometry.class.getDeclaredMethod("renderShaderPart",
                entryClass, Matrix4f.class, ShaderEntityBufferAccess.class, VertexFormat.class,
                int.class, short.class, int.class, int.class, float.class, float.class, float.class, float.class);
        mShader.setAccessible(true);
        require((boolean) mShader.invoke(null, baked, posMat, t56, DefaultVertexFormat.f_85812_,
                entityIds, itemId, light, overlay, r, g, b, a), "Maid 56B renderShaderPart failed");
        require(t56.committedVertices == expectedVerts, "Maid 56B committed mismatch");
        assertShader56Parity("Maid BedrockPart 56B", rec.ref56, act56, expectedVerts);

        // 2E-2: 56B + 20B Foil
        ByteBuffer act56D = ByteBuffer.allocateDirect(expectedVerts * 56).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20D = ByteBuffer.allocateDirect(expectedVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeShaderTarget t56D = new FakeShaderTarget(act56D, DefaultVertexFormat.f_85812_, 56);
        FakeShaderTarget t20D = new FakeShaderTarget(act20D, DefaultVertexFormat.f_85817_, 20);
        Method mDualShader = PackedMaidBedrockGeometry.class.getDeclaredMethod("renderDualShaderPart",
                entryClass, Matrix4f.class, ShaderEntityBufferAccess.class, ShaderEntityBufferAccess.class,
                VertexFormat.class, int.class, short.class, int.class, int.class,
                float.class, float.class, float.class, float.class);
        mDualShader.setAccessible(true);
        require((boolean) mDualShader.invoke(null, baked, posMat, t20D, t56D, DefaultVertexFormat.f_85812_,
                entityIds, itemId, light, overlay, r, g, b, a), "Maid dual 56B+20B failed");
        require(t56D.committedVertices == expectedVerts && t20D.committedVertices == expectedVerts,
                "Maid dual 56B+20B committed mismatch");
        assertShader56Parity("Maid BedrockPart dual 56B", rec.ref56, act56D, expectedVerts);
        assertFoil20MatchesEntity56("Maid BedrockPart dual 20B", rec.ref56, act20D, expectedVerts);

        // 2E-3: 36B Vanilla NEW_ENTITY
        ByteBuffer act36 = ByteBuffer.allocateDirect(expectedVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget t36 = new FakeModelTarget(act36);
        Method mVanilla = PackedMaidBedrockGeometry.class.getDeclaredMethod("renderVanillaPart",
                entryClass, Matrix4f.class, Matrix3f.class, TacZModelBuffer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mVanilla.setAccessible(true);
        require((boolean) mVanilla.invoke(null, baked, posMat, normMat, t36, light, overlay, r, g, b, a),
                "Maid 36B renderVanillaPart failed");
        require(t36.committedVertices == expectedVerts, "Maid 36B committed mismatch");
        assertVanilla36Parity("Maid BedrockPart 36B", rec.ref36, act36, expectedVerts);

        // 2E-4: 36B + 20B Foil
        ByteBuffer act36D = ByteBuffer.allocateDirect(expectedVerts * 36).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer act20V = ByteBuffer.allocateDirect(expectedVerts * 20).order(ByteOrder.LITTLE_ENDIAN);
        FakeModelTarget t36D = new FakeModelTarget(act36D);
        FakeShaderTarget t20V = new FakeShaderTarget(act20V, DefaultVertexFormat.f_85817_, 20);
        Method mDualVanilla = PackedMaidBedrockGeometry.class.getDeclaredMethod("renderDualVanillaPart",
                entryClass, Matrix4f.class, Matrix3f.class, ShaderEntityBufferAccess.class, TacZModelBuffer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        mDualVanilla.setAccessible(true);
        require((boolean) mDualVanilla.invoke(null, baked, posMat, normMat, t20V, t36D, light, overlay, r, g, b, a),
                "Maid dual 36B+20B failed");
        require(t36D.committedVertices == expectedVerts && t20V.committedVertices == expectedVerts,
                "Maid dual 36B+20B committed mismatch");
        assertVanilla36Parity("Maid BedrockPart dual 36B", rec.ref36, act36D, expectedVerts);
        assertFoil20MatchesEntity56("Maid BedrockPart dual 20B (36B)", rec.ref56, act20V, expectedVerts);

        // 2E-5: Dynamic cube list mutation invalidates cached snapshot cleanly
        BedrockCubeBox replacement = new BedrockCubeBox(4f, 4f, 0f, 0f, 0f, 3f, 3f, 3f, 0f, false, 64f, 64f);
        part.cubes.set(0, replacement);
        Object rebaked = mResolve.invoke(null, part, part.cubes);
        require(rebaked != null && rebaked != baked, "Mutated BedrockPart.cubes must trigger re-bake");

        // 2E-6: Custom BedrockCube subclass marks part unsupported & falls back
        BedrockPart customPart = new BedrockPart();
        customPart.cubes.add((p, normals, c, l, o, cr, cg, cb, ca) -> {});
        Object customEntry = mResolve.invoke(null, customPart, customPart.cubes);
        Field supportedField = entryClass.getDeclaredField("supported");
        supportedField.setAccessible(true);
        require(customEntry != null && !supportedField.getBoolean(customEntry),
                "Custom BedrockCube implementation must be marked unsupported");

        // 2E-7: All-empty-face BedrockCubePerFace bakes with quadCount=0 and supported=true
        BedrockPart zeroFacePart = new BedrockPart();
        zeroFacePart.cubes.add(new BedrockCubePerFace(0f, 0f, 0f, 4f, 4f, 4f, 0f, 64f, 64f,
                new FaceUVsItem(null, null, null, null, null, null)));
        Object zeroFaceEntry = mResolve.invoke(null, zeroFacePart, zeroFacePart.cubes);
        Field quadCountField = entryClass.getDeclaredField("quadCount");
        quadCountField.setAccessible(true);
        require(zeroFaceEntry != null && supportedField.getBoolean(zeroFaceEntry)
                && quadCountField.getInt(zeroFaceEntry) == 0,
                "All-empty BedrockCubePerFace must bake as supported with 0 quads");

        // 2E-8: Entry-point safety guards (empty part returns true; non-direct consumer returns false without baking)
        AtomicInteger customVerts = new AtomicInteger();
        VertexConsumer customConsumer = countingConsumer(customVerts);
        BedrockPart emptyPart = new BedrockPart();
        require(PackedMaidBedrockGeometry.compilePart(emptyPart, pose, customConsumer, light, overlay, r, g, b, a),
                "Empty BedrockPart must return true immediately");
        require(customVerts.get() == 0, "Empty BedrockPart must emit 0 vertices");

        PackedMaidBedrockGeometry.clearNativeArenaCache();
        Field cacheField = PackedMaidBedrockGeometry.class.getDeclaredField("PART_CACHE");
        cacheField.setAccessible(true);
        java.util.Map<?, ?> partCache = (java.util.Map<?, ?>) cacheField.get(null);
        require(!PackedMaidBedrockGeometry.compilePart(part, pose, customConsumer, light, overlay, r, g, b, a),
                "Non-direct VertexConsumer must return false");
        require(customVerts.get() == 0 && partCache.isEmpty(),
                "Non-direct VertexConsumer must emit 0 vertices and avoid uploading to PART_CACHE");
    }

    private static void verifyMaidBedrockUnavailableFallback() {
        BedrockPart part = new BedrockPart();
        part.cubes.add(new BedrockCubeBox(0f, 0f, 0f, 0f, 0f, 4f, 4f, 4f, 0f, false, 64f, 64f));
        PoseStack stack = new PoseStack();
        require(!PackedMaidBedrockGeometry.compilePart(
                part, stack.m_85850_(), nullConsumer(), 240, 10, 1f, 1f, 1f, 1f),
                "PackedMaidBedrockGeometry must return false when native is unavailable");
    }

    private static void verifyCitadelDeoptHardeningParity() throws Exception {
        float[][] cases = {
                {0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f},               // identity
                {5.5f, -3.25f, 8.0f, 0.45f, -0.82f, 1.13f, 1f, 1f, 1f}, // rotated unit scale
                {2f, 4f, -6f, -0.35f, 0.6f, 0.9f, 2.5f, 2.5f, 2.5f},    // dragon uniform positive scale
                {-1f, 2f, 3f, 0.2f, -0.5f, 0.7f, 1.5f, 0.75f, 2.0f},    // non-uniform scale
                {1f, -1f, 2f, 0.1f, 0.2f, -0.3f, -1f, -1f, -1f}         // negative uniform scale (vanilla quirk!)
        };
        for (int i = 0; i < cases.length; i++) {
            float[] c = cases[i];
            PoseStack ref = new PoseStack();
            PoseStack fast = new PoseStack();
            // Start from a non-identity parent pose to exercise full matrix composition
            ref.m_252880_(0.25f, -0.5f, 1.0f);
            ref.m_252781_(com.mojang.math.Axis.f_252436_.m_252961_(0.3f));
            fast.m_252880_(0.25f, -0.5f, 1.0f);
            fast.m_252781_(com.mojang.math.Axis.f_252436_.m_252961_(0.3f));

            ref.m_252880_(c[0] / 16.0F, c[1] / 16.0F, c[2] / 16.0F);
            if (c[5] != 0.0F) ref.m_252781_(com.mojang.math.Axis.f_252403_.m_252961_(c[5]));
            if (c[4] != 0.0F) ref.m_252781_(com.mojang.math.Axis.f_252436_.m_252961_(c[4]));
            if (c[3] != 0.0F) ref.m_252781_(com.mojang.math.Axis.f_252529_.m_252961_(c[3]));
            if (c[6] != 1.0F || c[7] != 1.0F || c[8] != 1.0F) ref.m_85841_(c[6], c[7], c[8]);

            PackedCitadelGeometry.translateAndRotateFast(fast, c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8]);
            require(ref.m_85850_().m_252922_().equals(fast.m_85850_().m_252922_(), 1e-5f),
                    "translateAndRotateFast Matrix4f mismatch for case " + i);
            float[] rm = new float[9];
            float[] fm = new float[9];
            ref.m_85850_().m_252943_().get(rm);
            fast.m_85850_().m_252943_().get(fm);
            for (int k = 0; k < 9; k++) {
                float tol = 1e-5f * Math.max(1.0f, Math.abs(rm[k]));
                require(Math.abs(rm[k] - fm[k]) <= tol,
                        "translateAndRotateFast Matrix3f mismatch for case " + i + " idx=" + k
                                + " ref=" + rm[k] + " fast=" + fm[k]);
            }

            // Verify unscaleForChildren parity (both scaleChildren=true and scaleChildren=false)
            for (boolean scaleChildren : new boolean[]{true, false}) {
                PoseStack refChild = new PoseStack();
                PoseStack fastChild = new PoseStack();
                refChild.m_85850_().m_252922_().set(ref.m_85850_().m_252922_());
                refChild.m_85850_().m_252943_().set(ref.m_85850_().m_252943_());
                fastChild.m_85850_().m_252922_().set(ref.m_85850_().m_252922_());
                fastChild.m_85850_().m_252943_().set(ref.m_85850_().m_252943_());
                if (!scaleChildren && (c[6] != 1.0F || c[7] != 1.0F || c[8] != 1.0F)) {
                    refChild.m_85841_(
                            1.0F / Math.max(c[6], 1.0E-4F),
                            1.0F / Math.max(c[7], 1.0E-4F),
                            1.0F / Math.max(c[8], 1.0E-4F));
                }
                PackedCitadelGeometry.unscaleForChildren(fastChild, scaleChildren, c[6], c[7], c[8]);
                require(refChild.m_85850_().m_252922_().equals(fastChild.m_85850_().m_252922_(), 1e-5f),
                        "unscaleForChildren Matrix4f mismatch case=" + i + " scaleChildren=" + scaleChildren);
                float[] rcm = new float[9];
                float[] fcm = new float[9];
                refChild.m_85850_().m_252943_().get(rcm);
                fastChild.m_85850_().m_252943_().get(fcm);
                for (int k = 0; k < 9; k++) {
                    float tol = 1e-5f * Math.max(1.0f, Math.abs(rcm[k]));
                    require(Math.abs(rcm[k] - fcm[k]) <= tol,
                            "unscaleForChildren Matrix3f mismatch case=" + i + " scaleChildren=" + scaleChildren
                                    + " idx=" + k + " ref=" + rcm[k] + " fast=" + fcm[k]);
                }
            }
        }

        // Verify pre-populated POSE_POOL has >= 32 poses ready and growPosePoolCold handles depth > 32
        Field poolField = PackedCitadelGeometry.class.getDeclaredField("posePool");
        poolField.setAccessible(true);
        PoseStack.Pose[] pool = (PoseStack.Pose[]) poolField.get(null);
        require(pool != null && pool.length >= 32 && pool[31] != null,
                "PackedCitadelGeometry.posePool must be pre-populated with >= 32 poses");
        Method grow = PackedCitadelGeometry.class.getDeclaredMethod("growPosePoolCold", int.class);
        grow.setAccessible(true);
        PoseStack.Pose grown = (PoseStack.Pose) grow.invoke(null, 40);
        require(grown != null, "growPosePoolCold(40) returned null");
        PoseStack.Pose[] afterGrow = (PoseStack.Pose[]) poolField.get(null);
        require(afterGrow.length > 40 && afterGrow[40] == grown, "growPosePoolCold did not expand pool");
        Method reset = PackedCitadelGeometry.class.getDeclaredMethod("resetPosePoolCold");
        reset.setAccessible(true);
        reset.invoke(null);
    }

    private static void verifyLlibraryFallbackAndGuards() {
        float[] geom = PackedLlibraryGeometry.packBox(0, 0, -2f, -1f, -3f, 4f, 6f, 5f, 0f, 0f, 0f, false, 64f, 64f);
        require(geom != null && geom.length == 96, "packBox must return 96 floats");

        Matrix4f posMat = new Matrix4f().translation(1f, 2f, 3f);
        Matrix3f normMat = new Matrix3f();

        // Non-direct / custom VertexConsumer MUST return false and emit 0 vertices
        AtomicInteger customVerts = new AtomicInteger();
        VertexConsumer customConsumer = countingConsumer(customVerts);
        ObjectArrayList<Object> standardList = new ObjectArrayList<>();
        standardList.add(new FakeLlibraryBox(geom, true));
        boolean handled = PackedLlibraryGeometry.renderCubes(
                standardList, posMat, normMat, customConsumer, 240, 10, 1f, 1f, 1f, 1f);
        require(!handled && customVerts.get() == 0,
                "Non-direct VertexConsumer must fall back to original LLibrary path without emitting");

        boolean handledSingle = PackedLlibraryGeometry.renderSingleBox(
                geom, posMat, normMat, customConsumer, 240, 10, 1f, 1f, 1f, 1f);
        require(!handledSingle && customVerts.get() == 0,
                "renderSingleBox on non-direct consumer must return false");

        // Subclass guard: stannum$isStandardModelBox() == false MUST return false
        ObjectArrayList<Object> subclassList = new ObjectArrayList<>();
        subclassList.add(new FakeLlibraryBox(geom, false));
        require(!PackedLlibraryGeometry.renderCubes(
                subclassList, posMat, normMat, customConsumer, 240, 10, 1f, 1f, 1f, 1f),
                "Custom ModelBox subclass must fall back");

        // translateRotateFast exact parity with vanilla PoseStack.translate + mulPose(ZP, YP, XP)
        PoseStack ref = new PoseStack();
        PoseStack fast = new PoseStack();
        float rx = 5.5f, ry = -3.25f, rz = 8.0f;
        float ax = 0.45f, ay = -0.82f, az = 1.13f;
        ref.m_252880_(rx / 16.0F, ry / 16.0F, rz / 16.0F);
        ref.m_252781_(com.mojang.math.Axis.f_252403_.m_252961_(az));
        ref.m_252781_(com.mojang.math.Axis.f_252436_.m_252961_(ay));
        ref.m_252781_(com.mojang.math.Axis.f_252529_.m_252961_(ax));
        PackedLlibraryGeometry.translateRotateFast(fast, rx, ry, rz, ax, ay, az);
        require(ref.m_85850_().m_252922_().equals(fast.m_85850_().m_252922_(), 1e-6f),
                "translateRotateFast Matrix4f mismatch");
        require(ref.m_85850_().m_252943_().equals(fast.m_85850_().m_252943_(), 1e-6f),
                "translateRotateFast Matrix3f mismatch");
    }

    // ============================= 3. BATCH NOISE PARITY =============================

    private static void verifyBatchNoiseParity() throws Exception {
        RandomSource rnd1 = RandomSource.m_216335_(0x5EED_CAFE_1234L);
        BlendedNoise blended = new BlendedNoise(rnd1, 0.25D, 0.125D, 80.0D, 160.0D, 8.0D);

        NormalNoise normalA = NormalNoise.m_230504_(RandomSource.m_216335_(101L), -7, 1.0, 1.0, 2.0, 0.5, 1.0);
        NormalNoise normalB = NormalNoise.m_230504_(RandomSource.m_216335_(202L), -5, 1.0, 0.5, 1.0, 1.0);
        NormalNoise normalC = NormalNoise.m_230504_(RandomSource.m_216335_(303L), -4, 1.0, 1.0);
        DensityFunction.NoiseHolder holderA = new DensityFunction.NoiseHolder(Holder.m_205709_(null), normalA);
        DensityFunction.NoiseHolder holderB = new DensityFunction.NoiseHolder(Holder.m_205709_(null), normalB);
        DensityFunction.NoiseHolder holderC = new DensityFunction.NoiseHolder(Holder.m_205709_(null), normalC);

        // Provider 1: Slice provider (49 vertical points)
        FakeNoiseChunk sliceChunk = FakeNoiseChunk.create(48, -8, 12, -17, 4, 4, 8, 192, -64, -272, 2, 3);
        FakeSliceProvider sliceProvider = new FakeSliceProvider(sliceChunk);
        // Provider 2: 3D Cell provider (4*4*8 = 128 points, ORDER_YXZ dy=-1)
        FakeNoiseChunk cellProvider = FakeNoiseChunk.create(48, -8, 12, -17, 4, 4, 8, -320, 48, 512, 0, 0);
        // Provider 3: General scattered provider (67 points)
        FakeGeneralProvider generalProvider = new FakeGeneralProvider(67, 987654321L);

        // 3A. BlendedNoise across all 3 providers + NoiseChunk counter preservation
        verifyBlendedWithProvider("BlendedNoise slice", blended, sliceProvider, 49);
        require(sliceChunk.lastSliceBlockY == (48 - 8) * 8
                        && sliceChunk.lastSliceTimestamp == 49
                        && sliceChunk.lastSliceIndex == 48,
                "NoiseChunk finishSliceFill state mismatch: blockY=" + sliceChunk.lastSliceBlockY
                        + " ts=" + sliceChunk.lastSliceTimestamp + " idx=" + sliceChunk.lastSliceIndex);

        verifyBlendedWithProvider("BlendedNoise 3D cell", blended, cellProvider, 128);
        require(cellProvider.lastCellInX == 3 && cellProvider.lastCellInZ == 3 && cellProvider.lastCellCount == 128,
                "NoiseChunk finishCellFill state mismatch");

        verifyBlendedWithProvider("BlendedNoise general", blended, generalProvider, 67);

        // 3B. DensityFunctions$Noise across all 3 providers
        verifyNoiseWithProvider("Noise slice", holderA, 0.25D, 0.5D, sliceProvider, 49);
        verifyNoiseWithProvider("Noise cell", holderA, 1.0D, 0.125D, cellProvider, 128);
        verifyNoiseWithProvider("Noise general", holderA, 0.75D, 0.25D, generalProvider, 67);

        // 3C. ShiftA / ShiftB / Shift (including slice Y-independent shortcut!)
        verifyShiftWithProvider("ShiftA slice", 0, holderB, sliceProvider, 49);
        verifyShiftWithProvider("ShiftB slice", 1, holderB, sliceProvider, 49);
        verifyShiftWithProvider("Shift slice", 2, holderB, sliceProvider, 49);
        verifyShiftWithProvider("ShiftA cell", 0, holderB, cellProvider, 128);
        verifyShiftWithProvider("ShiftB cell", 1, holderB, cellProvider, 128);
        verifyShiftWithProvider("Shift cell", 2, holderB, cellProvider, 128);
        verifyShiftWithProvider("ShiftA general", 0, holderB, generalProvider, 67);
        verifyShiftWithProvider("ShiftB general", 1, holderB, generalProvider, 67);
        verifyShiftWithProvider("Shift general", 2, holderB, generalProvider, 67);

        // 3D. ShiftedNoise (with zero shiftY AND nested re-entrant ShiftA/ShiftB!)
        DensityFunction shiftA = new BatchBackedShift(0, holderB);
        DensityFunction shiftB = new BatchBackedShift(1, holderC);
        DensityFunction zero = DensityFunctions.m_208263_();
        for (Object[] tc : new Object[][] {
                {"ShiftedNoise slice", sliceProvider, 49},
                {"ShiftedNoise cell", cellProvider, 128},
                {"ShiftedNoise general", generalProvider, 67}
        }) {
            String label = (String) tc[0];
            DensityFunction.ContextProvider prov = (DensityFunction.ContextProvider) tc[1];
            int n = (int) tc[2];
            double[] act = new double[n];
            require(BatchNoiseCompat.tryFillShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, holderA, act, prov),
                    label + " must run batch path");
            double maxErr = 0.0;
            for (int i = 0; i < n; i++) {
                DensityFunction.FunctionContext ctx = prov.m_207263_(i);
                double sx = shiftA.m_207386_(ctx);
                double sz = shiftB.m_207386_(ctx);
                double ref = holderA.m_224006_(ctx.m_207115_() * 0.25D + sx, 0.0D, ctx.m_207113_() * 0.25D + sz);
                maxErr = Math.max(maxErr, Math.abs(act[i] - ref));
            }
            require(maxErr <= NOISE_EPS, label + " maxErr=" + maxErr);
        }

        // 3E. WeirdScaledSampler (both TYPE1 & TYPE2, wrapping nested ShiftedNoise!)
        Class<?> rarityEnum = Class.forName(
                "net.minecraft.world.level.levelgen.DensityFunctions$WeirdScaledSampler$RarityValueMapper");
        Object[] mappers = rarityEnum.getEnumConstants();
        require(mappers != null && mappers.length == 2, "Expected 2 RarityValueMapper constants");
        Field mapperFnField = rarityEnum.getDeclaredField("f_208463_");
        mapperFnField.setAccessible(true);

        DensityFunction nestedInput = new DensityFunction.SimpleFunction() {
            @Override
            public double m_207386_(FunctionContext ctx) {
                return holderB.m_224006_(ctx.m_207115_() * 0.1D, ctx.m_207114_() * 0.1D, ctx.m_207113_() * 0.1D);
            }

            @Override
            public void m_207362_(double[] arr, ContextProvider prov) {
                if (!BatchNoiseCompat.tryFillNoise(holderB, 0.1D, 0.1D, arr, prov)) {
                    prov.m_207207_(arr, this);
                }
            }

            @Override public double m_207402_() { return -1.0; }
            @Override public double m_207401_() { return 1.0; }
            @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
        };

        for (Object mapper : mappers) {
            var fn = (it.unimi.dsi.fastutil.doubles.Double2DoubleFunction) mapperFnField.get(mapper);
            double[] act = new double[128];
            require(BatchNoiseCompat.tryFillWeirdScaled(nestedInput, holderA, mapper, act, cellProvider),
                    "WeirdScaledSampler " + mapper + " must run batch path");
            double maxErr = 0.0;
            for (int i = 0; i < 128; i++) {
                DensityFunction.FunctionContext ctx = cellProvider.m_207263_(i);
                double rarity = fn.get(nestedInput.m_207386_(ctx));
                double ref = rarity * Math.abs(holderA.m_224006_(
                        ctx.m_207115_() / rarity, ctx.m_207114_() / rarity, ctx.m_207113_() / rarity));
                maxErr = Math.max(maxErr, Math.abs(act[i] - ref));
            }
            require(maxErr <= NOISE_EPS, "WeirdScaledSampler " + mapper + " maxErr=" + maxErr);
        }

        // 3F. NoiseChunk$FlatCache 5x5 batch grid
        FakeNoiseChunk flatChunk = FakeNoiseChunk.create(48, -8, -7, 13, 4, 4, 8, 0, 0, 0, 0, 0);
        double[][] values = new double[5][5];
        DensityFunction flatFn = new DensityFunction.SimpleFunction() {
            @Override
            public double m_207386_(FunctionContext ctx) {
                return blended.m_207386_(ctx);
            }

            @Override
            public void m_207362_(double[] arr, ContextProvider prov) {
                if (!BatchNoiseCompat.tryFillBlended(blended, arr, prov)) {
                    prov.m_207207_(arr, this);
                }
            }

            @Override public double m_207402_() { return -1.0; }
            @Override public double m_207401_() { return 1.0; }
            @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
        };
        require(BatchNoiseCompat.tryFillFlatCache(flatChunk, flatFn, values),
                "tryFillFlatCache must run batch path on 5x5 grid");
        double flatMaxErr = 0.0;
        for (int ix = 0; ix <= 4; ix++) {
            int bx = (-7 + ix) << 2;
            for (int iz = 0; iz <= 4; iz++) {
                int bz = (13 + iz) << 2;
                double ref = blended.m_207386_(new DensityFunction.SinglePointContext(bx, 0, bz));
                flatMaxErr = Math.max(flatMaxErr, Math.abs(values[ix][iz] - ref));
            }
        }
        require(flatMaxErr <= NOISE_EPS, "FlatCache 5x5 maxErr=" + flatMaxErr);

        // 3G. Non-power-of-2 scales on fused NormalNoiseHandle.evalGrid (parity <= 1e-12)
        verifyNoiseWithProvider("Noise non-pow2 slice", holderA, 0.37D, 0.19D, sliceProvider, 49);
        verifyNoiseWithProvider("Noise non-pow2 cell", holderA, 0.37D, 0.19D, cellProvider, 128);
        verifyNoiseWithProvider("Noise 2D yScale=0 slice", holderA, 0.25D, 0.0D, sliceProvider, 49);

        // 3H. MUST-PASS Round 2 Composite Density-Tree (Ap2 + RangeChoice + Mapped + Spline + CacheOnce
        //     + CacheAllInCell + FlatCache.fillArray + BlendedNoise + ShiftedNoise + NormalNoise):
        //     seed-exact parity (<= 1e-12) and positive native batch counters.
        verifyCompositeDensityTreeParityAndSpeedup(blended, holderA, holderB, holderC);
    }

    private static void verifyCompositeDensityTreeParityAndSpeedup(
            BlendedNoise blended,
            DensityFunction.NoiseHolder holderA,
            DensityFunction.NoiseHolder holderB,
            DensityFunction.NoiseHolder holderC) throws Exception {
        Class<?> ap2TypeEnum = Class.forName(
                "net.minecraft.world.level.levelgen.DensityFunctions$TwoArgumentSimpleFunction$Type");
        Object[] ap2Types = ap2TypeEnum.getEnumConstants();
        require(ap2Types != null && ap2Types.length == 4, "Expected 4 TwoArgumentSimpleFunction$Type constants");
        Object TYPE_ADD = ap2Types[0];
        Object TYPE_MUL = ap2Types[1];
        Object TYPE_MIN = ap2Types[2];
        Object TYPE_MAX = ap2Types[3];

        // Leaf nodes backed by BatchNoiseCompat in fillArray and exact vanilla in compute()
        DensityFunction blendedDf = new BatchBackedBlended(blended);
        DensityFunction noise3dA = new BatchBackedNoise(holderA, 0.25D, 0.5D);
        DensityFunction noise3dB = new BatchBackedNoise(holderB, 0.125D, 0.25D);
        DensityFunction noise2dC = new BatchBackedNoise(holderC, 0.25D, 0.0D);
        DensityFunction shiftA = new BatchBackedShift(0, holderB);
        DensityFunction shiftB = new BatchBackedShift(1, holderC);
        DensityFunction shifted3d = new BatchBackedShiftedNoise(
                shiftA, DensityFunctions.m_208263_(), shiftB, 0.25D, 0.25D, holderA);

        // Slice & cell providers (slice chunk at firstNoiseX=48, firstNoiseZ=-68 -> blockX=192..208, blockZ=-272..-256)
        FakeNoiseChunk sliceChunk = FakeNoiseChunk.create(48, -8, 48, -68, 4, 4, 8, 192, -64, -272, 2, 3);
        sliceChunk.arrayInterpolationCounter = 7L;
        FakeSliceProvider sliceProvider = new FakeSliceProvider(sliceChunk);

        FakeNoiseChunk cellProvider = FakeNoiseChunk.create(48, -8, 48, -68, 4, 4, 8, 196, 16, -268, 0, 0);
        cellProvider.arrayInterpolationCounter = 11L;

        FakeGeneralProvider generalProvider = new FakeGeneralProvider(67, 0xA1B2C3D4L);

        // FlatCache (5x5 grid covering blockX=192..208, blockZ=-272..-256; generalProvider exercises OOB!)
        double[][] flatValues = new double[5][5];
        require(BatchNoiseCompat.tryFillFlatCache(sliceChunk, noise2dC, flatValues),
                "Composite FlatCache.<init> failed");
        BatchBackedFlatCache flatCacheDf = new BatchBackedFlatCache(sliceChunk, noise2dC, flatValues);

        // CacheOnce wrapping shared shifted3d (tests BOTH full-slice cache hit AND indexed subset safety!)
        BatchBackedCacheOnce sharedCachedShifted = new BatchBackedCacheOnce(sliceChunk, shifted3d);

        // Nested CubicSpline sharing deduplicated coordinates (flatCacheDf + noise3dB)
        DensityFunctions.Spline.Coordinate cFlat = new DensityFunctions.Spline.Coordinate(Holder.m_205709_(flatCacheDf));
        DensityFunctions.Spline.Coordinate cNoise = new DensityFunctions.Spline.Coordinate(Holder.m_205709_(noise3dB));
        CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> innerLo =
                CubicSpline.m_184252_(cNoise)
                        .m_184298_(-0.8f, -0.4f, 0.0f)
                        .m_184298_(0.0f, 0.25f, 0.5f)
                        .m_184298_(0.8f, 0.9f, 0.0f)
                        .m_184297_();
        CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> innerHi =
                CubicSpline.m_184252_(cNoise)
                        .m_184298_(-0.6f, 0.1f, 0.2f)
                        .m_184298_(0.6f, -0.35f, -0.1f)
                        .m_184297_();
        CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> rootSpline =
                CubicSpline.m_184252_(cFlat)
                        .m_216117_(-0.5f, innerLo)
                        .m_216117_(0.1f, innerHi)
                        .m_184298_(0.7f, 0.42f, 0.0f)
                        .m_184297_();
        DensityFunctions.Spline vanillaSpline = new DensityFunctions.Spline(rootSpline);
        DensityFunction splineDf = new BatchBackedSpline(vanillaSpline);

        // Mapped (PureTransformer) + RangeChoice (mixed branches triggering IndexedContextProvider!)
        DensityFunction squeezedSpline = splineDf.m_208234_(); // Mapped -> PureTransformer
        DensityFunction inRangeBranch = new BatchBackedAp2(TYPE_ADD, blendedDf, sharedCachedShifted);
        DensityFunction outOfRangeBranch = new BatchBackedAp2(TYPE_MIN, noise3dA, sharedCachedShifted);
        // Threshold on noise3dB splits points across BOTH in-range and out-of-range!
        DensityFunction rangeChoice = new BatchBackedRangeChoice(
                noise3dB, -0.15D, 0.25D, inRangeBranch, outOfRangeBranch);

        // Outer Ap2 (ADD + MUL + MAX) combining RangeChoice, Mapped(Spline), and shared CacheOnce
        DensityFunction mulGate = new BatchBackedAp2(TYPE_MUL,
                noise3dA.m_208220_(0.0D, 1.0D), // clamp to [0, 1] -> produces exact 0.0 short-circuit!
                rangeChoice);
        DensityFunction maxCombine = new BatchBackedAp2(TYPE_MAX, mulGate, squeezedSpline);
        DensityFunction compositeRoot = new BatchBackedAp2(TYPE_ADD, maxCombine, sharedCachedShifted);

        // Reset counters and verify FULL composite tree on Slice (49), Cell (128), and General (67)!
        NativeNoiseBatch.resetBatchCounters();
        for (Object[] tc : new Object[][] {
                {"Composite tree slice(49)", sliceProvider, 49},
                {"Composite tree cell(128)", cellProvider, 128},
                {"Composite tree general(67)", generalProvider, 67}
        }) {
            String label = (String) tc[0];
            DensityFunction.ContextProvider prov = (DensityFunction.ContextProvider) tc[1];
            int n = (int) tc[2];
            sliceChunk.arrayInterpolationCounter++;
            double[] batchOut = new double[n];
            compositeRoot.m_207362_(batchOut, prov);

            // Exact vanilla single-point compute() reference
            double maxErr = 0.0;
            for (int i = 0; i < n; i++) {
                double ref = compositeRoot.m_207386_(prov.m_207263_(i));
                maxErr = Math.max(maxErr, Math.abs(batchOut[i] - ref));
            }
            require(maxErr <= NOISE_EPS, label + " maxErr=" + maxErr);
        }

        long blendedCalls = NativeNoiseBatch.getBlendedBatchCalls();
        long normalCalls = NativeNoiseBatch.getNormalBatchCalls();
        require(blendedCalls > 0L, "Expected NativeNoiseBatch.getBlendedBatchCalls() > 0, got " + blendedCalls);
        require(normalCalls > 0L, "Expected NativeNoiseBatch.getNormalBatchCalls() > 0, got " + normalCalls);

        // Verify CacheOnce safety under partial IndexedContextProvider BEFORE and AFTER full fill!
        sliceChunk.arrayInterpolationCounter = 99L;
        BatchBackedCacheOnce freshCacheOnce = new BatchBackedCacheOnce(sliceChunk, noise3dA);
        // Step 1: Partial indexed call BEFORE full fill must NOT poison lastArray!
        DensityFunction partialRange = new BatchBackedRangeChoice(
                noise3dB, -0.10D, 0.15D, freshCacheOnce, DensityFunctions.m_208264_(0.5D));
        double[] partialOut = new double[49];
        partialRange.m_207362_(partialOut, sliceProvider);
        require(freshCacheOnce.lastArray == null,
                "CacheOnce must NOT store partial indexed subset into lastArray");
        // Step 2: Full fill populates lastArray(49)
        double[] fullOut = new double[49];
        freshCacheOnce.m_207362_(fullOut, sliceProvider);
        require(freshCacheOnce.lastArray != null && freshCacheOnce.lastArray.length == 49,
                "CacheOnce must populate full 49-element lastArray");
        // Step 3: Subsequent partial indexed call MUST gather from lastArray (0 extra inner calls) & match exact!
        int innerBefore = freshCacheOnce.innerFillCalls;
        double[] partialHitOut = new double[49];
        partialRange.m_207362_(partialHitOut, sliceProvider);
        require(freshCacheOnce.innerFillCalls == innerBefore,
                "CacheOnce indexed hit must gather from lastArray without recomputing inner");
        for (int i = 0; i < 49; i++) {
            require(Math.abs(partialHitOut[i] - partialOut[i]) <= NOISE_EPS,
                    "CacheOnce indexed gather mismatch at i=" + i);
        }
        // Step 4: FlatGridContextProvider call must NEVER pollute CacheOnce.lastArray!
        double[][] flatCheck = new double[5][5];
        require(BatchNoiseCompat.tryFillFlatCache(sliceChunk, freshCacheOnce, flatCheck),
                "FlatCache over CacheOnce must succeed");
        require(freshCacheOnce.lastArray.length == 49,
                "FlatGridContextProvider must NOT overwrite CacheOnce.lastArray with 25-element grid");

        // Verify CacheAllInCell forwarding on FlatGridContextProvider vs same-chunk fallback
        double[] sameChunkOut = new double[49];
        require(!BatchNoiseCompat.tryFillCacheAllInCell(sliceChunk, noise3dA, sameChunkOut, sliceProvider),
                "CacheAllInCell on same-chunk SliceProvider must return false (keep O(1) cell cache)");
        require(!BatchNoiseCompat.tryFillCacheAllInCell(sliceChunk, noise3dA, new double[128], sliceChunk),
                "CacheAllInCell on same-chunk NoiseChunk must return false");
        double[] extOut = new double[67];
        require(BatchNoiseCompat.tryFillCacheAllInCell(sliceChunk, noise3dA, extOut, generalProvider),
                "CacheAllInCell on external provider must forward to filler.fillArray");

        // Verify Ap2 NaN and -0.0 short-circuit edge semantics
        DensityFunction nanAndNegZero = new DensityFunction.SimpleFunction() {
            @Override
            public double m_207386_(FunctionContext ctx) {
                int x = ctx.m_207115_() & 3;
                return switch (x) {
                    case 0 -> -0.0D;
                    case 1 -> Double.NaN;
                    case 2 -> -5.0D;
                    default -> 5.0D;
                };
            }
            @Override public double m_207402_() { return -10.0D; }
            @Override public double m_207401_() { return 10.0D; }
            @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
        };
        DensityFunction boundedArg2 = DensityFunctions.m_208264_(2.0D);
        double[] mulEdge = new double[67];
        require(BatchNoiseCompat.tryFillAp2(TYPE_MUL, nanAndNegZero, boundedArg2, mulEdge, generalProvider),
                "Ap2 MUL edge test failed");
        for (int i = 0; i < 67; i++) {
            double a = nanAndNegZero.m_207386_(generalProvider.m_207263_(i));
            double exp = a == 0.0D ? 0.0D : a * 2.0D;
            require(Double.doubleToRawLongBits(mulEdge[i]) == Double.doubleToRawLongBits(exp),
                    "Ap2 MUL signed-zero/NaN bit mismatch at i=" + i);
        }

        // Verify deep 16-level nested Ap2 tree (> old MAX_RECURSION_DEPTH=8, proves 32-level stack!)
        DensityFunction deep = noise3dA;
        for (int depth = 0; depth < 16; depth++) {
            deep = new BatchBackedAp2(TYPE_ADD, deep, DensityFunctions.m_208264_(0.01D * (depth + 1)));
        }
        double[] deepOut = new double[49];
        deep.m_207362_(deepOut, sliceProvider);
        double deepErr = 0.0;
        for (int i = 0; i < 49; i++) {
            deepErr = Math.max(deepErr, Math.abs(deepOut[i] - deep.m_207386_(sliceProvider.m_207263_(i))));
        }
        require(deepErr <= NOISE_EPS, "Deep 16-level Ap2 tree maxErr=" + deepErr);

        // Real wall-time speedup microbenchmark on composite 49-point vertical slice!
        // Use a realistic Overworld-like slice tree without CacheOnce counter overhead so both paths do equal math.
        DensityFunction benchInRange = new BatchBackedAp2(TYPE_ADD, blendedDf, shifted3d);
        DensityFunction benchOutRange = new BatchBackedAp2(TYPE_MIN, noise3dA, shifted3d);
        DensityFunction benchRange = new BatchBackedRangeChoice(noise3dB, -0.15D, 0.25D, benchInRange, benchOutRange);
        DensityFunction benchRoot = new BatchBackedAp2(TYPE_ADD, benchRange, squeezedSpline);

        double[] benchArr = new double[49];
        // Warmup JIT
        double sink = 0.0;
        for (int w = 0; w < 200; w++) {
            benchRoot.m_207362_(benchArr, sliceProvider);
            sink += benchArr[w % 49];
            for (int i = 0; i < 49; i++) {
                sink += benchRoot.m_207386_(sliceProvider.m_207263_(i));
            }
        }
        int iters = 500;
        long bestScalarNs = Long.MAX_VALUE;
        long bestBatchNs = Long.MAX_VALUE;
        NativeNoiseBatch.resetBatchCounters();
        for (int run = 0; run < 3; run++) {
            long t0 = System.nanoTime();
            for (int it = 0; it < iters; it++) {
                for (int i = 0; i < 49; i++) {
                    benchArr[i] = benchRoot.m_207386_(sliceProvider.m_207263_(i));
                }
                sink += benchArr[0];
            }
            bestScalarNs = Math.min(bestScalarNs, System.nanoTime() - t0);

            long t1 = System.nanoTime();
            for (int it = 0; it < iters; it++) {
                benchRoot.m_207362_(benchArr, sliceProvider);
                sink += benchArr[0];
            }
            bestBatchNs = Math.min(bestBatchNs, System.nanoTime() - t1);
        }
        long scalarNs = bestScalarNs;
        long batchNs = bestBatchNs;
        double speedup = (double) scalarNs / (double) Math.max(1L, batchNs);
        System.out.printf(
                "Composite slice(49) bench (x%d): scalar=%.2f us/slice, batch=%.2f us/slice, speedup=%.2fx "
                        + "(blendedCalls=%d, normalCalls=%d, sink=%.3f)%n",
                iters,
                scalarNs / (iters * 1000.0),
                batchNs / (iters * 1000.0),
                speedup,
                NativeNoiseBatch.getBlendedBatchCalls(),
                NativeNoiseBatch.getNormalBatchCalls(),
                sink);
        require(NativeNoiseBatch.getBlendedBatchCalls() > 0L && NativeNoiseBatch.getNormalBatchCalls() > 0L,
                "Benchmark composite slice must invoke both BlendedHandle and NormalNoiseHandle");
        if (Boolean.getBoolean("stannum.strictBench")) {
            require(speedup >= 2.0D, "Expected composite slice speedup >= 2.0x, got " + speedup);
        }
    }

    private static void verifyBlendedWithProvider(String label, BlendedNoise noise,
                                                  DensityFunction.ContextProvider provider, int n) {
        double[] act = new double[n];
        require(BatchNoiseCompat.tryFillBlended(noise, act, provider), label + " must run batch path");
        double maxErr = 0.0;
        for (int i = 0; i < n; i++) {
            double ref = noise.m_207386_(provider.m_207263_(i));
            maxErr = Math.max(maxErr, Math.abs(act[i] - ref));
        }
        require(maxErr <= NOISE_EPS, label + " maxErr=" + maxErr);
    }

    private static void verifyNoiseWithProvider(String label, DensityFunction.NoiseHolder holder,
                                                double xzScale, double yScale,
                                                DensityFunction.ContextProvider provider, int n) {
        double[] act = new double[n];
        require(BatchNoiseCompat.tryFillNoise(holder, xzScale, yScale, act, provider), label + " must run batch path");
        double maxErr = 0.0;
        for (int i = 0; i < n; i++) {
            DensityFunction.FunctionContext ctx = provider.m_207263_(i);
            double ref = holder.m_224006_(ctx.m_207115_() * xzScale, ctx.m_207114_() * yScale, ctx.m_207113_() * xzScale);
            maxErr = Math.max(maxErr, Math.abs(act[i] - ref));
        }
        require(maxErr <= NOISE_EPS, label + " maxErr=" + maxErr);
    }

    private static void verifyShiftWithProvider(String label, int kind, DensityFunction.NoiseHolder holder,
                                                DensityFunction.ContextProvider provider, int n) {
        double[] act = new double[n];
        boolean ok = switch (kind) {
            case 0 -> BatchNoiseCompat.tryFillShiftA(holder, act, provider);
            case 1 -> BatchNoiseCompat.tryFillShiftB(holder, act, provider);
            default -> BatchNoiseCompat.tryFillShift(holder, act, provider);
        };
        require(ok, label + " must run batch path");
        double maxErr = 0.0;
        for (int i = 0; i < n; i++) {
            DensityFunction.FunctionContext ctx = provider.m_207263_(i);
            double bx = ctx.m_207115_() * 0.25D;
            double by = ctx.m_207114_() * 0.25D;
            double bz = ctx.m_207113_() * 0.25D;
            double ref = switch (kind) {
                case 0 -> holder.m_224006_(bx, 0.0D, bz) * 4.0D;
                case 1 -> holder.m_224006_(bz, bx, 0.0D) * 4.0D;
                default -> holder.m_224006_(bx, by, bz) * 4.0D;
            };
            maxErr = Math.max(maxErr, Math.abs(act[i] - ref));
        }
        require(maxErr <= NOISE_EPS, label + " maxErr=" + maxErr);
    }

    private static void verifyNoiseUnavailableFallback() throws Exception {
        RandomSource rnd = RandomSource.m_216335_(77L);
        BlendedNoise blended = new BlendedNoise(rnd, 0.25D, 0.125D, 80.0D, 160.0D, 8.0D);
        FakeGeneralProvider prov = new FakeGeneralProvider(16, 123L);
        require(!BatchNoiseCompat.tryFillBlended(blended, new double[16], prov),
                "BatchNoiseCompat must return false when native is unavailable");
        Class<?> ap2TypeEnum = Class.forName(
                "net.minecraft.world.level.levelgen.DensityFunctions$TwoArgumentSimpleFunction$Type");
        require(!BatchNoiseCompat.tryFillAp2(ap2TypeEnum.getEnumConstants()[0],
                        blended, blended, new double[16], prov),
                "BatchNoiseCompat.tryFillAp2 must return false when native is unavailable");
        require(!BatchNoiseCompat.tryFillRangeChoice(blended, -0.5, 0.5, blended, blended, new double[16], prov),
                "BatchNoiseCompat.tryFillRangeChoice must return false when native is unavailable");
    }

    // ============================= 3I. ROUND 3: FLATCACHE/CACHE2D MISS MEMO & FAST BIOME BATCH =============================

    private static void verifyFlatCacheAndCache2DMissMemo() throws Exception {
        NormalNoise nTemp = NormalNoise.m_230504_(RandomSource.m_216335_(1001L), -7, 1.0, 1.0, 2.0, 1.0);
        NormalNoise nShift = NormalNoise.m_230504_(RandomSource.m_216335_(1002L), -3, 1.0, 1.0, 1.0);
        DensityFunction.NoiseHolder hTemp = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nTemp);
        DensityFunction.NoiseHolder hShift = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nShift);

        DensityFunction shiftA = makeVanillaShiftA(hShift);
        DensityFunction shiftB = makeVanillaShiftB(hShift);
        DensityFunction zero = DensityFunctions.m_208263_();
        DensityFunction noise2D = makeVanillaNoise(hTemp, 0.25D, 0.0D);
        DensityFunction noise3D = makeVanillaNoise(hTemp, 0.25D, 0.25D);
        DensityFunction shifted2D = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hTemp);
        DensityFunction shifted3D = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.25D, hTemp);
        DensityFunction yGrad = DensityFunctions.m_208266_(-64, 320, 1.5D, -1.5D);
        DensityFunction add2D = DensityFunctions.m_208293_(shifted2D, noise2D);
        DensityFunction add3D = DensityFunctions.m_208293_(shifted2D, yGrad);
        DensityFunction mapped2D = shifted2D.m_208234_();
        DensityFunction clamped2D = shifted2D.m_208220_(-1.0D, 1.0D);
        DensityFunction blended = new BlendedNoise(RandomSource.m_216335_(555L), 0.25D, 0.125D, 80.0D, 160.0D, 8.0D);

        // Verify strict mathematical isYIndependent classification
        require(BatchNoiseCompat.isYIndependent(zero), "Constant must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(shiftA), "ShiftA must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(shiftB), "ShiftB must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(noise2D), "Noise(yScale=0) must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(shifted2D), "ShiftedNoise(yScale=0, 2D shifts) must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(add2D), "Ap2(2D, 2D) must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(mapped2D), "Mapped(2D) must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(clamped2D), "Clamp(2D) must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(DensityFunctions.m_208360_()), "BlendAlpha must be Y-independent");
        require(BatchNoiseCompat.isYIndependent(DensityFunctions.m_208372_()), "BlendOffset must be Y-independent");

        require(!BatchNoiseCompat.isYIndependent(noise3D), "Noise(yScale!=0) must NOT be Y-independent");
        require(!BatchNoiseCompat.isYIndependent(shifted3D), "ShiftedNoise(yScale!=0) must NOT be Y-independent");
        require(!BatchNoiseCompat.isYIndependent(yGrad), "YClampedGradient must NOT be Y-independent");
        require(!BatchNoiseCompat.isYIndependent(add3D), "Ap2(2D, YClampedGradient) must NOT be Y-independent");
        require(!BatchNoiseCompat.isYIndependent(blended), "BlendedNoise must NOT be Y-independent");

        DensityFunction customYDependent = new DensityFunction.SimpleFunction() {
            @Override public double m_207386_(FunctionContext ctx) { return ctx.m_207114_() * 0.01D + ctx.m_207115_(); }
            @Override public double m_207402_() { return -1000.0D; }
            @Override public double m_207401_() { return 1000.0D; }
            @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
        };
        require(!BatchNoiseCompat.isYIndependent(customYDependent), "Custom unknown DensityFunction must NOT be Y-independent");

        // Y-dependent / custom fillers MUST receive Memo2D.BYPASS and NEVER cache across Y!
        BatchNoiseCompat.Memo2D bypass3D = BatchNoiseCompat.initMissMemo(noise3D);
        BatchNoiseCompat.Memo2D bypassCustom = BatchNoiseCompat.initMissMemo(customYDependent);
        require(bypass3D.isBypass() && bypassCustom.isBypass(), "3D / unknown fillers must receive BYPASS memo");
        double cy0 = bypassCustom.getOrCompute(customYDependent, new DensityFunction.SinglePointContext(12, 0, 20));
        double cy64 = bypassCustom.getOrCompute(customYDependent, new DensityFunction.SinglePointContext(12, 64, 20));
        require(Double.doubleToRawLongBits(cy0) == Double.doubleToRawLongBits(12.0D)
                        && Double.doubleToRawLongBits(cy64) == Double.doubleToRawLongBits(12.64D),
                "BYPASS memo must never return stale Y value");

        // Active 64-slot 2-way LRU Memo2D on proven 2D filler (CountingMarker wraps shifted2D so isYIndependent == true!)
        AtomicInteger computeCount = new AtomicInteger();
        DensityFunction counting2D = new DensityFunction() {
            @Override
            public double m_207386_(FunctionContext ctx) {
                computeCount.incrementAndGet();
                return shifted2D.m_207386_(ctx);
            }
            @Override public void m_207362_(double[] a, ContextProvider p) { shifted2D.m_207362_(a, p); }
            @Override public DensityFunction m_207456_(Visitor v) { return this; }
            @Override public double m_207402_() { return shifted2D.m_207402_(); }
            @Override public double m_207401_() { return shifted2D.m_207401_(); }
            @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
        };

        // 1. (0, 0) column queried across 48 Y-levels -> 1 compute, 47 hits, 0 ULP error!
        BatchNoiseCompat.Memo2D memo = BatchNoiseCompat.initMissMemo(shifted2D);
        require(!memo.isBypass(), "Proven 2D ShiftedNoise must produce active Memo2D");
        double expectedOrigin = shifted2D.m_207386_(new DensityFunction.SinglePointContext(0, 0, 0));
        for (int y = -64; y < 320; y += 8) {
            double v = memo.getOrCompute(counting2D, new DensityFunction.SinglePointContext(0, y, 0));
            require(Double.doubleToRawLongBits(v) == Double.doubleToRawLongBits(expectedOrigin),
                    "Memo2D (0, 0) bit mismatch at y=" + y);
        }
        require(computeCount.get() == 1, "Expected 1 compute for (0,0) across 48 Y-levels, got " + computeCount.get());

        // 2. EMPTY_KEY sentinel coordinate (blockX=0, blockZ=Integer.MIN_VALUE -> ChunkPos.asLong == Long.MIN_VALUE)
        long sentinelKey = ChunkPos.m_45589_(0, Integer.MIN_VALUE);
        require(sentinelKey == Long.MIN_VALUE, "Expected ChunkPos.asLong(0, MIN_VALUE) == Long.MIN_VALUE");
        double sentinelRef = shifted2D.m_207386_(new DensityFunction.SinglePointContext(0, 16, Integer.MIN_VALUE));
        double sentinelAct = memo.getOrCompute(counting2D, new DensityFunction.SinglePointContext(0, 16, Integer.MIN_VALUE));
        require(Double.doubleToRawLongBits(sentinelAct) == Double.doubleToRawLongBits(sentinelRef),
                "EMPTY_KEY sentinel coordinate must compute bit-exact fallback");
        // Ensure (0, 0) was NOT corrupted by EMPTY_KEY bypass
        int beforeRecheck = computeCount.get();
        double recheckOrigin = memo.getOrCompute(counting2D, new DensityFunction.SinglePointContext(0, 100, 0));
        require(Double.doubleToRawLongBits(recheckOrigin) == Double.doubleToRawLongBits(expectedOrigin)
                        && computeCount.get() == beforeRecheck,
                "EMPTY_KEY bypass must not corrupt cached (0, 0) entry");

        // 3. initMissMemoWithSeed (Cache2D 2nd-column promotion): alternating columns hit immediately with 0 recompute!
        long posA = ChunkPos.m_45589_(24, -40);
        long posB = ChunkPos.m_45589_(28, -40);
        double refA = shifted2D.m_207386_(new DensityFunction.SinglePointContext(24, 0, -40));
        double refB = shifted2D.m_207386_(new DensityFunction.SinglePointContext(28, 0, -40));
        BatchNoiseCompat.Memo2D seeded = BatchNoiseCompat.initMissMemoWithSeed(shifted2D, posA, refA);
        require(!seeded.isBypass(), "Seeded Memo2D must be active for 2D filler");
        computeCount.set(0);
        double gotB = seeded.getOrComputePos(counting2D, new DensityFunction.SinglePointContext(28, 12, -40), 28, -40, posB);
        require(Double.doubleToRawLongBits(gotB) == Double.doubleToRawLongBits(refB) && computeCount.get() == 1,
                "First lookup of column B must compute once");
        for (int round = 0; round < 32; round++) {
            double hitA = seeded.getOrComputePos(counting2D, new DensityFunction.SinglePointContext(24, round * 8, -40), 24, -40, posA);
            double hitB = seeded.getOrComputePos(counting2D, new DensityFunction.SinglePointContext(28, round * 8, -40), 28, -40, posB);
            require(Double.doubleToRawLongBits(hitA) == Double.doubleToRawLongBits(refA)
                            && Double.doubleToRawLongBits(hitB) == Double.doubleToRawLongBits(refB),
                    "Alternating Cache2D columns must stay 0-ULP bit-exact");
        }
        require(computeCount.get() == 1, "Alternating A/B lookups after seeding must cause 0 recomputations, got " + computeCount.get());

        // 4. Stress >64 distinct quart-aligned columns (200 columns x 8 Y-levels) -> eviction + re-insertion bit-exact!
        BatchNoiseCompat.Memo2D stressMemo = BatchNoiseCompat.initMissMemo(shifted2D);
        for (int c = 0; c < 200; c++) {
            int bx = (c - 100) * 4;
            int bz = ((c * 7) % 53 - 26) * 4;
            double ref = shifted2D.m_207386_(new DensityFunction.SinglePointContext(bx, 0, bz));
            for (int y = -32; y < 32; y += 8) {
                double got = stressMemo.getOrCompute(shifted2D, new DensityFunction.SinglePointContext(bx, y, bz));
                require(Double.doubleToRawLongBits(got) == Double.doubleToRawLongBits(ref),
                        "Memo2D eviction parity mismatch at col=" + c + " y=" + y);
            }
        }

        // 5. Real wall-time speedup on simulated preliminarySurfaceLevel / Spline out-of-grid miss loop
        BatchNoiseCompat.Memo2D benchMemo = BatchNoiseCompat.initMissMemo(shifted2D);
        DensityFunction.SinglePointContext[] colPts = new DensityFunction.SinglePointContext[8 * 49];
        int pIdx = 0;
        for (int col = 0; col < 8; col++) {
            int bx = (col - 4) * 4;
            int bz = (col * 3 - 8) * 4;
            for (int yi = 0; yi < 49; yi++) {
                colPts[pIdx++] = new DensityFunction.SinglePointContext(bx, -64 + yi * 8, bz);
            }
        }
        double sink = 0.0;
        for (int w = 0; w < 20; w++) {
            for (var pt : colPts) {
                sink += shifted2D.m_207386_(pt);
                sink += benchMemo.getOrCompute(shifted2D, pt);
            }
        }
        int iters = 150;
        long t0 = System.nanoTime();
        for (int it = 0; it < iters; it++) {
            for (var pt : colPts) {
                sink += shifted2D.m_207386_(pt);
            }
        }
        long rawNs = System.nanoTime() - t0;
        long t1 = System.nanoTime();
        for (int it = 0; it < iters; it++) {
            BatchNoiseCompat.Memo2D perChunk = BatchNoiseCompat.initMissMemo(shifted2D);
            for (var pt : colPts) {
                sink += perChunk.getOrCompute(shifted2D, pt);
            }
        }
        long memoNs = System.nanoTime() - t1;
        double speedup = (double) rawNs / (double) Math.max(1L, memoNs);
        System.out.printf("FlatCache/Cache2D Memo2D bench (8 cols x 49 Y, x%d): raw=%.1f us/chunk, memo=%.1f us/chunk, speedup=%.1fx (sink=%.2f)%n",
                iters, rawNs / (iters * 1000.0), memoNs / (iters * 1000.0), speedup, sink);
        if (Boolean.getBoolean("stannum.strictBench")) {
            require(speedup >= 5.0D, "Expected Memo2D speedup >= 5.0x, got " + speedup);
        }
    }

    private static void verifyFastBiomeBatchParityAndSpeedup(boolean expectNative) throws Exception {
        NormalNoise nTemp = NormalNoise.m_230504_(RandomSource.m_216335_(2001L), -10, 1.5, 0.0, 1.0, 0.0, 0.0, 0.0);
        NormalNoise nHumid = NormalNoise.m_230504_(RandomSource.m_216335_(2002L), -8, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0);
        NormalNoise nCont = NormalNoise.m_230504_(RandomSource.m_216335_(2003L), -9, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0);
        NormalNoise nEros = NormalNoise.m_230504_(RandomSource.m_216335_(2004L), -9, 1.0, 1.0, 0.0, 1.0, 1.0);
        NormalNoise nWeird = NormalNoise.m_230504_(RandomSource.m_216335_(2005L), -7, 1.0, 2.0, 1.0, 0.0, 0.0, 0.0);
        NormalNoise nShift = NormalNoise.m_230504_(RandomSource.m_216335_(2006L), -3, 1.0, 1.0, 1.0);

        DensityFunction.NoiseHolder hTemp = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nTemp);
        DensityFunction.NoiseHolder hHumid = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nHumid);
        DensityFunction.NoiseHolder hCont = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nCont);
        DensityFunction.NoiseHolder hEros = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nEros);
        DensityFunction.NoiseHolder hWeird = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nWeird);
        DensityFunction.NoiseHolder hShift = new DensityFunction.NoiseHolder(Holder.m_205709_(null), nShift);

        DensityFunction shiftA = makeVanillaShiftA(hShift);
        DensityFunction shiftB = makeVanillaShiftB(hShift);
        DensityFunction zero = DensityFunctions.m_208263_();

        DensityFunction tempDf = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hTemp);
        DensityFunction humidDf = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hHumid);
        DensityFunction contDf = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hCont);
        DensityFunction erosDf = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hEros);
        DensityFunction weirdDf = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hWeird);

        // Overworld-style depth = Add(YClampedGradient(-64, 320, 1.5, -1.5), OffsetSpline(cont, eros))
        DensityFunctions.Spline.Coordinate cCont = new DensityFunctions.Spline.Coordinate(Holder.m_205709_(contDf));
        DensityFunctions.Spline.Coordinate cEros = new DensityFunctions.Spline.Coordinate(Holder.m_205709_(erosDf));
        CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> innerEros =
                CubicSpline.m_184252_(cEros)
                        .m_184298_(-0.7f, 0.35f, 0.0f)
                        .m_184298_(0.0f, 0.05f, -0.1f)
                        .m_184298_(0.7f, -0.25f, 0.0f)
                        .m_184297_();
        CubicSpline<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> offsetCubic =
                CubicSpline.m_184252_(cCont)
                        .m_184298_(-0.8f, -0.55f, 0.0f)
                        .m_216117_(0.0f, innerEros)
                        .m_184298_(0.8f, 0.45f, 0.0f)
                        .m_184297_();
        DensityFunction offsetSpline = DensityFunctions.m_224020_(offsetCubic);
        DensityFunction yGrad = DensityFunctions.m_208266_(-64, 320, 1.5D, -1.5D);
        DensityFunction depthDf = DensityFunctions.m_208293_(yGrad, offsetSpline);

        Climate.Sampler overworldSampler = new Climate.Sampler(
                tempDf, humidDf, contDf, erosDf, depthDf, weirdDf, List.of());

        // 1. Multi-chunk 100% bit-exact parity across 4 chunks (4 x 96 x 4 = 1,536 quart pts/chunk = 6,144 pts!)
        int[][] chunkCoords = {{0, 0}, {-3, 5}, {17, -23}, {-100, -42}};
        int minQuartY = -64 >> 2; // -16
        int ny = 24 * 4; // 96 quart Y levels (Overworld -64..320)
        for (int[] cc : chunkCoords) {
            int minQX = cc[0] * 4;
            int minQZ = cc[1] * 4;
            Climate.Sampler precomputed = FastBiomeBatchCompat.buildPrecomputedSampler(
                    overworldSampler, minQX, minQuartY, minQZ, ny);
            require(precomputed != null, "buildPrecomputedSampler must succeed for Overworld sampler");

            for (int dx = 0; dx < 4; dx++) {
                int qx = minQX + dx;
                for (int dy = 0; dy < ny; dy++) {
                    int qy = minQuartY + dy;
                    for (int dz = 0; dz < 4; dz++) {
                        int qz = minQZ + dz;
                        // Test exact Climate.Sampler.sample(qx, qy, qz) (used by Alex's Caves & vanilla)
                        Climate.TargetPoint refPt = overworldSampler.m_183445_(qx, qy, qz);
                        Climate.TargetPoint actPt = precomputed.m_183445_(qx, qy, qz);
                        require(refPt.equals(actPt),
                                "Climate.TargetPoint mismatch at chunk=(" + cc[0] + "," + cc[1]
                                        + ") q=(" + qx + "," + qy + "," + qz + "): ref=" + refPt + " act=" + actPt);
                    }
                }
            }

            // Out-of-chunk & non-quart-aligned coordinates MUST fall back transparently with 0 ULP error!
            int[][] oobPts = {
                    {QuartPos.m_175402_(minQX - 1), QuartPos.m_175402_(minQuartY), QuartPos.m_175402_(minQZ)},
                    {QuartPos.m_175402_(minQX + 4), QuartPos.m_175402_(minQuartY + 10), QuartPos.m_175402_(minQZ + 2)},
                    {QuartPos.m_175402_(minQX) + 1, QuartPos.m_175402_(minQuartY + 5) + 2, QuartPos.m_175402_(minQZ) + 3},
                    {QuartPos.m_175402_(minQX), QuartPos.m_175402_(minQuartY - 2), QuartPos.m_175402_(minQZ)},
                    {QuartPos.m_175402_(minQX), QuartPos.m_175402_(minQuartY + ny), QuartPos.m_175402_(minQZ)}
            };
            for (int[] p : oobPts) {
                var ctx = new DensityFunction.SinglePointContext(p[0], p[1], p[2]);
                require(Double.doubleToRawLongBits(precomputed.f_207845_().m_207386_(ctx))
                                == Double.doubleToRawLongBits(overworldSampler.f_207845_().m_207386_(ctx)),
                        "Out-of-chunk 2D fallback mismatch");
                require(Double.doubleToRawLongBits(precomputed.f_207849_().m_207386_(ctx))
                                == Double.doubleToRawLongBits(overworldSampler.f_207849_().m_207386_(ctx)),
                        "Out-of-chunk 3D fallback mismatch");
            }
        }

        // 2. Modded 3D dimension parity (3D temperature yScale=0.25 + custom Y-dependent humidity)
        DensityFunction temp3D = makeVanillaShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.25D, hTemp);
        DensityFunction customHumid3D = new DensityFunction.SimpleFunction() {
            @Override
            public double m_207386_(FunctionContext ctx) {
                return Math.sin(ctx.m_207115_() * 0.05D + ctx.m_207114_() * 0.1D - ctx.m_207113_() * 0.05D);
            }
            @Override public double m_207402_() { return -1.0D; }
            @Override public double m_207401_() { return 1.0D; }
            @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
        };
        Climate.Sampler modded3DSampler = new Climate.Sampler(
                temp3D, customHumid3D, contDf, erosDf, depthDf, weirdDf, List.of());
        Climate.Sampler pre3D = FastBiomeBatchCompat.buildPrecomputedSampler(modded3DSampler, 12, -8, -20, 24);
        require(pre3D != null, "buildPrecomputedSampler must succeed for modded 3D sampler");
        for (int dx = 0; dx < 4; dx++) {
            for (int dy = 0; dy < 24; dy++) {
                for (int dz = 0; dz < 4; dz++) {
                    Climate.TargetPoint refPt = modded3DSampler.m_183445_(12 + dx, -8 + dy, -20 + dz);
                    Climate.TargetPoint actPt = pre3D.m_183445_(12 + dx, -8 + dy, -20 + dz);
                    require(refPt.equals(actPt), "Modded 3D biome TargetPoint mismatch at (" + dx + "," + dy + "," + dz + ")");
                }
            }
        }

        // 3. Native ABI 8 AVX2 Quart3DGridContextProvider verification (both 2D collapse & full 3D grid!)
        if (expectNative) {
            BatchNoiseCompat.Quart3DGridContextProvider q3d = new BatchNoiseCompat.Quart3DGridContextProvider();
            q3d.reset(16, -64, -32, 4, 4, 96, 4);
            int total = 4 * 96 * 4;
            NativeNoiseBatch.resetBatchCounters();

            // 3A. ShiftedNoise 2D collapse on 1,536-pt 3D grid -> 16 AVX2 points + broadcast!
            double[] act2DShift = new double[total];
            require(BatchNoiseCompat.tryFillShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.0D, hTemp, act2DShift, q3d),
                    "tryFillShiftedNoise 2D collapse on Quart3D failed");
            double maxErr2D = 0.0;
            for (int i = 0; i < total; i++) {
                double ref = tempDf.m_207386_(q3d.m_207263_(i));
                maxErr2D = Math.max(maxErr2D, Math.abs(act2DShift[i] - ref));
            }
            require(maxErr2D <= NOISE_EPS, "Quart3D ShiftedNoise 2D collapse maxErr=" + maxErr2D);

            // 3B. ShiftedNoise 3D (yScale=0.25) on 1,536-pt 3D grid -> 1 AVX2 call!
            double[] act3DShift = new double[total];
            require(BatchNoiseCompat.tryFillShiftedNoise(shiftA, zero, shiftB, 0.25D, 0.25D, hTemp, act3DShift, q3d),
                    "tryFillShiftedNoise 3D on Quart3D failed");
            double maxErr3D = 0.0;
            for (int i = 0; i < total; i++) {
                double ref = temp3D.m_207386_(q3d.m_207263_(i));
                maxErr3D = Math.max(maxErr3D, Math.abs(act3DShift[i] - ref));
            }
            require(maxErr3D <= NOISE_EPS, "Quart3D ShiftedNoise 3D maxErr=" + maxErr3D);

            // 3C. Noise 2D collapse & 3D evalGrid, ShiftA/ShiftB 2D collapse, Spline 2D collapse on Quart3D!
            double[] actNoise2D = new double[total];
            require(BatchNoiseCompat.tryFillNoise(hHumid, 0.25D, 0.0D, actNoise2D, q3d),
                    "tryFillNoise 2D collapse on Quart3D failed");
            double[] actNoise3D = new double[total];
            require(BatchNoiseCompat.tryFillNoise(hHumid, 0.25D, 0.25D, actNoise3D, q3d),
                    "tryFillNoise 3D evalGrid on Quart3D failed");
            double[] actShiftA = new double[total];
            require(BatchNoiseCompat.tryFillShiftA(hShift, actShiftA, q3d), "tryFillShiftA on Quart3D failed");
            double[] actShiftB = new double[total];
            require(BatchNoiseCompat.tryFillShiftB(hShift, actShiftB, q3d), "tryFillShiftB on Quart3D failed");
            double[] actSpline = new double[total];
            require(BatchNoiseCompat.tryFillSpline((DensityFunctions.Spline) offsetSpline, actSpline, q3d),
                    "tryFillSpline 2D collapse on Quart3D failed");

            for (int i = 0; i < total; i++) {
                var ctx = q3d.m_207263_(i);
                require(Math.abs(actNoise2D[i] - hHumid.m_224006_(ctx.m_207115_() * 0.25D, 0.0D, ctx.m_207113_() * 0.25D)) <= NOISE_EPS,
                        "Quart3D Noise 2D mismatch at i=" + i);
                require(Math.abs(actNoise3D[i] - hHumid.m_224006_(ctx.m_207115_() * 0.25D, ctx.m_207114_() * 0.25D, ctx.m_207113_() * 0.25D)) <= NOISE_EPS,
                        "Quart3D Noise 3D mismatch at i=" + i);
                require(Math.abs(actShiftA[i] - shiftA.m_207386_(ctx)) <= NOISE_EPS,
                        "Quart3D ShiftA mismatch at i=" + i);
                require(Math.abs(actShiftB[i] - shiftB.m_207386_(ctx)) <= NOISE_EPS,
                        "Quart3D ShiftB mismatch at i=" + i);
                require(Math.abs(actSpline[i] - offsetSpline.m_207386_(ctx)) <= NOISE_EPS,
                        "Quart3D Spline 2D collapse mismatch at i=" + i);
            }
            long normalCalls = NativeNoiseBatch.getNormalBatchCalls();
            require(normalCalls >= 6L, "Expected >= 6 NormalNoiseHandle AVX2 batch calls on Quart3D, got " + normalCalls);

            // 4. Whole-chunk biome sampling wall-time speedup benchmark (24 sections = 1,536 points/chunk!)
            long sink = 0L;
            for (int w = 0; w < 6; w++) {
                Climate.Sampler pre = FastBiomeBatchCompat.buildPrecomputedSampler(overworldSampler, w * 4, -16, 0, 96);
                for (int dx = 0; dx < 4; dx++) {
                    for (int dy = 0; dy < 96; dy++) {
                        for (int dz = 0; dz < 4; dz++) {
                            sink += overworldSampler.m_183445_(w * 4 + dx, -16 + dy, dz).f_187003_();
                            sink += pre.m_183445_(w * 4 + dx, -16 + dy, dz).f_187003_();
                        }
                    }
                }
            }
            int chunks = 12;
            long t0 = System.nanoTime();
            for (int c = 0; c < chunks; c++) {
                int qx0 = c * 4;
                for (int dx = 0; dx < 4; dx++) {
                    for (int dy = 0; dy < 96; dy++) {
                        for (int dz = 0; dz < 4; dz++) {
                            Climate.TargetPoint tp = overworldSampler.m_183445_(qx0 + dx, -16 + dy, dz);
                            sink += tp.f_187003_() ^ tp.f_187004_() ^ tp.f_187007_();
                        }
                    }
                }
            }
            long scalarNs = System.nanoTime() - t0;

            long t1 = System.nanoTime();
            for (int c = 0; c < chunks; c++) {
                int qx0 = c * 4;
                Climate.Sampler pre = FastBiomeBatchCompat.buildPrecomputedSampler(overworldSampler, qx0, -16, 0, 96);
                for (int dx = 0; dx < 4; dx++) {
                    for (int dy = 0; dy < 96; dy++) {
                        for (int dz = 0; dz < 4; dz++) {
                            Climate.TargetPoint tp = pre.m_183445_(qx0 + dx, -16 + dy, dz);
                            sink += tp.f_187003_() ^ tp.f_187004_() ^ tp.f_187007_();
                        }
                    }
                }
            }
            long batchNs = System.nanoTime() - t1;
            double speedup = (double) scalarNs / (double) Math.max(1L, batchNs);
            System.out.printf("FastBiomeBatch Overworld chunk bench (24 sections = 1536 pts x %d chunks): "
                            + "scalar=%.2f ms/chunk, batch=%.2f ms/chunk, speedup=%.1fx (normalCalls=%d, sink=%d)%n",
                    chunks, scalarNs / (chunks * 1e6), batchNs / (chunks * 1e6), speedup, normalCalls, sink);
            if (Boolean.getBoolean("stannum.strictBench")) {
                require(speedup >= 5.0D, "Expected FastBiomeBatch whole-chunk speedup >= 5.0x, got " + speedup);
            }
        }
    }

    private static DensityFunction makeVanillaShiftA(DensityFunction.NoiseHolder holder) throws Exception {
        Class<?> cls = Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$ShiftA");
        Constructor<?> ctor = cls.getDeclaredConstructor(DensityFunction.NoiseHolder.class);
        ctor.setAccessible(true);
        return (DensityFunction) ctor.newInstance(holder);
    }

    private static DensityFunction makeVanillaShiftB(DensityFunction.NoiseHolder holder) throws Exception {
        Class<?> cls = Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$ShiftB");
        Constructor<?> ctor = cls.getDeclaredConstructor(DensityFunction.NoiseHolder.class);
        ctor.setAccessible(true);
        return (DensityFunction) ctor.newInstance(holder);
    }

    private static DensityFunction makeVanillaNoise(DensityFunction.NoiseHolder holder,
                                                    double xzScale, double yScale) throws Exception {
        Class<?> cls = Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$Noise");
        Constructor<?> ctor = cls.getDeclaredConstructor(
                DensityFunction.NoiseHolder.class, double.class, double.class);
        ctor.setAccessible(true);
        return (DensityFunction) ctor.newInstance(holder, xzScale, yScale);
    }

    private static DensityFunction makeVanillaShiftedNoise(DensityFunction sx, DensityFunction sy, DensityFunction sz,
                                                           double xzScale, double yScale,
                                                           DensityFunction.NoiseHolder holder) throws Exception {
        Class<?> cls = Class.forName("net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise");
        Constructor<?> ctor = cls.getDeclaredConstructor(
                DensityFunction.class, DensityFunction.class, DensityFunction.class,
                double.class, double.class, DensityFunction.NoiseHolder.class);
        ctor.setAccessible(true);
        return (DensityFunction) ctor.newInstance(sx, sy, sz, xzScale, yScale, holder);
    }

    // ============================= 4. XHFP DEFERRED TERRAIN FINALIZER =============================

    private static void verifyXhfpJavaFallbackAndParity(boolean expectNative) {
        int quadCount = 37; // 4 full AVX2 8-quad waves + 5 tail quads
        int totalVerts = quadCount * 4;
        int bytes = totalVerts * 40;

        ByteBuffer refBuf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer javaBuf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer nativeBuf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);

        Random rng = new Random(0xBEEF_4040L);
        boolean[] flips = new boolean[quadCount];
        int[] sentinelMidUv = new int[quadCount];
        for (int q = 0; q < quadCount; q++) {
            flips[q] = (q % 3 == 1);
            sentinelMidUv[q] = 0x1357_0000 | (q * 17 + 3);
            long baseOff = q * 160L;

            // Construct non-degenerate quad in [0..16] with valid UVs
            float cx = 1.0f + rng.nextFloat() * 12.0f;
            float cy = 1.0f + rng.nextFloat() * 12.0f;
            float cz = 1.0f + rng.nextFloat() * 12.0f;
            float ax = 0.5f + rng.nextFloat() * 1.5f;
            float ay = rng.nextFloat() * 0.4f;
            float az = rng.nextFloat() * 0.4f;
            float bx = rng.nextFloat() * 0.4f;
            float by = 0.5f + rng.nextFloat() * 1.5f;
            float bz = 0.2f + rng.nextFloat() * 0.6f;

            float[][] pos = {
                    {cx, cy, cz},
                    {cx + ax, cy + ay, cz + az},
                    {cx + ax + bx, cy + ay + by, cz + az + bz},
                    {cx + bx, cy + by, cz + bz}
            };
            float u0 = 0.05f + rng.nextFloat() * 0.4f;
            float v0 = 0.05f + rng.nextFloat() * 0.4f;
            float du = 0.05f + rng.nextFloat() * 0.2f;
            float dv = 0.05f + rng.nextFloat() * 0.2f;
            float[][] uv = {
                    {u0, v0},
                    {u0 + du, v0},
                    {u0 + du, v0 + dv},
                    {u0, v0 + dv}
            };

            for (ByteBuffer b : new ByteBuffer[] {refBuf, javaBuf, nativeBuf}) {
                long addr = MemoryUtil.memAddress(b) + baseOff;
                for (int v = 0; v < 4; v++) {
                    long vp = addr + v * 40L;
                    MemoryUtil.memPutShort(vp, encodeXhfpPos(pos[v][0]));
                    MemoryUtil.memPutShort(vp + 2L, encodeXhfpPos(pos[v][1]));
                    MemoryUtil.memPutShort(vp + 4L, encodeXhfpPos(pos[v][2]));
                    MemoryUtil.memPutShort(vp + 12L, encodeXhfpUv(uv[v][0]));
                    MemoryUtil.memPutShort(vp + 14L, encodeXhfpUv(uv[v][1]));
                    MemoryUtil.memPutInt(vp + 20L, sentinelMidUv[q]);
                    MemoryUtil.memPutInt(vp + 24L, 0xDEAD_BEEF);
                    MemoryUtil.memPutInt(vp + 28L, 0);
                }
                MemoryUtil.memPutInt(addr + 120L + 28L, flips[q] ? 1 : 0);
            }

            // Reference: Oculus REAL NormalHelper on decoded u16 coordinates
            long refAddr = MemoryUtil.memAddress(refBuf) + baseOff;
            SimpleQuadView qv = new SimpleQuadView(refAddr);
            Vector3f nrm = new Vector3f();
            if (flips[q]) {
                NormalHelper.computeFaceNormalFlipped(nrm, qv);
            } else {
                NormalHelper.computeFaceNormal(nrm, qv);
            }
            int packedNormal = NormI8.pack(nrm.x, nrm.y, nrm.z);
            int packedTangent = NormalHelper.computeTangent(nrm.x, nrm.y, nrm.z, qv);
            for (int v = 0; v < 4; v++) {
                MemoryUtil.memPutInt(refAddr + v * 40L + 24L, packedTangent);
                MemoryUtil.memPutInt(refAddr + v * 40L + 28L, packedNormal);
            }
        }

        // Java fallback finalizer
        XhfpTerrainBatchCompat.finalizeJavaFallback(MemoryUtil.memAddress(javaBuf), bytes, 0, quadCount);
        assertXhfpBuffersEqual("Oculus NormalHelper vs XhfpJavaFallback", refBuf, javaBuf, quadCount, sentinelMidUv);

        // Incremental flushOnSlice (watermarked 0 -> 20 -> 20(noop) -> 148)
        FakeDeferredEncoder encoder = new FakeDeferredEncoder();
        XhfpTerrainBatchCompat.onStart(encoder, 40);
        require(encoder.defer == expectNative, "onStart defer flag mismatch (expected=" + expectNative + ")");

        if (expectNative) {
            int wm = XhfpTerrainBatchCompat.flushOnSlice(encoder, nativeBuf, 40, 0, 20);
            require(wm == 20, "First incremental flushOnSlice watermark must be 20, got " + wm);
            int wmNoop = XhfpTerrainBatchCompat.flushOnSlice(encoder, nativeBuf, 40, wm, 20);
            require(wmNoop == 20, "Idempotent flushOnSlice watermark must remain 20, got " + wmNoop);
            int wmFinal = XhfpTerrainBatchCompat.flushOnSlice(encoder, nativeBuf, 40, wmNoop, totalVerts);
            require(wmFinal == totalVerts, "Final flushOnSlice watermark must be " + totalVerts + ", got " + wmFinal);
            assertXhfpBuffersEqual("Oculus NormalHelper vs Native XHFP", refBuf, nativeBuf, quadCount, sentinelMidUv);
        }

        // Non-deferred encoder must leave buffer untouched
        FakeDeferredEncoder disabledEncoder = new FakeDeferredEncoder();
        disabledEncoder.defer = false;
        ByteBuffer untouched = ByteBuffer.allocateDirect(160).order(ByteOrder.LITTLE_ENDIAN);
        MemoryUtil.memPutInt(MemoryUtil.memAddress(untouched) + 28L, 0x12345678);
        int ret = XhfpTerrainBatchCompat.flushOnSlice(disabledEncoder, untouched, 40, 0, 4);
        require(ret == 4 && MemoryUtil.memGetInt(MemoryUtil.memAddress(untouched) + 28L) == 0x12345678,
                "Non-deferred encoder must not touch buffer");
    }

    // ============================= 5. ZERO-COPY DIRECT QUAD SORT =============================

    private static void verifyDirectQuadSortParity() {
        int quadCount = 300;
        Random rng = new Random(0x5077_CAFE_1234L);
        float[] centers = new float[quadCount * 3];
        for (int i = 0; i < quadCount; i++) {
            // Include intentional ties every 15 quads to test stability!
            if (i > 0 && i % 15 == 0) {
                centers[i * 3] = centers[(i - 1) * 3];
                centers[i * 3 + 1] = centers[(i - 1) * 3 + 1];
                centers[i * 3 + 2] = centers[(i - 1) * 3 + 2];
            } else {
                centers[i * 3] = rng.nextFloat() * 32.0f - 16.0f;
                centers[i * 3 + 1] = rng.nextFloat() * 32.0f - 16.0f;
                centers[i * 3 + 2] = rng.nextFloat() * 32.0f - 16.0f;
            }
        }
        TranslucentQuadAnalyzer.SortState dynamicState = new TranslucentQuadAnalyzer.SortState(
                TranslucentQuadAnalyzer.Level.DYNAMIC, centers, null, null);
        float camX = 3.25f, camY = -4.5f, camZ = 7.75f;
        int requiredBytes = ChunkBufferSorter.getIndexBufferSize(quadCount);

        NativeBuffer refBuf = new NativeBuffer(requiredBytes);
        NativeBuffer actBuf = new NativeBuffer(requiredBytes);
        NativeBuffer oversizedBuf = new NativeBuffer(requiredBytes + 256);
        try {
            ChunkBufferSorter.sort(refBuf, dynamicState, camX, camY, camZ);
            require(DirectQuadSortCompat.trySortChunkBuffer(actBuf, dynamicState, camX, camY, camZ),
                    "trySortChunkBuffer must succeed on DYNAMIC 300 quads");
            require(DirectQuadSortCompat.trySortChunkBuffer(oversizedBuf, dynamicState, camX, camY, camZ),
                    "trySortChunkBuffer must succeed on oversized pooled NativeBuffer");

            ByteBuffer rbb = refBuf.getDirectBuffer();
            ByteBuffer abb = actBuf.getDirectBuffer();
            ByteBuffer obb = oversizedBuf.getDirectBuffer();
            int ints = quadCount * 6;
            for (int i = 0; i < ints; i++) {
                int exp = rbb.getInt(i * 4);
                int act = abb.getInt(i * 4);
                int ovs = obb.getInt(i * 4);
                require(exp == act, "DirectQuadSort mismatch at index " + i + ": exp=" + exp + " act=" + act);
                require(exp == ovs, "DirectQuadSort oversized mismatch at index " + i + ": exp=" + exp + " act=" + ovs);
            }

            // Fallback checks: STATIC, NONE, < 64 quads, buffer too small
            TranslucentQuadAnalyzer.SortState staticState = new TranslucentQuadAnalyzer.SortState(
                    TranslucentQuadAnalyzer.Level.STATIC, centers, new BitSet(), new Vector3f(0, 1, 0));
            require(!DirectQuadSortCompat.trySortChunkBuffer(actBuf, staticState, camX, camY, camZ),
                    "Level.STATIC must fall back to Embeddium");
            TranslucentQuadAnalyzer.SortState smallState = new TranslucentQuadAnalyzer.SortState(
                    TranslucentQuadAnalyzer.Level.DYNAMIC, Arrays.copyOf(centers, 32 * 3), null, null);
            require(!DirectQuadSortCompat.trySortChunkBuffer(actBuf, smallState, camX, camY, camZ),
                    "<64 quads must fall back to Embeddium");
            NativeBuffer tinyBuf = new NativeBuffer(128);
            try {
                require(!DirectQuadSortCompat.trySortChunkBuffer(tinyBuf, dynamicState, camX, camY, camZ),
                        "Undersized NativeBuffer must fall back to Embeddium");
            } finally {
                tinyBuf.free();
            }

            // Also verify trySortVertexBufferDirect (both u32 and u16)
            int stride = 28;
            ByteBuffer vbuf = ByteBuffer.allocateDirect(quadCount * 4 * stride).order(ByteOrder.LITTLE_ENDIAN);
            for (int q = 0; q < quadCount; q++) {
                float cx = centers[q * 3], cy = centers[q * 3 + 1], cz = centers[q * 3 + 2];
                long qaddr = MemoryUtil.memAddress(vbuf) + (long) q * 4L * stride;
                // Symmetric offsets around (cx, cy, cz) so vertex centroid == (cx, cy, cz) exactly
                float[][] offs = {{-0.5f, -0.5f, 0f}, {0.5f, -0.5f, 0f}, {0.5f, 0.5f, 0f}, {-0.5f, 0.5f, 0f}};
                for (int v = 0; v < 4; v++) {
                    long vp = qaddr + (long) v * stride;
                    MemoryUtil.memPutFloat(vp, cx + offs[v][0]);
                    MemoryUtil.memPutFloat(vp + 4L, cy + offs[v][1]);
                    MemoryUtil.memPutFloat(vp + 8L, cz + offs[v][2]);
                }
            }
            ByteBuffer idxU32 = ByteBuffer.allocateDirect(quadCount * 6 * 4).order(ByteOrder.LITTLE_ENDIAN);
            ByteBuffer idxU16 = ByteBuffer.allocateDirect(quadCount * 6 * 2).order(ByteOrder.LITTLE_ENDIAN);
            require(DirectQuadSortCompat.trySortVertexBufferDirect(
                    vbuf, 0, stride, quadCount, camX, camY, camZ,
                    NativeTerrain.SORT_MODE_DISTANCE_SQ, idxU32, 0, true), "trySortVertexBufferDirect u32 failed");
            require(DirectQuadSortCompat.trySortVertexBufferDirect(
                    vbuf, 0, stride, quadCount, camX, camY, camZ,
                    NativeTerrain.SORT_MODE_DISTANCE_SQ, idxU16, 0, false), "trySortVertexBufferDirect u16 failed");
            for (int i = 0; i < ints; i++) {
                int exp = rbb.getInt(i * 4);
                require(idxU32.getInt(i * 4) == exp, "trySortVertexBufferDirect u32 mismatch at " + i);
                require((idxU16.getShort(i * 2) & 0xFFFF) == exp, "trySortVertexBufferDirect u16 mismatch at " + i);
            }
        } finally {
            refBuf.free();
            actBuf.free();
            oversizedBuf.free();
        }
    }

    private static void verifyDirectSortUnavailableFallback() {
        float[] centers = new float[128 * 3];
        TranslucentQuadAnalyzer.SortState state = new TranslucentQuadAnalyzer.SortState(
                TranslucentQuadAnalyzer.Level.DYNAMIC, centers, null, null);
        NativeBuffer buf = new NativeBuffer(ChunkBufferSorter.getIndexBufferSize(128));
        try {
            require(!DirectQuadSortCompat.trySortChunkBuffer(buf, state, 0f, 0f, 0f),
                    "DirectQuadSortCompat must return false when native is unavailable");
        } finally {
            buf.free();
        }
    }

    // ============================= 6. KILL-SWITCH VERIFICATION =============================

    private static void verifyKillSwitches() {
        require(!PackedTacZGeometry.NATIVE_ARENA_ENABLED, "stannum.taczNativeArena=false must disable flag");
        require(!PackedCitadelGeometry.NATIVE_ARENA_ENABLED, "stannum.citadelNativeArena=false must disable flag");
        require(!PackedLlibraryGeometry.ENABLED, "stannum.llibraryFastBoxes=false must disable flag");
        require(!PackedLlibraryGeometry.NATIVE_ARENA_ENABLED, "stannum.llibraryNativeArena=false must disable flag");
        require(!PackedGeckoLibGeometry.ENABLED, "stannum.geckolibNativeArena=false must disable flag");
        require(!PackedMaidBedrockGeometry.ENABLED, "stannum.maidNativeArena=false must disable flag");
        require(!BatchNoiseCompat.ENABLED, "stannum.batchNoise=false must disable flag");
        require(!BatchNoiseCompat.FLAT_CACHE_ENABLED, "stannum.batchNoiseFlatCache=false must disable flag");
        require(!BatchNoiseCompat.FLAT_CACHE_MISS_MEMO_ENABLED, "stannum.flatCacheMissMemo=false must disable flag");
        require(!BatchNoiseCompat.COMPOSITE_ENABLED, "stannum.batchNoiseComposite=false must disable flag");
        require(!FastBiomeBatchCompat.ENABLED, "stannum.fastBiomeBatchNoise=false must disable flag");
        require(!XhfpTerrainBatchCompat.ENABLED, "stannum.xhfpDeferredBatch=false must disable flag");
        require(!DirectQuadSortCompat.ENABLED, "stannum.directQuadSort=false must disable flag");

        require(PackedLlibraryGeometry.packBox(0, 0, 0, 0, 0, 4, 4, 4, 0, 0, 0, false, 64, 64) == null,
                "Disabled llibraryFastBoxes must return null from packBox");
        GeoBone bone = new GeoBone(null, "ks", false, null, false, false);
        bone.getCubes().add(makeGeoCube(0f, 0f, 0f, 0.5f, 0.5f, 0.5f,
                Vec3.f_82478_, Vec3.f_82478_, new Vec3(8, 8, 8), false, false));
        require(!PackedGeckoLibGeometry.renderCubesOfBone(
                new StandardTestGeoRenderer(), new PoseStack(), bone, nullConsumer(), 240, 10, 1f, 1f, 1f, 1f),
                "Disabled geckolibNativeArena must return false");
        BedrockPart maidPart = new BedrockPart();
        maidPart.cubes.add(new BedrockCubeBox(0f, 0f, 0f, 0f, 0f, 4f, 4f, 4f, 0f, false, 64f, 64f));
        require(!PackedMaidBedrockGeometry.compilePart(
                maidPart, new PoseStack().m_85850_(), nullConsumer(), 240, 10, 1f, 1f, 1f, 1f),
                "Disabled maidNativeArena must return false");
        require(!XhfpTerrainBatchCompat.isAvailable(), "Disabled xhfpDeferredBatch must be unavailable");
        require(!DirectQuadSortCompat.isAvailable(), "Disabled directQuadSort must be unavailable");

        FakeDeferredEncoder enc = new FakeDeferredEncoder();
        XhfpTerrainBatchCompat.onStart(enc, 40);
        require(!enc.defer, "Disabled xhfpDeferredBatch must set defer=false");

        RandomSource rnd = RandomSource.m_216335_(99L);
        BlendedNoise blended = new BlendedNoise(rnd, 0.25D, 0.125D, 80.0D, 160.0D, 8.0D);
        require(!BatchNoiseCompat.tryFillBlended(blended, new double[16], new FakeGeneralProvider(16, 1L)),
                "Disabled batchNoise must return false");

        DensityFunction zero = DensityFunctions.m_208263_();
        require(BatchNoiseCompat.initMissMemo(zero).isBypass(),
                "Disabled flatCacheMissMemo must return Memo2D.BYPASS from initMissMemo");
        require(BatchNoiseCompat.initMissMemoWithSeed(zero, 0L, 1.0D).isBypass(),
                "Disabled flatCacheMissMemo must return Memo2D.BYPASS from initMissMemoWithSeed");
        Climate.Sampler dummySampler = new Climate.Sampler(zero, zero, zero, zero, zero, zero, List.of());
        require(FastBiomeBatchCompat.buildPrecomputedSampler(dummySampler, 0, -16, 0, 16) == null,
                "Disabled fastBiomeBatchNoise must return null from buildPrecomputedSampler");
    }

    // ============================= HELPERS & JAVA REFERENCES =============================

    private static void assertShader56Parity(String label, ByteBuffer exp, ByteBuffer act, int vertices) {
        for (int v = 0; v < vertices; v++) {
            int off = v * 56;
            for (int f = 0; f < 3; f++) {
                float ev = exp.getFloat(off + f * 4);
                float av = act.getFloat(off + f * 4);
                require(Math.abs(ev - av) <= 1e-5f, label + " pos[" + f + "] v=" + v + " exp=" + ev + " act=" + av);
            }
            require(exp.getInt(off + 12) == act.getInt(off + 12), label + " color v=" + v);
            require(Float.floatToRawIntBits(exp.getFloat(off + 16)) == Float.floatToRawIntBits(act.getFloat(off + 16)),
                    label + " u v=" + v);
            require(Float.floatToRawIntBits(exp.getFloat(off + 20)) == Float.floatToRawIntBits(act.getFloat(off + 20)),
                    label + " v v=" + v);
            require(exp.getInt(off + 24) == act.getInt(off + 24), label + " overlay v=" + v);
            require(exp.getInt(off + 28) == act.getInt(off + 28), label + " light v=" + v);
            assertPackedByteVecClose(label + " normal v=" + v, exp.getInt(off + 32), act.getInt(off + 32), 1);
            require(exp.getInt(off + 36) == act.getInt(off + 36), label + " entityIds v=" + v);
            require(exp.getShort(off + 40) == act.getShort(off + 40), label + " itemId v=" + v);
            require(Math.abs(exp.getFloat(off + 44) - act.getFloat(off + 44)) <= 1e-6f, label + " midU v=" + v);
            require(Math.abs(exp.getFloat(off + 48) - act.getFloat(off + 48)) <= 1e-6f, label + " midV v=" + v);
            assertPackedByteVecClose(label + " tangent v=" + v, exp.getInt(off + 52), act.getInt(off + 52), 1);
        }
    }

    private static void assertFoil20MatchesEntity56(String label, ByteBuffer exp56, ByteBuffer act20, int vertices) {
        for (int v = 0; v < vertices; v++) {
            int off56 = v * 56;
            int off20 = v * 20;
            for (int f = 0; f < 3; f++) {
                float ev = exp56.getFloat(off56 + f * 4);
                float av = act20.getFloat(off20 + f * 4);
                require(Math.abs(ev - av) <= 1e-5f, label + " pos[" + f + "] v=" + v + " exp=" + ev + " act=" + av);
            }
            require(Float.floatToRawIntBits(exp56.getFloat(off56 + 16)) == Float.floatToRawIntBits(act20.getFloat(off20 + 12)),
                    label + " u v=" + v);
            require(Float.floatToRawIntBits(exp56.getFloat(off56 + 20)) == Float.floatToRawIntBits(act20.getFloat(off20 + 16)),
                    label + " v v=" + v);
        }
    }

    private static void assertVanilla36Parity(String label, ByteBuffer exp, ByteBuffer act, int vertices) {
        for (int v = 0; v < vertices; v++) {
            int off = v * 36;
            for (int f = 0; f < 3; f++) {
                float ev = exp.getFloat(off + f * 4);
                float av = act.getFloat(off + f * 4);
                require(Math.abs(ev - av) <= 1e-5f, label + " pos[" + f + "] v=" + v + " exp=" + ev + " act=" + av);
            }
            require(exp.getInt(off + 12) == act.getInt(off + 12), label + " color v=" + v);
            require(Float.floatToRawIntBits(exp.getFloat(off + 16)) == Float.floatToRawIntBits(act.getFloat(off + 16)),
                    label + " u v=" + v);
            require(Float.floatToRawIntBits(exp.getFloat(off + 20)) == Float.floatToRawIntBits(act.getFloat(off + 20)),
                    label + " v v=" + v);
            require(exp.getInt(off + 24) == act.getInt(off + 24), label + " overlay v=" + v);
            require(exp.getInt(off + 28) == act.getInt(off + 28), label + " light v=" + v);
            assertPackedByteVecClose(label + " normal v=" + v, exp.getInt(off + 32), act.getInt(off + 32), 1);
        }
    }

    private static void assertPackedByteVecClose(String label, int exp, int act, int maxDelta) {
        for (int c = 0; c < 4; c++) {
            byte eb = (byte) (exp >>> (c * 8));
            byte ab = (byte) (act >>> (c * 8));
            require(Math.abs(eb - ab) <= maxDelta,
                    label + " comp=" + c + " exp=" + eb + " act=" + ab
                            + " (0x" + Integer.toHexString(exp) + " vs 0x" + Integer.toHexString(act) + ")");
        }
    }

    private static void assertXhfpBuffersEqual(String label, ByteBuffer exp, ByteBuffer act,
                                               int quadCount, int[] sentinelMidUv) {
        for (int q = 0; q < quadCount; q++) {
            for (int v = 0; v < 4; v++) {
                int off = (q * 4 + v) * 40;
                require(act.getInt(off + 20) == sentinelMidUv[q],
                        label + " midUV corrupted at q=" + q + " v=" + v);
                assertPackedByteVecClose(label + " normal q=" + q + " v=" + v,
                        exp.getInt(off + 28), act.getInt(off + 28), 1);
                assertPackedByteVecClose(label + " tangent q=" + q + " v=" + v,
                        exp.getInt(off + 24), act.getInt(off + 24), 1);
            }
        }
    }

    private static void writeJavaReferenceShader56(float[] sharedGeom, Matrix4f m, long dst,
                                                   int color, int overlay, int light, int entityIds, short item) {
        int cornerCount = (int) sharedGeom[0];
        int cornerStart = sharedGeom.length - 9 * 3;
        float[] transformed = new float[cornerCount * 3];
        for (int i = 0; i < cornerCount; i++) {
            float x = sharedGeom[cornerStart + i * 3];
            float y = sharedGeom[cornerStart + i * 3 + 1];
            float z = sharedGeom[cornerStart + i * 3 + 2];
            transformed[i * 3] = org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30())));
            transformed[i * 3 + 1] = org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31())));
            transformed[i * 3 + 2] = org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32())));
        }
        ShaderEntityQuadWriter.writeTacZSharedCube(
                sharedGeom, transformed, cornerStart, dst, color, overlay, light, entityIds, item);
    }

    private static void writeJavaReferenceExpanded56(float[] geom, Matrix4f m, long dst,
                                                     int color, int overlay, int light, int entityIds, short item) {
        for (int off = 0; off < geom.length; off += 23) {
            float[] px = new float[4], py = new float[4], pz = new float[4], pu = new float[4], pv = new float[4];
            for (int v = 0; v < 4; v++) {
                int vo = off + 3 + v * 5;
                float x = geom[vo], y = geom[vo + 1], z = geom[vo + 2];
                px[v] = org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30())));
                py[v] = org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31())));
                pz[v] = org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32())));
                pu[v] = geom[vo + 3];
                pv[v] = geom[vo + 4];
            }
            dst = ShaderEntityQuadWriter.writeQuad(dst,
                    px[0], py[0], pz[0], pu[0], pv[0],
                    px[1], py[1], pz[1], pu[1], pv[1],
                    px[2], py[2], pz[2], pu[2], pv[2],
                    px[3], py[3], pz[3], pu[3], pv[3],
                    color, overlay, light, entityIds, item);
        }
    }

    private static long writeJavaReferenceCitadel56(float[] geom, Matrix4f m, long dst,
                                                    int color, int overlay, int light, int entityIds, short item) {
        float[] transformed = new float[24];
        for (int i = 0; i < 8; i++) {
            float x = geom[i * 3], y = geom[i * 3 + 1], z = geom[i * 3 + 2];
            transformed[i * 3] = org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30())));
            transformed[i * 3 + 1] = org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31())));
            transformed[i * 3 + 2] = org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32())));
        }
        return ShaderEntityQuadWriter.writeCitadelCube(geom, transformed, dst, color, overlay, light, entityIds, item);
    }

    private static void writeJavaReferenceTacZ36(float[] geom, Matrix4f m, Matrix3f nm, long dst,
                                                 int color, int overlay, int light) {
        int cornerStart = geom.length - 9 * 3;
        int cornerCount = (int) geom[0];
        float[] t = new float[cornerCount * 3];
        for (int i = 0; i < cornerCount; i++) {
            float x = geom[cornerStart + i * 3], y = geom[cornerStart + i * 3 + 1], z = geom[cornerStart + i * 3 + 2];
            t[i * 3] = org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30())));
            t[i * 3 + 1] = org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31())));
            t[i * 3 + 2] = org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32())));
        }
        Vector3f nv = new Vector3f();
        for (int off = 1; off < cornerStart; off += 12) {
            nv.set(geom[off], geom[off + 1], geom[off + 2]).mul(nm);
            int packedN = NormI8.pack(nv.x, nv.y, nv.z);
            int idx = (int) geom[off + 3];
            for (int v = 0; v < 4; v++) {
                int c = ((idx >>> (v * 4)) & 0xF) * 3;
                putVanillaVertex(dst, t[c], t[c + 1], t[c + 2], color, geom[off + 4 + v * 2], geom[off + 5 + v * 2],
                        overlay, light, packedN);
                dst += 36L;
            }
        }
    }

    private static void writeJavaReferenceTacZExpanded36(float[] geom, Matrix4f m, Matrix3f nm, long dst,
                                                         int color, int overlay, int light) {
        Vector3f nv = new Vector3f();
        for (int off = 0; off < geom.length; off += 23) {
            nv.set(geom[off], geom[off + 1], geom[off + 2]).mul(nm);
            int packedN = NormI8.pack(nv.x, nv.y, nv.z);
            for (int v = 0; v < 4; v++) {
                int vo = off + 3 + v * 5;
                float x = geom[vo], y = geom[vo + 1], z = geom[vo + 2];
                float tx = org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30())));
                float ty = org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31())));
                float tz = org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32())));
                putVanillaVertex(dst, tx, ty, tz, color, geom[vo + 3], geom[vo + 4], overlay, light, packedN);
                dst += 36L;
            }
        }
    }

    private static long writeJavaReferenceCitadel36(float[] geom, Matrix4f m, Matrix3f nm, long dst,
                                                    int color, int overlay, int light) {
        float[] t = new float[24];
        for (int i = 0; i < 8; i++) {
            float x = geom[i * 3], y = geom[i * 3 + 1], z = geom[i * 3 + 2];
            t[i * 3] = org.joml.Math.fma(m.m00(), x, org.joml.Math.fma(m.m10(), y, org.joml.Math.fma(m.m20(), z, m.m30())));
            t[i * 3 + 1] = org.joml.Math.fma(m.m01(), x, org.joml.Math.fma(m.m11(), y, org.joml.Math.fma(m.m21(), z, m.m31())));
            t[i * 3 + 2] = org.joml.Math.fma(m.m02(), x, org.joml.Math.fma(m.m12(), y, org.joml.Math.fma(m.m22(), z, m.m32())));
        }
        Vector3f nv = new Vector3f();
        for (int f = 0; f < 6; f++) {
            int off = 24 + f * 12;
            nv.set(geom[off], geom[off + 1], geom[off + 2]).mul(nm);
            int packedN = NormI8.pack(nv.x, nv.y, nv.z);
            int idx = Float.floatToRawIntBits(geom[off + 3]);
            for (int v = 0; v < 4; v++) {
                int c = ((idx >>> (v * 4)) & 0xF) * 3;
                putVanillaVertex(dst, t[c], t[c + 1], t[c + 2], color, geom[off + 4 + v * 2], geom[off + 5 + v * 2],
                        overlay, light, packedN);
                dst += 36L;
            }
        }
        return dst;
    }

    private static void putVanillaVertex(long dst, float x, float y, float z, int color,
                                         float u, float v, int overlay, int light, int normal) {
        MemoryUtil.memPutFloat(dst, x);
        MemoryUtil.memPutFloat(dst + 4L, y);
        MemoryUtil.memPutFloat(dst + 8L, z);
        MemoryUtil.memPutInt(dst + 12L, color);
        MemoryUtil.memPutFloat(dst + 16L, u);
        MemoryUtil.memPutFloat(dst + 20L, v);
        MemoryUtil.memPutInt(dst + 24L, overlay);
        MemoryUtil.memPutInt(dst + 28L, light);
        MemoryUtil.memPutInt(dst + 32L, normal);
    }

    private static BedrockPolygon[] buildCubePolygons(float x0, float y0, float z0,
                                                      float x1, float y1, float z1, boolean mirror) {
        BedrockVertex v0 = new BedrockVertex(x0, y0, z0, 0f, 0f);
        BedrockVertex v1 = new BedrockVertex(x1, y0, z0, 0f, 0f);
        BedrockVertex v2 = new BedrockVertex(x1, y1, z0, 0f, 0f);
        BedrockVertex v3 = new BedrockVertex(x0, y1, z0, 0f, 0f);
        BedrockVertex v4 = new BedrockVertex(x0, y0, z1, 0f, 0f);
        BedrockVertex v5 = new BedrockVertex(x1, y0, z1, 0f, 0f);
        BedrockVertex v6 = new BedrockVertex(x1, y1, z1, 0f, 0f);
        BedrockVertex v7 = new BedrockVertex(x0, y1, z1, 0f, 0f);
        return new BedrockPolygon[] {
                new BedrockPolygon(new BedrockVertex[] {v5, v1, v2, v6}, 0f, 0f, 8f, 8f, 64f, 64f, mirror, Direction.EAST),
                new BedrockPolygon(new BedrockVertex[] {v0, v4, v7, v3}, 8f, 0f, 16f, 8f, 64f, 64f, mirror, Direction.WEST),
                new BedrockPolygon(new BedrockVertex[] {v5, v4, v0, v1}, 16f, 0f, 24f, 8f, 64f, 64f, mirror, Direction.DOWN),
                new BedrockPolygon(new BedrockVertex[] {v2, v3, v7, v6}, 24f, 0f, 32f, 8f, 64f, 64f, mirror, Direction.UP),
                new BedrockPolygon(new BedrockVertex[] {v1, v0, v3, v2}, 0f, 8f, 8f, 16f, 64f, 64f, mirror, Direction.NORTH),
                new BedrockPolygon(new BedrockVertex[] {v4, v5, v6, v7}, 8f, 8f, 16f, 16f, 64f, 64f, mirror, Direction.SOUTH)
        };
    }

    private static float[] makeExpandedTacZGeometry(int quads) {
        float[] geom = new float[quads * 23];
        Random rng = new Random(4242L);
        for (int q = 0; q < quads; q++) {
            int off = q * 23;
            Vector3f n = new Vector3f(rng.nextFloat() - 0.5f, rng.nextFloat() - 0.5f, rng.nextFloat() + 0.5f).normalize();
            geom[off] = n.x;
            geom[off + 1] = n.y;
            geom[off + 2] = n.z;
            float bx = (q - 3) * 0.25f;
            float by = 0.1f * q;
            float bz = -0.3f + 0.15f * q;
            float[][] vpos = {{bx, by, bz}, {bx + 0.4f, by, bz}, {bx + 0.4f, by + 0.5f, bz + 0.1f}, {bx, by + 0.5f, bz + 0.1f}};
            float[][] uv = {{0.1f, 0.2f}, {0.3f, 0.2f}, {0.3f, 0.6f}, {0.1f, 0.6f}};
            for (int v = 0; v < 4; v++) {
                int vo = off + 3 + v * 5;
                geom[vo] = vpos[v][0];
                geom[vo + 1] = vpos[v][1];
                geom[vo + 2] = vpos[v][2];
                geom[vo + 3] = uv[v][0];
                geom[vo + 4] = uv[v][1];
            }
        }
        return geom;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void bootstrapOfflineModelVertex() throws Exception {
        var registry = net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatRegistry.instance();
        Field descField = registry.getClass().getDeclaredField("descriptions");
        descField.setAccessible(true);
        var descProxy = Proxy.newProxyInstance(
                net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription.class.getClassLoader(),
                new Class<?>[] {net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription.class},
                (p, m, a) -> 36);
        ((java.util.Map) descField.get(registry)).put(DefaultVertexFormat.f_85812_, descProxy);
    }

    private static short encodeXhfpPos(float v) {
        return (short) (Math.round((v + 8.0f) / 4.8828125E-4f) & 0xFFFF);
    }

    private static short encodeXhfpUv(float v) {
        return (short) (Math.round(v / 3.0517578E-5f) & 0xFFFF);
    }

    private static BytecodeProbe probeForJars(Path... jars) {
        return new BytecodeProbe(dotClassName -> {
            String entryName = dotClassName.replace('.', '/') + ".class";
            for (Path jarPath : jars) {
                try (JarFile jar = new JarFile(jarPath.toFile())) {
                    JarEntry entry = jar.getJarEntry(entryName);
                    if (entry != null) {
                        try (InputStream in = jar.getInputStream(entry)) {
                            ClassNode node = new ClassNode();
                            new ClassReader(in.readAllBytes()).accept(node, 0);
                            return node;
                        }
                    }
                }
            }
            return null;
        });
    }

    private static ClassNode readClassFromJar(Path jarPath, String className) throws Exception {
        String entryName = className.replace('.', '/') + ".class";
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry entry = jar.getJarEntry(entryName);
            require(entry != null, "Missing entry " + entryName + " in " + jarPath);
            try (InputStream in = jar.getInputStream(entry)) {
                ClassReader reader = new ClassReader(in.readAllBytes());
                ClassNode node = new ClassNode();
                reader.accept(node, 0);
                return node;
            }
        }
    }

    private static void verifyWritableClass(ClassNode node) {
        writeAndVerifyClassBytes(node);
    }

    private static byte[] writeAndVerifyClassBytes(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
        node.accept(writer);
        byte[] bytes = writer.toByteArray();
        require(bytes.length > 0, "Empty emitted bytecode for " + node.name);
        // Re-parse emitted class bytes to ensure well-formed classfile structure
        ClassNode reparsed = new ClassNode();
        new ClassReader(bytes).accept(reparsed, 0);
        require(node.name.equals(reparsed.name), "Reparsed class name mismatch");
        return bytes;
    }

    private static final class PatchedNoiseBoostLoader extends ClassLoader {
        private final byte[] fastWorldgenBytes;
        private final byte[] fastBiomeGenBytes;

        PatchedNoiseBoostLoader(ClassLoader parent, byte[] fastWorldgenBytes, byte[] fastBiomeGenBytes) {
            super(parent);
            this.fastWorldgenBytes = fastWorldgenBytes;
            this.fastBiomeGenBytes = fastBiomeGenBytes;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (FastBiomeBatchPatcher.FAST_WORLDGEN.equals(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    c = defineClass(name, fastWorldgenBytes, 0, fastWorldgenBytes.length);
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
            if (FastBiomeBatchPatcher.FAST_BIOME_GEN.equals(name)) {
                Class<?> c = findLoadedClass(name);
                if (c == null) {
                    c = defineClass(name, fastBiomeGenBytes, 0, fastBiomeGenBytes.length);
                }
                if (resolve) {
                    resolveClass(c);
                }
                return c;
            }
            return super.loadClass(name, resolve);
        }
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        return findMethod(node, name, desc) != null;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }

    private static MethodNode findMethodByName(ClassNode node, String name) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name)) {
                return m;
            }
        }
        return null;
    }

    private static int countStaticCalls(MethodNode m, String owner, String name) {
        if (m == null) return 0;
        int count = 0;
        for (AbstractInsnNode insn : m.instructions) {
            if (insn instanceof MethodInsnNode call && owner.equals(call.owner) && name.equals(call.name)) {
                count++;
            }
        }
        return count;
    }

    private static VertexConsumer nullConsumer() {
        return countingConsumer(new AtomicInteger());
    }

    private static VertexConsumer countingConsumer(AtomicInteger endVertexCalls) {
        return (VertexConsumer) Proxy.newProxyInstance(
                VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class},
                (proxy, method, args) -> {
                    String n = method.getName();
                    if ("m_5752_".equals(n) || "endVertex".equals(n)) {
                        endVertexCalls.incrementAndGet();
                        return null;
                    }
                    if ("m_5954_".equals(n) || "vertex".equals(n) && args != null && args.length >= 11) {
                        endVertexCalls.incrementAndGet();
                        return null;
                    }
                    if (method.getReturnType() == VertexConsumer.class) {
                        return proxy;
                    }
                    if (method.getReturnType() == boolean.class) return false;
                    return null;
                });
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    // ============================= TEST FAKES =============================

    private static final class FakeShaderTarget implements ShaderEntityBufferAccess {
        final ByteBuffer buffer;
        final VertexFormat expectedFormat;
        final int stride;
        int committedVertices;

        FakeShaderTarget(ByteBuffer buffer, VertexFormat expectedFormat, int stride) {
            this.buffer = buffer;
            this.expectedFormat = expectedFormat;
            this.stride = stride;
        }

        @Override
        public long stannum$reserveQuads(VertexFormat format, int stride, int vertices) {
            if (format != expectedFormat || stride != this.stride) {
                return 0L;
            }
            long start = (long) committedVertices * stride;
            if (start + (long) vertices * stride > buffer.capacity()) {
                return 0L;
            }
            return MemoryUtil.memAddress(buffer) + start;
        }

        @Override
        public void stannum$commitQuads(int stride, int vertices) {
            committedVertices += vertices;
        }
    }

    private static final class FakeModelTarget implements TacZModelBuffer {
        final ByteBuffer buffer;
        int committedVertices;

        FakeModelTarget(ByteBuffer buffer) {
            this.buffer = buffer;
        }

        @Override
        public long stannum$reserveModelVertices(int vertices) {
            long start = (long) committedVertices * 36L;
            if (start + (long) vertices * 36L > buffer.capacity()) {
                return 0L;
            }
            return MemoryUtil.memAddress(buffer) + start;
        }

        @Override
        public void stannum$commitModelVertices(int vertices) {
            committedVertices += vertices;
        }
    }

    private static final class FakeTacZCube implements BedrockCube, PackedTacZGeometry.Holder, PackedTacZGeometry.SurfaceCompile {
        final float[] geom;
        final boolean surfaceCompile;
        final AtomicInteger compileCalls;

        FakeTacZCube(float[] geom, boolean surfaceCompile, AtomicInteger compileCalls) {
            this.geom = geom;
            this.surfaceCompile = surfaceCompile;
            this.compileCalls = compileCalls;
        }

        @Override
        public float[] stannum$packedGeometry() {
            return geom;
        }

        @Override
        public boolean stannum$requiresSurfaceCompile() {
            return surfaceCompile;
        }

        @Override
        public void compile(PoseStack.Pose pose, VertexConsumer consumer, int texU, int texV,
                            float r, float g, float b, float a) {
            compileCalls.incrementAndGet();
        }
    }

    private record FakeLlibraryBox(float[] geom, boolean standard) implements PackedLlibraryGeometry.Holder {
        @Override public float[] stannum$packedGeometry() { return geom; }
        @Override public boolean stannum$isStandardModelBox() { return standard; }
    }

    private static final class FakeDeferredEncoder implements XhfpTerrainBatchCompat.DeferredXhfpEncoder {
        boolean defer;

        @Override public void stannum$setDeferFinalize(boolean defer) { this.defer = defer; }
        @Override public boolean stannum$isDeferFinalize() { return defer; }
    }

    private static final class SimpleQuadView implements QuadView {
        private final long base;

        SimpleQuadView(long base) {
            this.base = base;
        }

        private float pos(int idx, long off) {
            return (MemoryUtil.memGetShort(base + idx * 40L + off) & 0xFFFF) * 4.8828125E-4f - 8.0f;
        }

        private float uv(int idx, long off) {
            return (MemoryUtil.memGetShort(base + idx * 40L + off) & 0xFFFF) * 3.0517578E-5f;
        }

        @Override public float x(int i) { return pos(i, 0L); }
        @Override public float y(int i) { return pos(i, 2L); }
        @Override public float z(int i) { return pos(i, 4L); }
        @Override public float u(int i) { return uv(i, 12L); }
        @Override public float v(int i) { return uv(i, 14L); }
    }

    private static final class FakeNoiseChunk extends NoiseChunk implements BatchNoiseCompat.NoiseChunkAccess {
        int cellCountY, cellNoiseMinY, firstNoiseX, firstNoiseZ, xzSize, cellWidth, cellHeight;
        int cellStartBlockX, cellStartBlockY, cellStartBlockZ, inCellX, inCellZ;
        int curBlockX, curBlockY, curBlockZ;
        long arrayInterpolationCounter;
        int lastSliceBlockY, lastSliceTimestamp, lastSliceIndex;
        int lastCellInX, lastCellInZ, lastCellCount;

        private FakeNoiseChunk() {
            super(0, null, 0, 0, null, null, null, null, null);
        }

        static FakeNoiseChunk create(int cellCountY, int cellNoiseMinY, int firstNoiseX, int firstNoiseZ,
                                     int xzSize, int cellWidth, int cellHeight,
                                     int cellStartBlockX, int cellStartBlockY, int cellStartBlockZ,
                                     int inCellX, int inCellZ) throws Exception {
            Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            FakeNoiseChunk inst = (FakeNoiseChunk) unsafe.allocateInstance(FakeNoiseChunk.class);
            inst.cellCountY = cellCountY;
            inst.cellNoiseMinY = cellNoiseMinY;
            inst.firstNoiseX = firstNoiseX;
            inst.firstNoiseZ = firstNoiseZ;
            inst.xzSize = xzSize;
            inst.cellWidth = cellWidth;
            inst.cellHeight = cellHeight;
            inst.cellStartBlockX = cellStartBlockX;
            inst.cellStartBlockY = cellStartBlockY;
            inst.cellStartBlockZ = cellStartBlockZ;
            inst.inCellX = inCellX;
            inst.inCellZ = inCellZ;
            return inst;
        }

        @Override public int stannum$cellCountY() { return cellCountY; }
        @Override public int stannum$cellNoiseMinY() { return cellNoiseMinY; }
        @Override public int stannum$firstNoiseX() { return firstNoiseX; }
        @Override public int stannum$firstNoiseZ() { return firstNoiseZ; }
        @Override public int stannum$xzSize() { return xzSize; }
        @Override public int stannum$cellWidth() { return cellWidth; }
        @Override public int stannum$cellHeight() { return cellHeight; }
        @Override public int stannum$cellStartBlockX() { return cellStartBlockX; }
        @Override public int stannum$cellStartBlockY() { return cellStartBlockY; }
        @Override public int stannum$cellStartBlockZ() { return cellStartBlockZ; }
        @Override public int stannum$inCellX() { return inCellX; }
        @Override public int stannum$inCellZ() { return inCellZ; }
        @Override public long stannum$arrayInterpolationCounter() { return arrayInterpolationCounter; }

        @Override
        public void stannum$finishSliceFill(int finalBlockY, int fillCount, int finalArrayIndex) {
            this.lastSliceBlockY = finalBlockY;
            this.lastSliceTimestamp = fillCount;
            this.lastSliceIndex = finalArrayIndex;
        }

        @Override
        public void stannum$finishCellFill(int finalInCellX, int finalInCellZ, int fillCount) {
            this.lastCellInX = finalInCellX;
            this.lastCellInZ = finalInCellZ;
            this.lastCellCount = fillCount;
        }

        @Override public int m_207115_() { return curBlockX; }
        @Override public int m_207114_() { return curBlockY; }
        @Override public int m_207113_() { return curBlockZ; }

        @Override
        public NoiseChunk m_207263_(int index) {
            int cw = cellWidth;
            int iz = index % cw;
            int rem = index / cw;
            int ix = rem % cw;
            int iy = cellHeight - 1 - (rem / cw);
            this.curBlockX = cellStartBlockX + ix;
            this.curBlockY = cellStartBlockY + iy;
            this.curBlockZ = cellStartBlockZ + iz;
            return this;
        }

        @Override
        public void m_207207_(double[] arr, DensityFunction fn) {
            for (int i = 0; i < arr.length; i++) {
                arr[i] = fn.m_207386_(m_207263_(i));
            }
        }
    }

    private record FakeSliceProvider(FakeNoiseChunk chunk)
            implements DensityFunction.ContextProvider, BatchNoiseCompat.SliceProviderAccess {
        @Override
        public NoiseChunk stannum$noiseChunk() {
            return chunk;
        }

        @Override
        public DensityFunction.FunctionContext m_207263_(int index) {
            int bx = chunk.cellStartBlockX + chunk.inCellX;
            int by = (index + chunk.cellNoiseMinY) * chunk.cellHeight;
            int bz = chunk.cellStartBlockZ + chunk.inCellZ;
            return new DensityFunction.SinglePointContext(bx, by, bz);
        }

        @Override
        public void m_207207_(double[] arr, DensityFunction fn) {
            for (int i = 0; i < arr.length; i++) {
                arr[i] = fn.m_207386_(m_207263_(i));
            }
        }
    }

    private static final class FakeGeneralProvider implements DensityFunction.ContextProvider {
        private final DensityFunction.SinglePointContext[] points;

        FakeGeneralProvider(int n, long seed) {
            Random rng = new Random(seed);
            this.points = new DensityFunction.SinglePointContext[n];
            for (int i = 0; i < n; i++) {
                points[i] = new DensityFunction.SinglePointContext(
                        rng.nextInt(20000) - 10000,
                        rng.nextInt(384) - 64,
                        rng.nextInt(20000) - 10000);
            }
        }

        @Override public DensityFunction.FunctionContext m_207263_(int i) { return points[i]; }

        @Override
        public void m_207207_(double[] arr, DensityFunction fn) {
            for (int i = 0; i < arr.length; i++) {
                arr[i] = fn.m_207386_(points[i]);
            }
        }
    }

    private record BatchBackedShift(int kind, DensityFunction.NoiseHolder holder) implements DensityFunction.SimpleFunction {
        @Override
        public double m_207386_(FunctionContext ctx) {
            double bx = ctx.m_207115_() * 0.25D;
            double by = ctx.m_207114_() * 0.25D;
            double bz = ctx.m_207113_() * 0.25D;
            return switch (kind) {
                case 0 -> holder.m_224006_(bx, 0.0D, bz) * 4.0D;
                case 1 -> holder.m_224006_(bz, bx, 0.0D) * 4.0D;
                default -> holder.m_224006_(bx, by, bz) * 4.0D;
            };
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            boolean ok = switch (kind) {
                case 0 -> BatchNoiseCompat.tryFillShiftA(holder, arr, prov);
                case 1 -> BatchNoiseCompat.tryFillShiftB(holder, arr, prov);
                default -> BatchNoiseCompat.tryFillShift(holder, arr, prov);
            };
            if (!ok) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public double m_207402_() { return -4.0; }
        @Override public double m_207401_() { return 4.0; }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedBlended(BlendedNoise noise) implements DensityFunction.SimpleFunction {
        @Override public double m_207386_(FunctionContext ctx) { return noise.m_207386_(ctx); }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillBlended(noise, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public double m_207402_() { return noise.m_207402_(); }
        @Override public double m_207401_() { return noise.m_207401_(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedNoise(DensityFunction.NoiseHolder holder, double xzScale, double yScale)
            implements DensityFunction.SimpleFunction {
        @Override
        public double m_207386_(FunctionContext ctx) {
            return holder.m_224006_(
                    ctx.m_207115_() * xzScale, ctx.m_207114_() * yScale, ctx.m_207113_() * xzScale);
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillNoise(holder, xzScale, yScale, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public double m_207402_() { return -holder.m_224005_(); }
        @Override public double m_207401_() { return holder.m_224005_(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedShiftedNoise(DensityFunction sx, DensityFunction sy, DensityFunction sz,
                                           double xzScale, double yScale, DensityFunction.NoiseHolder holder)
            implements DensityFunction {
        @Override
        public double m_207386_(FunctionContext ctx) {
            double x = ctx.m_207115_() * xzScale + sx.m_207386_(ctx);
            double y = ctx.m_207114_() * yScale + sy.m_207386_(ctx);
            double z = ctx.m_207113_() * xzScale + sz.m_207386_(ctx);
            return holder.m_224006_(x, y, z);
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillShiftedNoise(sx, sy, sz, xzScale, yScale, holder, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public DensityFunction m_207456_(Visitor v) { return this; }
        @Override public double m_207402_() { return -holder.m_224005_(); }
        @Override public double m_207401_() { return holder.m_224005_(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedAp2(Object type, DensityFunction arg1, DensityFunction arg2) implements DensityFunction {
        @Override
        public double m_207386_(FunctionContext ctx) {
            double a = arg1.m_207386_(ctx);
            return switch (((Enum<?>) type).ordinal()) {
                case 0 -> a + arg2.m_207386_(ctx);
                case 1 -> a == 0.0D ? 0.0D : a * arg2.m_207386_(ctx);
                case 2 -> a < arg2.m_207402_() ? a : Math.min(a, arg2.m_207386_(ctx));
                case 3 -> a > arg2.m_207401_() ? a : Math.max(a, arg2.m_207386_(ctx));
                default -> throw new IllegalStateException("Unknown Ap2 type " + type);
            };
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillAp2(type, arg1, arg2, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public DensityFunction m_207456_(Visitor v) { return this; }
        @Override public double m_207402_() { return -100.0D; }
        @Override public double m_207401_() { return 100.0D; }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedRangeChoice(DensityFunction input, double minInc, double maxExc,
                                          DensityFunction whenIn, DensityFunction whenOut) implements DensityFunction {
        @Override
        public double m_207386_(FunctionContext ctx) {
            double v = input.m_207386_(ctx);
            return (v >= minInc && v < maxExc) ? whenIn.m_207386_(ctx) : whenOut.m_207386_(ctx);
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillRangeChoice(input, minInc, maxExc, whenIn, whenOut, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public DensityFunction m_207456_(Visitor v) { return this; }
        @Override public double m_207402_() { return Math.min(whenIn.m_207402_(), whenOut.m_207402_()); }
        @Override public double m_207401_() { return Math.max(whenIn.m_207401_(), whenOut.m_207401_()); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedSpline(DensityFunctions.Spline spline) implements DensityFunction {
        @Override public double m_207386_(FunctionContext ctx) { return spline.m_207386_(ctx); }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillSpline(spline, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public DensityFunction m_207456_(Visitor v) { return this; }
        @Override public double m_207402_() { return spline.m_207402_(); }
        @Override public double m_207401_() { return spline.m_207401_(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private record BatchBackedFlatCache(FakeNoiseChunk chunk, DensityFunction filler, double[][] values)
            implements DensityFunction {
        @Override
        public double m_207386_(FunctionContext ctx) {
            int ix = net.minecraft.core.QuartPos.m_175400_(ctx.m_207115_()) - chunk.firstNoiseX;
            int iz = net.minecraft.core.QuartPos.m_175400_(ctx.m_207113_()) - chunk.firstNoiseZ;
            int len = values.length;
            if (ix >= 0 && iz >= 0 && ix < len && iz < len) {
                return values[ix][iz];
            }
            return filler.m_207386_(ctx);
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (!BatchNoiseCompat.tryFillFlatCacheArray(chunk, filler, values, arr, prov)) {
                prov.m_207207_(arr, this);
            }
        }

        @Override public DensityFunction m_207456_(Visitor v) { return this; }
        @Override public double m_207402_() { return filler.m_207402_(); }
        @Override public double m_207401_() { return filler.m_207401_(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    private static final class BatchBackedCacheOnce implements DensityFunction {
        final FakeNoiseChunk chunk;
        final DensityFunction inner;
        long lastArrayCounter;
        double[] lastArray;
        int innerFillCalls;

        BatchBackedCacheOnce(FakeNoiseChunk chunk, DensityFunction inner) {
            this.chunk = chunk;
            this.inner = inner;
        }

        @Override
        public double m_207386_(FunctionContext ctx) {
            return inner.m_207386_(ctx);
        }

        @Override
        public void m_207362_(double[] arr, ContextProvider prov) {
            if (BatchNoiseCompat.tryFillCacheOnce(chunk, inner, lastArrayCounter, lastArray, arr, prov)) {
                return;
            }
            if (lastArray != null && lastArrayCounter == chunk.arrayInterpolationCounter) {
                System.arraycopy(lastArray, 0, arr, 0, arr.length);
                return;
            }
            innerFillCalls++;
            inner.m_207362_(arr, prov);
            if (lastArray != null && lastArray.length == arr.length) {
                System.arraycopy(arr, 0, lastArray, 0, arr.length);
            } else {
                lastArray = arr.clone();
            }
            lastArrayCounter = chunk.arrayInterpolationCounter;
        }

        @Override public DensityFunction m_207456_(Visitor v) { return this; }
        @Override public double m_207402_() { return inner.m_207402_(); }
        @Override public double m_207401_() { return inner.m_207401_(); }
        @Override public net.minecraft.util.KeyDispatchDataCodec<? extends DensityFunction> m_214023_() { return null; }
    }

    // ============================= GECKOLIB TEST HELPERS =============================

    private static GeoCube makeGeoCube(float x0, float y0, float z0, float x1, float y1, float z1,
                                       Vec3 pivot, Vec3 rotation, Vec3 size, boolean mirror, boolean leaveOneQuadNull) {
        GeoVertex v0 = new GeoVertex(x0, y0, z0);
        GeoVertex v1 = new GeoVertex(x1, y0, z0);
        GeoVertex v2 = new GeoVertex(x1, y1, z0);
        GeoVertex v3 = new GeoVertex(x0, y1, z0);
        GeoVertex v4 = new GeoVertex(x0, y0, z1);
        GeoVertex v5 = new GeoVertex(x1, y0, z1);
        GeoVertex v6 = new GeoVertex(x1, y1, z1);
        GeoVertex v7 = new GeoVertex(x0, y1, z1);
        GeoQuad[] quads = new GeoQuad[] {
                GeoQuad.build(new GeoVertex[] {v5, v1, v2, v6}, 0f, 0f, 8f, 8f, 64f, 64f, mirror, Direction.EAST),
                GeoQuad.build(new GeoVertex[] {v0, v4, v7, v3}, 8f, 0f, 8f, 8f, 64f, 64f, mirror, Direction.WEST),
                GeoQuad.build(new GeoVertex[] {v5, v4, v0, v1}, 16f, 0f, 8f, 8f, 64f, 64f, mirror, Direction.DOWN),
                GeoQuad.build(new GeoVertex[] {v2, v3, v7, v6}, 24f, 0f, 8f, 8f, 64f, 64f, mirror, Direction.UP),
                GeoQuad.build(new GeoVertex[] {v1, v0, v3, v2}, 0f, 8f, 8f, 8f, 64f, 64f, mirror, Direction.NORTH),
                leaveOneQuadNull ? null
                        : GeoQuad.build(new GeoVertex[] {v4, v5, v6, v7}, 8f, 8f, 8f, 8f, 64f, 64f, mirror, Direction.SOUTH)
        };
        return new GeoCube(quads, pivot, rotation, size, 0.0D, mirror);
    }

    private static final class DummyGeoAnimatable implements GeoAnimatable {
        @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
        @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return null; }
        @Override public double getTick(Object object) { return 0.0D; }
    }

    private static class StandardTestGeoRenderer implements GeoRenderer<DummyGeoAnimatable> {
        @Override public GeoModel<DummyGeoAnimatable> getGeoModel() { return null; }
        @Override public DummyGeoAnimatable getAnimatable() { return null; }
        @Override public void fireCompileRenderLayersEvent() {}
        @Override
        public boolean firePreRenderEvent(PoseStack p, BakedGeoModel m,
                                          net.minecraft.client.renderer.MultiBufferSource b, float pt, int l) {
            return true;
        }
        @Override
        public void firePostRenderEvent(PoseStack p, BakedGeoModel m,
                                        net.minecraft.client.renderer.MultiBufferSource b, float pt, int l) {}
        @Override public void updateAnimatedTextureFrame(DummyGeoAnimatable animatable) {}
    }

    private static final class CustomRenderCubeGeoRenderer extends StandardTestGeoRenderer {
        @Override
        public void renderCube(PoseStack poseStack, GeoCube cube, VertexConsumer buffer,
                               int packedLight, int packedOverlay, float r, float g, float b, float a) {
            super.renderCube(poseStack, cube, buffer, packedLight, packedOverlay, r, g, b, a);
        }
    }

    private static final class CustomCreateVertsGeoRenderer extends StandardTestGeoRenderer {
        @Override
        public void createVerticesOfQuad(GeoQuad quad, Matrix4f poseState, Vector3f normal, VertexConsumer buffer,
                                         int packedLight, int packedOverlay, float r, float g, float b, float a) {
            super.createVerticesOfQuad(quad, poseState, normal, buffer, packedLight, packedOverlay, r, g, b, a);
        }
    }

    private static final class RecordingGeoConsumer {
        final ByteBuffer ref36;
        final ByteBuffer ref56;
        final int entityIds;
        final short itemId;
        int vertexCount;
        final float[] qx = new float[4];
        final float[] qy = new float[4];
        final float[] qz = new float[4];
        final float[] qu = new float[4];
        final float[] qv = new float[4];
        int qColor, qOverlay, qLight;

        RecordingGeoConsumer(int maxVertices, int entityIds, short itemId) {
            this.ref36 = ByteBuffer.allocateDirect(maxVertices * 36).order(ByteOrder.LITTLE_ENDIAN);
            this.ref56 = ByteBuffer.allocateDirect(maxVertices * 56).order(ByteOrder.LITTLE_ENDIAN);
            this.entityIds = entityIds;
            this.itemId = itemId;
        }

        VertexConsumer asConsumer() {
            return (VertexConsumer) Proxy.newProxyInstance(
                    VertexConsumer.class.getClassLoader(),
                    new Class<?>[] {VertexConsumer.class},
                    (proxy, method, args) -> {
                        if ("m_5954_".equals(method.getName()) && args != null && args.length == 14) {
                            float x = (Float) args[0], y = (Float) args[1], z = (Float) args[2];
                            float r = (Float) args[3], g = (Float) args[4], b = (Float) args[5], a = (Float) args[6];
                            float u = (Float) args[7], v = (Float) args[8];
                            int overlay = (Integer) args[9], light = (Integer) args[10];
                            float nx = (Float) args[11], ny = (Float) args[12], nz = (Float) args[13];
                            int color = ColorABGR.pack(r, g, b, a);
                            int packedNormal = NormI8.pack(nx, ny, nz);
                            long dst36 = MemoryUtil.memAddress(ref36) + (long) vertexCount * 36L;
                            putVanillaVertex(dst36, x, y, z, color, u, v, overlay, light, packedNormal);

                            int slot = vertexCount & 3;
                            qx[slot] = x; qy[slot] = y; qz[slot] = z; qu[slot] = u; qv[slot] = v;
                            qColor = color; qOverlay = overlay; qLight = light;
                            vertexCount++;
                            if ((vertexCount & 3) == 0) {
                                int quadIdx = (vertexCount >>> 2) - 1;
                                long dst56 = MemoryUtil.memAddress(ref56) + (long) quadIdx * 4L * 56L;
                                ShaderEntityQuadWriter.writeQuad(dst56,
                                        qx[0], qy[0], qz[0], qu[0], qv[0],
                                        qx[1], qy[1], qz[1], qu[1], qv[1],
                                        qx[2], qy[2], qz[2], qu[2], qv[2],
                                        qx[3], qy[3], qz[3], qu[3], qv[3],
                                        qColor, qOverlay, qLight, entityIds, itemId);
                            }
                            return null;
                        }
                        if (method.getReturnType() == VertexConsumer.class) {
                            return proxy;
                        }
                        if (method.getReturnType() == boolean.class) return false;
                        return null;
                    });
        }

        void finishShader56Quads() {
            require((vertexCount & 3) == 0, "Expected multiple of 4 vertices, got " + vertexCount);
        }
    }
}
