package io.github.stannummc.stannum;

import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.stannummc.stannum.compat.BlockEntityRenderBbCompat;
import io.github.stannummc.stannum.compat.CagedMobsShadowCompat;
import io.github.stannummc.stannum.compat.EmfEtfCacheCompat;
import io.github.stannummc.stannum.compat.oculus.ShadowGraphReuseCompat;
import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import io.github.stannummc.stannum.compat.xaero.XaeroFastMapCompat;
import io.github.stannummc.stannum.engine.render.BlockEntityRenderBbPatcher;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.CagedMobsShadowPatcher;
import io.github.stannummc.stannum.engine.XaeroFastMapPatcher;
import io.github.stannummc.stannum.engine.render.BlockEntityRenderBbPatcher;
import io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher;
import io.github.stannummc.stannum.engine.render.ShadowGraphReusePatcher;
import net.irisshaders.iris.mixin.rendertype.RenderTypeAccessor;
import net.minecraft.ResourceLocationException;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.extensions.IForgeBlockEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.objectweb.asm.Opcodes.*;

/**
 * Offline verification and regression suite for:
 * <ol>
 *   <li>Shadow chunk graph reuse + flat-packed {@code AdvancedShadowCullingFrustum.testAab}.</li>
 *   <li>Caged Mobs shadow-pass BER culling + Iris {@code entityShadowDistanceMultiplier} parity.</li>
 *   <li>EMF {@code emf$getTypeString} caching, ETF {@code res}/{@code ETFApi} caching,
 *       {@code ResourceLocation.isValidPath} zero-CIR fast path, and
 *       {@code OuterWrappedRenderType.wrapExactlyOnce} caching.</li>
 * </ol>
 */
public final class ShadowAndBerFixesSmokeTest {
    private static final Path DEFAULT_MC_DIR = TestPaths.minecraft();

    private static final String CIR_INT =
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final String MIXIN_MERGED_DESC =
            "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    public static void main(String[] args) throws Exception {
        Path mcDir = args.length > 0 ? Path.of(args[0]) : DEFAULT_MC_DIR;
        testRealJarBytecodeProbeContracts(mcDir);
        testRealJarPostApplyIdempotenceAndFrames(mcDir);
        testShadowGraphReuseInvariants();
        testFlatPackedFrustumFuzzParityAndLivePatchedExecution(mcDir);
        testCagedMobsAndShadowBerDistance();
        testEmfEtfCachesAndResourceLocationZeroCir(mcDir);
        testEmfIterationZeroAllocLiveExecution(mcDir);
        testXaeroFastMapLiveExecution(mcDir);
        testBlockEntityRenderBbLiveExecution(mcDir);
        System.out.println("PASS: ShadowAndBerFixesSmokeTest verified real-JAR BytecodeProbe contracts, "
                + "dependency-missing & structure-mismatch fallbacks, postApply idempotence & JVM verification "
                + "(ClassWriter(0) + COMPUTE_FRAMES + live patched execution), 50,000-case flat-frustum fuzz parity, "
                + "shadow graph reuse invalidation invariants, CagedMobs/ShadowBER distance culling, "
                + "EMF IterationContext zero-alloc, FTB+Mekalus+ETF ResourceLocation zero-CIR, "
                + "Xaero WorldMap+Minimap hot-path optimizations, and BlockEntity static-shape RenderBoundingBox caching.");
    }

    private static void testRealJarBytecodeProbeContracts(Path mcDir) throws Exception {
        // 1. Dependency-missing fallback: empty probe must safely return false without class loading.
        BytecodeProbe empty = new BytecodeProbe(name -> null);
        assertFalse(ShadowGraphReusePatcher.matches(empty), "ShadowGraphReusePatcher must fail closed on empty probe");
        assertFalse(CagedMobsShadowPatcher.matchesCagedMobs(empty), "CagedMobsShadowPatcher must fail closed on empty probe");
        assertFalse(CagedMobsShadowPatcher.matchesShadowBerDistance(empty), "ShadowBerDistance must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEmf(empty), "EMF patcher must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEmfBlockEntity(empty), "EMF BE patcher must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEmfIteration(empty), "EMF iteration patcher must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEtf(empty), "ETF patcher must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEtfRes(empty), "ETF res must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEtfApi(empty), "ETF api must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesEtfResourceLocation(empty), "ETF RL must fail closed on empty probe");
        assertFalse(EmfEtfCachePatcher.matchesOuterWrapped(empty), "OuterWrapped must fail closed on empty probe");
        assertFalse(XaeroFastMapPatcher.matchesWorldMap(empty), "Xaero WorldMap patcher must fail closed on empty probe");
        assertFalse(XaeroFastMapPatcher.matchesMinimap(empty), "Xaero Minimap patcher must fail closed on empty probe");
        assertFalse(BlockEntityRenderBbPatcher.matches(empty), "BlockEntityRenderBbPatcher must fail closed on empty probe");

        // 2. Real client JARs in the reference pack must all match.
        try (URLClassLoader loader = createRealModsClassLoader(mcDir)) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
            EmfEtfCachePatcher.resetProbeStateForTesting();
            assertTrue(ShadowGraphReusePatcher.matches(probe), "ShadowGraphReusePatcher must match real Embeddium + Mekalus JARs");
            assertTrue(CagedMobsShadowPatcher.matchesCagedMobs(probe), "CagedMobsShadowPatcher must match real CagedMobs + Mekalus JARs");
            assertTrue(CagedMobsShadowPatcher.matchesShadowBerDistance(probe), "ShadowBerDistance must match real Mekalus + MC JARs");
            assertTrue(EmfEtfCachePatcher.matchesEmfBlockEntity(probe), "EMF BE patcher must match real EMF + MC JARs");
            assertTrue(EmfEtfCachePatcher.matchesEmfIteration(probe), "EMF iteration patcher must match real EMF + MC JARs");
            assertTrue(EmfEtfCachePatcher.matchesEmf(probe), "EMF patcher must match real EMF + MC JARs");
            assertTrue(EmfEtfCachePatcher.matchesEtf(probe), "ETF patcher must match real ETF + MC JARs");
            assertTrue(EmfEtfCachePatcher.matchesEtfRes(probe), "ETF res must match real ETF JAR");
            assertTrue(EmfEtfCachePatcher.matchesEtfApi(probe), "ETF api must match real ETF JAR");
            assertTrue(EmfEtfCachePatcher.matchesEtfResourceLocation(probe), "ETF RL must match real ETF + MC JARs");
            assertTrue(EmfEtfCachePatcher.matchesOuterWrapped(probe), "OuterWrapped must match real Mekalus JAR");
            assertTrue(XaeroFastMapPatcher.matchesLeafTexture(probe), "Xaero LeafRegionTexture must match real WorldMap JAR");
            assertTrue(XaeroFastMapPatcher.matchesMapProcessor(probe), "Xaero MapProcessor must match real WorldMap JAR");
            assertTrue(XaeroFastMapPatcher.matchesBiomeColorCalculator(probe), "Xaero BiomeColorCalculator must match real WorldMap JAR");
            assertTrue(XaeroFastMapPatcher.matchesChunkClean(probe), "Xaero chunkCleanField must match real WorldMap JAR");
            assertTrue(XaeroFastMapPatcher.matchesWorldMap(probe), "Xaero WorldMap must match real WorldMap JAR");
            assertTrue(XaeroFastMapPatcher.matchesMinimap(probe), "Xaero Minimap must match real Minimap JAR");
            assertTrue(BlockEntityRenderBbPatcher.matches(probe), "BlockEntityRenderBbPatcher must match real Forge + MC JARs");

            assertTrue(probe.findMod("cagedmobs") != null, "mods.toml must discover cagedmobs");
            assertTrue(probe.findMod("entity_model_features") != null, "mods.toml must discover entity_model_features");
            assertTrue(probe.findMod("entity_texture_features") != null, "mods.toml must discover entity_texture_features");

            // 3. Structure-mismatch fallbacks: mutated targets must be rejected.
            ClassNode mutatedRegion = readClassNode(loader, ShadowGraphReusePatcher.RENDER_REGION, 0);
            findMethod(mutatedRegion, "getRenderList",
                    "()Lme/jellysquid/mods/sodium/client/render/chunk/lists/ChunkRenderList;")
                    .instructions.insert(new InsnNode(NOP));
            assertFalse(ShadowGraphReusePatcher.matches(probeWithOverride(loader, ShadowGraphReusePatcher.RENDER_REGION, mutatedRegion)),
                    "Mutated RenderRegion.getRenderList must reject ShadowGraphReusePatcher");
            assertFalse(ShadowGraphReusePatcher.patchRenderRegion(mutatedRegion),
                    "Mutated RenderRegion.getRenderList must not be patched");

            ClassNode mutatedEmf = readClassNode(loader, EmfEtfCachePatcher.EMF_MIXIN_BLOCK_ENTITY, 0);
            findMethod(mutatedEmf, "emf$getTypeString", "()Ljava/lang/String;").instructions.insert(new InsnNode(NOP));
            assertFalse(EmfEtfCachePatcher.matchesEmfBlockEntity(probeWithOverride(loader, EmfEtfCachePatcher.EMF_MIXIN_BLOCK_ENTITY, mutatedEmf)),
                    "Mutated EMF MixinBlockEntity.emf$getTypeString must reject matchesEmfBlockEntity");

            // Paired EMF iteration atomic fallback: mutating EMFAnimationEntityContext must disable LivingEntityRenderer too!
            ClassNode mutatedAnimCtx = readClassNode(loader, EmfEtfCachePatcher.EMF_ANIM_CONTEXT, 0);
            findMethod(mutatedAnimCtx, "getIterationContext",
                    "()Ltraben/entity_model_features/models/animation/EMFAnimationEntityContext$IterationContext;")
                    .instructions.insert(new InsnNode(NOP));
            BytecodeProbe mutatedEmfIterProbe = probeWithOverride(loader, EmfEtfCachePatcher.EMF_ANIM_CONTEXT, mutatedAnimCtx);
            assertFalse(EmfEtfCachePatcher.matchesEmfIteration(mutatedEmfIterProbe),
                    "Mutated EMFAnimationEntityContext.getIterationContext must reject matchesEmfIteration");
            assertTrue(EmfEtfCachePatcher.matchesEmf(mutatedEmfIterProbe),
                    "matchesEmf must still return true for BlockEntity while blocking paired iteration patch");
            ClassNode unpatchedLiving = loadLivingEntityRendererWithMergedEmf(loader, 0);
            assertFalse(EmfEtfCachePatcher.patchLivingEntityRendererEmf(unpatchedLiving),
                    "LivingEntityRenderer must NOT be patched when EMFAnimationEntityContext failed probe");
            EmfEtfCachePatcher.resetProbeStateForTesting();
            assertTrue(EmfEtfCachePatcher.matchesEmf(probe), "Restored real probe must re-enable EMF iteration");

            ClassNode mutatedLeaf = readClassNode(loader, XaeroFastMapPatcher.LEAF_TEXTURE, 0);
            MethodNode mutatedLeafPre = mutatedLeaf.methods.stream()
                    .filter(method -> method.name.equals("preUpload")).findFirst().orElseThrow();
            mutatedLeafPre.instructions.insert(new InsnNode(NOP));
            assertFalse(XaeroFastMapPatcher.matchesLeafTexture(probeWithOverride(loader, XaeroFastMapPatcher.LEAF_TEXTURE, mutatedLeaf)),
                    "Mutated LeafRegionTexture.preUpload must reject the idle shortcut");
            assertFalse(XaeroFastMapPatcher.patchLeafRegionTexture(mutatedLeaf),
                    "Changed preUpload must retain the original render loop");

            // BlockEntity already declaring getRenderBoundingBox() must reject BlockEntityRenderBbPatcher.
            ClassNode beWithBb = readClassNode(loader, BlockEntityRenderBbPatcher.BLOCK_ENTITY, 0);
            beWithBb.methods.add(new MethodNode(ACC_PUBLIC, "getRenderBoundingBox",
                    "()Lnet/minecraft/world/phys/AABB;", null, null));
            assertFalse(BlockEntityRenderBbPatcher.matches(probeWithOverride(loader, BlockEntityRenderBbPatcher.BLOCK_ENTITY, beWithBb)),
                    "BlockEntity declaring getRenderBoundingBox must reject BlockEntityRenderBbPatcher");
            assertFalse(BlockEntityRenderBbPatcher.patchBlockEntity(beWithBb),
                    "BlockEntity declaring getRenderBoundingBox must not be patched");

            ClassNode mutatedEtfUtils = readClassNode(loader, EmfEtfCachePatcher.ETF_UTILS2, 0);
            findMethod(mutatedEtfUtils, "res", "(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;")
                    .instructions.insert(new InsnNode(NOP));
            assertFalse(EmfEtfCachePatcher.matchesEtfRes(probeWithOverride(loader, EmfEtfCachePatcher.ETF_UTILS2, mutatedEtfUtils)),
                    "Mutated ETFUtils2.res must reject matchesEtfRes");

            ClassNode mutatedEtfApi = readClassNode(loader, EmfEtfCachePatcher.ETF_API, 0);
            findMethod(mutatedEtfApi, "getBlockEntityTypeToTranslationKey",
                    "(Lnet/minecraft/world/level/block/entity/BlockEntityType;)Ljava/lang/String;")
                    .instructions.insert(new InsnNode(NOP));
            assertFalse(EmfEtfCachePatcher.matchesEtfApi(probeWithOverride(loader, EmfEtfCachePatcher.ETF_API, mutatedEtfApi)),
                    "Mutated ETFApi.getBlockEntityTypeToTranslationKey must reject matchesEtfApi");

            // Mutated MixinIdentifier: injecting a PUTSTATIC side effect before the !cir.getReturnValue() check.
            ClassNode mutatedMixinId = readClassNode(loader, EmfEtfCachePatcher.ETF_MIXIN_IDENTIFIER, 0);
            MethodNode idHandler = findMethod(mutatedMixinId, "etf$illegalPathOverride",
                    "(Ljava/lang/String;L" + CIR_INT + ";)V");
            InsnList sideEffect = new InsnList();
            sideEffect.add(new InsnNode(ICONST_1));
            sideEffect.add(new FieldInsnNode(PUTSTATIC, "example/SideEffect", "flag", "Z"));
            idHandler.instructions.insert(sideEffect);
            assertFalse(EmfEtfCachePatcher.matchesEtfResourceLocation(
                            probeWithOverride(loader, EmfEtfCachePatcher.ETF_MIXIN_IDENTIFIER, mutatedMixinId)),
                    "Side-effecting ETF MixinIdentifier handler must reject matchesEtfResourceLocation");

            ClassNode mutatedOuter = readClassNode(loader, EmfEtfCachePatcher.OUTER_WRAPPED_RT, 0);
            findMethod(mutatedOuter, "wrapExactlyOnce",
                    "(Ljava/lang/String;Lnet/minecraft/client/renderer/RenderType;Lnet/minecraft/client/renderer/RenderStateShard;)"
                            + "Lnet/irisshaders/iris/layer/OuterWrappedRenderType;")
                    .instructions.insert(new InsnNode(NOP));
            assertFalse(EmfEtfCachePatcher.matchesOuterWrapped(
                            probeWithOverride(loader, EmfEtfCachePatcher.OUTER_WRAPPED_RT, mutatedOuter)),
                    "Mutated OuterWrappedRenderType.wrapExactlyOnce must reject matchesOuterWrapped");
            assertFalse(EmfEtfCachePatcher.patchOuterWrappedRenderType(mutatedOuter),
                    "Mutated OuterWrappedRenderType.wrapExactlyOnce must not be patched");
        }
    }

    private static void testRealJarPostApplyIdempotenceAndFrames(Path mcDir) throws Exception {
        try (URLClassLoader loader = createRealModsClassLoader(mcDir)) {
            int[] readerFlags = new int[]{0, ClassReader.EXPAND_FRAMES};
            for (int flags : readerFlags) {
                boolean computeOnly = (flags & ClassReader.EXPAND_FRAMES) != 0;

                // 1. RenderRegion (including delete() shadowRenderList cleanup)
                ClassNode region = readClassNode(loader, ShadowGraphReusePatcher.RENDER_REGION, flags);
                assertTrue(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.RENDER_REGION, region),
                        "RenderRegion postApply must succeed (flags=" + flags + ")");
                assertFalse(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.RENDER_REGION, region),
                        "RenderRegion postApply must be idempotent");
                MethodNode regionDelete = findMethod(region, "delete",
                        "(Lme/jellysquid/mods/sodium/client/gl/device/CommandList;)V");
                assertTrue(writesField(regionDelete, "stannum$shadowRenderList"),
                        "RenderRegion.delete must clear stannum$shadowRenderList");
                assertTrue(findMethod(region, "stannum$initShadowRenderList",
                                "()Lme/jellysquid/mods/sodium/client/render/chunk/lists/ChunkRenderList;") != null,
                        "RenderRegion must out-of-line lazy shadow ChunkRenderList allocation for inlining");
                verifyWritable(region, loader, computeOnly);

                // 2. RenderSectionManager (with Mekalus's merged shadowRenderLists field)
                ClassNode rsm = readClassNode(loader, ShadowGraphReusePatcher.SECTION_MANAGER, flags);
                rsm.fields.add(new FieldNode(ACC_PRIVATE, "shadowRenderLists",
                        "Lme/jellysquid/mods/sodium/client/render/chunk/lists/SortedRenderLists;", null, null));
                assertTrue(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.SECTION_MANAGER, rsm),
                        "RenderSectionManager postApply must succeed (flags=" + flags + ")");
                assertFalse(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.SECTION_MANAGER, rsm),
                        "RenderSectionManager postApply must be idempotent");
                MethodNode createList = findMethod(rsm, "createTerrainRenderList",
                        "(Lnet/minecraft/client/Camera;Lme/jellysquid/mods/sodium/client/render/viewport/Viewport;IZ)V");
                assertTrue(callsMethod(createList, "tryReuseShadowGraph"), "createTerrainRenderList must call tryReuseShadowGraph");
                assertTrue(callsMethod(createList, "recordShadowGraphBuilt"), "createTerrainRenderList must call recordShadowGraphBuilt");
                assertTrue(writesField(findMethod(rsm, "processChunkBuildResults", "(Ljava/util/ArrayList;)V"),
                        "stannum$shadowGraphEpoch"), "processChunkBuildResults must bump shadowGraphEpoch");
                assertFalse(writesField(findMethod(rsm, "scheduleRebuild", "(IIIZ)V"),
                        "stannum$shadowGraphEpoch"), "scheduleRebuild must NOT bump shadowGraphEpoch");
                verifyWritable(rsm, loader, computeOnly);

                // 3. BoxCuller, ReversedAdvancedShadowCullingFrustum, BoxCullingFrustum
                ClassNode boxCuller = readClassNode(loader, ShadowGraphReusePatcher.BOX_CULLER, flags);
                assertTrue(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.BOX_CULLER, boxCuller),
                        "BoxCuller postApply must succeed");
                assertFalse(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.BOX_CULLER, boxCuller),
                        "BoxCuller postApply must be idempotent");
                verifyWritable(boxCuller, loader, computeOnly);

                ClassNode revFrustum = readClassNode(loader, ShadowGraphReusePatcher.REVERSED_FRUSTUM, flags);
                assertTrue(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.REVERSED_FRUSTUM, revFrustum),
                        "ReversedAdvancedShadowCullingFrustum postApply must succeed");
                assertFalse(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.REVERSED_FRUSTUM, revFrustum),
                        "ReversedAdvancedShadowCullingFrustum postApply must be idempotent");
                verifyWritable(revFrustum, loader, computeOnly);

                ClassNode boxFrustum = readClassNode(loader, ShadowGraphReusePatcher.BOX_FRUSTUM, flags);
                assertTrue(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.BOX_FRUSTUM, boxFrustum),
                        "BoxCullingFrustum postApply must succeed");
                assertFalse(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.BOX_FRUSTUM, boxFrustum),
                        "BoxCullingFrustum postApply must be idempotent");
                verifyWritable(boxFrustum, loader, computeOnly);

                // 4. AdvancedShadowCullingFrustum (with Mekalus's merged testAab method)
                ClassNode advFrustum = loadAdvancedFrustumWithMergedTestAab(loader, flags);
                assertTrue(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.ADVANCED_FRUSTUM, advFrustum),
                        "AdvancedShadowCullingFrustum postApply must succeed");
                assertFalse(ShadowGraphReusePatcher.patchPostApply(ShadowGraphReusePatcher.ADVANCED_FRUSTUM, advFrustum),
                        "AdvancedShadowCullingFrustum postApply must be idempotent");
                MethodNode patchedTestAab = findMethod(advFrustum, "testAab", "(FFFFFF)Z");
                assertTrue(callsMethod(patchedTestAab, "testPackedPlanes"),
                        "Patched testAab must call ShadowGraphReuseCompat.testPackedPlanes");
                verifyWritable(advFrustum, loader, computeOnly);

                // 5. MobCageRenderer, ShadowRenderer, BlockEntityRenderDispatcher
                ClassNode mobCage = readClassNode(loader, CagedMobsShadowPatcher.MOB_CAGE_RENDERER, flags);
                assertTrue(CagedMobsShadowPatcher.patchPostApply(CagedMobsShadowPatcher.MOB_CAGE_RENDERER, mobCage),
                        "MobCageRenderer postApply must succeed");
                assertFalse(CagedMobsShadowPatcher.patchPostApply(CagedMobsShadowPatcher.MOB_CAGE_RENDERER, mobCage),
                        "MobCageRenderer postApply must be idempotent");
                verifyWritable(mobCage, loader, computeOnly);

                ClassNode shadowRenderer = readClassNode(loader, CagedMobsShadowPatcher.SHADOW_RENDERER, flags);
                MethodNode renderShadows = findMethod(shadowRenderer, "renderShadows",
                        "(Lnet/irisshaders/iris/mixin/LevelRendererAccessor;Lnet/minecraft/client/Camera;)V");
                int tryCatchBefore = renderShadows.tryCatchBlocks.size();
                assertTrue(CagedMobsShadowPatcher.patchPostApply(CagedMobsShadowPatcher.SHADOW_RENDERER, shadowRenderer),
                        "ShadowRenderer postApply must succeed");
                assertFalse(CagedMobsShadowPatcher.patchPostApply(CagedMobsShadowPatcher.SHADOW_RENDERER, shadowRenderer),
                        "ShadowRenderer postApply must be idempotent");
                assertTrue(renderShadows.tryCatchBlocks.size() == tryCatchBefore,
                        "ShadowRenderer patch must not add try-catch blocks to renderShadows");
                assertTrue(callsMethod(renderShadows, "renderShadowBlockEntities"),
                        "ShadowRenderer.renderShadows must redirect to renderShadowBlockEntities");
                verifyWritable(shadowRenderer, loader, computeOnly);

                ClassNode berDisp = readClassNode(loader, CagedMobsShadowPatcher.BER_DISPATCHER, flags);
                assertTrue(CagedMobsShadowPatcher.patchPostApply(CagedMobsShadowPatcher.BER_DISPATCHER, berDisp),
                        "BlockEntityRenderDispatcher postApply must succeed");
                assertFalse(CagedMobsShadowPatcher.patchPostApply(CagedMobsShadowPatcher.BER_DISPATCHER, berDisp),
                        "BlockEntityRenderDispatcher postApply must be idempotent");
                verifyWritable(berDisp, loader, computeOnly);

                // 6. BlockEntity (with EMF merged emf$getTypeString), ETFUtils2, ETFApi, OuterWrappedRenderType
                ClassNode beNode = readClassNode(loader, EmfEtfCachePatcher.BLOCK_ENTITY, flags);
                ClassNode emfMixin = readClassNode(loader, EmfEtfCachePatcher.EMF_MIXIN_BLOCK_ENTITY, flags);
                MethodNode mergedEmf = cloneMethodWithRemappedOwner(
                        findMethod(emfMixin, "emf$getTypeString", "()Ljava/lang/String;"),
                        EmfEtfCachePatcher.EMF_MIXIN_BLOCK_ENTITY.replace('.', '/'),
                        EmfEtfCachePatcher.BLOCK_ENTITY.replace('.', '/'));
                beNode.methods.add(mergedEmf);
                assertTrue(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.BLOCK_ENTITY, beNode),
                        "BlockEntity emf$getTypeString postApply must succeed");
                assertFalse(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.BLOCK_ENTITY, beNode),
                        "BlockEntity emf$getTypeString postApply must be idempotent");
                assertTrue(callsMethod(mergedEmf, "cachedBlockEntityTypeString"),
                        "Patched emf$getTypeString must delegate to cachedBlockEntityTypeString");
                verifyWritable(beNode, loader, computeOnly);

                ClassNode etfUtils = readClassNode(loader, EmfEtfCachePatcher.ETF_UTILS2, flags);
                assertTrue(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.ETF_UTILS2, etfUtils),
                        "ETFUtils2 postApply must succeed");
                assertFalse(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.ETF_UTILS2, etfUtils),
                        "ETFUtils2 postApply must be idempotent");
                verifyWritable(etfUtils, loader, computeOnly);

                ClassNode etfApi = readClassNode(loader, EmfEtfCachePatcher.ETF_API, flags);
                assertTrue(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.ETF_API, etfApi),
                        "ETFApi postApply must succeed");
                assertFalse(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.ETF_API, etfApi),
                        "ETFApi postApply must be idempotent");
                verifyWritable(etfApi, loader, computeOnly);

                ClassNode outerWrapped = readClassNode(loader, EmfEtfCachePatcher.OUTER_WRAPPED_RT, flags);
                assertTrue(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.OUTER_WRAPPED_RT, outerWrapped),
                        "OuterWrappedRenderType postApply must succeed");
                assertFalse(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.OUTER_WRAPPED_RT, outerWrapped),
                        "OuterWrappedRenderType postApply must be idempotent");
                verifyWritable(outerWrapped, loader, computeOnly);

                // 7. EMFAnimationEntityContext + LivingEntityRenderer (paired zero-alloc IterationContext)
                EmfEtfCachePatcher.resetProbeStateForTesting();
                ClassNode animCtx = readClassNode(loader, EmfEtfCachePatcher.EMF_ANIM_CONTEXT, flags);
                assertTrue(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.EMF_ANIM_CONTEXT, animCtx),
                        "EMFAnimationEntityContext postApply must succeed");
                assertFalse(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.EMF_ANIM_CONTEXT, animCtx),
                        "EMFAnimationEntityContext postApply must be idempotent");
                verifyWritable(animCtx, loader, computeOnly);

                ClassNode livingRenderer = loadLivingEntityRendererWithMergedEmf(loader, flags);
                assertTrue(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.LIVING_ENTITY_RENDERER, livingRenderer),
                        "LivingEntityRenderer EMF postApply must succeed");
                assertFalse(EmfEtfCachePatcher.patchPostApply(EmfEtfCachePatcher.LIVING_ENTITY_RENDERER, livingRenderer),
                        "LivingEntityRenderer EMF postApply must be idempotent");
                verifyWritable(livingRenderer, loader, computeOnly);

                // 8. Xaero WorldMap + Minimap (all 7 target classes)
                String[] xaeroTargets = new String[]{
                        XaeroFastMapPatcher.LEAF_TEXTURE,
                        XaeroFastMapPatcher.MAP_PROCESSOR,
                        XaeroFastMapPatcher.WM_HIGHLIGHTER,
                        XaeroFastMapPatcher.MM_HIGHLIGHTER,
                        XaeroFastMapPatcher.BIOME_COLOR_CALC,
                        XaeroFastMapPatcher.MAP_WRITER,
                        XaeroFastMapPatcher.WM_CORE
                };
                for (String targetName : xaeroTargets) {
                    ClassNode xNode = readClassNode(loader, targetName, flags);
                    assertTrue(XaeroFastMapPatcher.patchPostApply(targetName, xNode),
                            "Xaero postApply must succeed on " + targetName + " (flags=" + flags + ")");
                    assertFalse(XaeroFastMapPatcher.patchPostApply(targetName, xNode),
                            "Xaero postApply must be idempotent on " + targetName);
                    verifyWritable(xNode, loader, computeOnly);
                }

                // 9. Forge BlockEntity static-shape getRenderBoundingBox cache
                ClassNode forgeBe = readClassNode(loader, BlockEntityRenderBbPatcher.BLOCK_ENTITY, flags);
                assertTrue(BlockEntityRenderBbPatcher.patchPostApply(BlockEntityRenderBbPatcher.BLOCK_ENTITY, forgeBe),
                        "BlockEntityRenderBbPatcher postApply must succeed (flags=" + flags + ")");
                assertFalse(BlockEntityRenderBbPatcher.patchPostApply(BlockEntityRenderBbPatcher.BLOCK_ENTITY, forgeBe),
                        "BlockEntityRenderBbPatcher postApply must be idempotent");
                verifyWritable(forgeBe, loader, computeOnly);
            }
        }
    }

    private static void testShadowGraphReuseInvariants() {
        Object worldA = new Object();
        Object worldB = new Object();
        Object shadowListsA = new Object();
        Object shadowListsB = new Object();
        ShadowGraphReuseCompat.ManagerState state = new ShadowGraphReuseCompat.ManagerState();
        // 20-RD scenario with 8-chunk shadow distance (128 blocks): effectiveDist must anchor to 128, NOT 320!
        ShadowGraphReuseCompat.Snapshot base = new ShadowGraphReuseCompat.Snapshot(
                worldA, shadowListsA, false, 20, 8, 8, 42L,
                1, String.class, 128.0D, -1.0D,
                10, 4, -3,
                165.25D, 68.0D, -42.5D,
                359.90F, 12.0F,
                1.0F, 1.732F, -1.0001F, -0.1F,
                0.0F, 0.8F, 0.6F);

        assertTrue(Math.abs(ShadowGraphReuseCompat.effectiveShadowDistanceBlocks(base) - 128.0D) < 1e-6D,
                "Effective shadow distance at RD=20 with 128-block shadow frustum must anchor to 128, not 320");

        // Fresh empty state cannot reuse.
        assertFalse(ShadowGraphReuseCompat.canReuse(state, base, 10), "Empty state must not reuse");

        // Store snapshot and verify exact still-frame reuse up to maxReuses (10), then refresh on 11th.
        ShadowGraphReuseCompat.storeSnapshot(state, base);
        for (int i = 0; i < 10; i++) {
            assertTrue(ShadowGraphReuseCompat.canReuse(state, base, 10), "Still frame #" + i + " must reuse");
        }
        assertFalse(ShadowGraphReuseCompat.canReuse(state, base, 10), "11th consecutive still frame must force periodic refresh");

        // At RD=20 this step fits the real shadow box budget, but would miss using 320 blocks.
        ShadowGraphReuseCompat.storeSnapshot(state, base);
        ShadowGraphReuseCompat.Snapshot walkStep = new ShadowGraphReuseCompat.Snapshot(
                worldA, shadowListsA, false, 20, 8, 8, 42L,
                1, String.class, 128.0D, -1.0D,
                10, 4, -3,
                165.52D, 68.0D, -42.5D,
                0.10F, 12.0F,
                1.0F, 1.732F, -1.0001F, -0.1F,
                0.0F, 0.8F, 0.6F);
        for (int i = 0; i < 4; i++) {
            assertTrue(ShadowGraphReuseCompat.canReuse(state, walkStep, 10),
                    "20-RD walking + 0.20 deg yaw wraparound frame #" + i + " must reuse");
        }
        assertFalse(ShadowGraphReuseCompat.canReuse(state, walkStep, 10),
                "Moving shadow graph must enforce 4-frame safety cap and refresh on 5th frame");

        // Immediate invalidations:
        ShadowGraphReuseCompat.storeSnapshot(state, base);
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withEpoch(base, 43L), 10), "Chunk epoch bump must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withWorld(base, worldB), 10), "World change must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withShadowLists(base, shadowListsB), 10),
                "shadowRenderLists replacement must invalidate immediately");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withSpectator(base, true), 10),
                "Spectator mode toggle must invalidate immediately");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withRenderDist(base, 14), 10), "Render distance change must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withShadowDist(base, 6), 10), "Shadow distance change must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withFrustumClass(base, Integer.class), 10), "Frustum class change must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withPrimaryMaxDist(base, 96.0D), 10), "Box distance change must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withSectionX(base, 11), 10), "SectionPos crossing must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withCamX(base, 165.61D), 10), "Move > 0.35 blocks must invalidate");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withYaw(base, 0.40F), 10), "Yaw delta > 0.45 deg must invalidate");
        ShadowGraphReuseCompat.Snapshot wideShadow = new ShadowGraphReuseCompat.Snapshot(
                worldA, shadowListsA, false, 20, 16, 16, 42L,
                1, String.class, 256.0D, -1.0D,
                10, 4, -3,
                165.25D, 68.0D, -42.5D,
                0.0F, 12.0F,
                1.0F, 1.732F, -1.0001F, -0.1F,
                0.0F, 0.8F, 0.6F);
        ShadowGraphReuseCompat.storeSnapshot(state, wideShadow);
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withYaw(withCamX(wideShadow, 165.52D), 0.20F), 10),
                "Combined shift 0.27 + 256*rad(0.20) exceeds the original 0.85 block budget");
        ShadowGraphReuseCompat.storeSnapshot(state, base);
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withProjM00(base, 1.01F), 10), "FOV/projection change must invalidate");

        // Sun shift by ~0.25 degrees (cos(0.25 deg) = 0.999990 < 0.999998) must invalidate.
        double angle = Math.toRadians(0.25D);
        float newSunY = (float) (0.8D * Math.cos(angle) - 0.6D * Math.sin(angle));
        float newSunZ = (float) (0.8D * Math.sin(angle) + 0.6D * Math.cos(angle));
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withSun(base, 0.0F, newSunY, newSunZ), 10),
                "Sun direction shift (dot < 0.999998) must invalidate");

        // Box-only frustum (kind=3) does not depend on camera look direction, so large rotation still reuses.
        ShadowGraphReuseCompat.Snapshot boxSnap = new ShadowGraphReuseCompat.Snapshot(
                worldA, shadowListsA, false, 20, 8, 8, 42L,
                3, Object.class, 128.0D, -1.0D,
                10, 4, -3,
                165.25D, 68.0D, -42.5D,
                0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        ShadowGraphReuseCompat.storeSnapshot(state, boxSnap);
        assertTrue(ShadowGraphReuseCompat.canReuse(state, withYaw(boxSnap, 135.0F), 10),
                "BoxCullingFrustum must reuse during pure camera rotation");
        assertFalse(ShadowGraphReuseCompat.canReuse(state, withCamX(boxSnap, 165.61D), 10),
                "BoxCullingFrustum must still invalidate on > 0.35 block move");

        // State invalidate() clears validity immediately.
        ShadowGraphReuseCompat.invalidateState(state);
        assertFalse(ShadowGraphReuseCompat.canReuse(state, boxSnap, 10), "Explicit invalidateState must prevent reuse");
    }

    private static void testFlatPackedFrustumFuzzParityAndLivePatchedExecution(Path mcDir) throws Exception {
        // 1. 50,000-case fuzz parity against exact AdvancedShadowCullingFrustum.checkCornerVisibility formula.
        SplittableRandom rng = new SplittableRandom(0x5AAD0F1234L);
        int totalTested = 0;
        for (int planeCount : new int[]{0, 4, 6, 8, 10, 12}) {
            Vector4f[] planes = new Vector4f[Math.max(planeCount, 12)];
            for (int i = 0; i < planeCount; i++) {
                float x = (float) (rng.nextDouble() * 2.0D - 1.0D);
                float y = (float) (rng.nextDouble() * 2.0D - 1.0D);
                float z = (float) (rng.nextDouble() * 2.0D - 1.0D);
                float w = (float) (rng.nextDouble() * 256.0D - 64.0D);
                planes[i] = new Vector4f(x, y, z, w);
            }
            float[] packed = ShadowGraphReuseCompat.packPlanes(planes, planeCount);
            assertTrue(packed != null && packed.length == planeCount * 4, "packPlanes length mismatch");

            int lastReject = 0;
            int casesPerSet = 8500;
            for (int c = 0; c < casesPerSet; c++) {
                float minX = (float) (rng.nextDouble() * 400.0D - 200.0D);
                float minY = (float) (rng.nextDouble() * 400.0D - 200.0D);
                float minZ = (float) (rng.nextDouble() * 400.0D - 200.0D);
                float maxX = minX + (float) (rng.nextDouble() * 32.0D);
                float maxY = minY + (float) (rng.nextDouble() * 32.0D);
                float maxZ = minZ + (float) (rng.nextDouble() * 32.0D);

                boolean expected = referenceCheckCornerVisibility(planes, planeCount, minX, minY, minZ, maxX, maxY, maxZ) > 0;
                int res = ShadowGraphReuseCompat.testPackedPlanes(
                        packed, packed.length, lastReject, minX, minY, minZ, maxX, maxY, maxZ);
                boolean actual = res < 0;
                lastReject = res >= 0 ? res : 0;
                if (expected != actual) {
                    throw new AssertionError("Flat-packed frustum mismatch on case " + c
                            + " (planeCount=" + planeCount + "): expected=" + expected + " actual=" + actual);
                }
                totalTested++;
            }
        }
        assertTrue(totalTested >= 50000, "Must fuzz at least 50,000 AABBs");

        // 2. extractExactBoxMaxDist edge cases.
        assertTrue(ShadowGraphReuseCompat.extractExactBoxMaxDist(null) == ShadowGraphReuseCompat.BOX_DIST_NONE,
                "null boxCuller must map to BOX_DIST_NONE");
        assertTrue(ShadowGraphReuseCompat.extractExactBoxMaxDist(new Object()) == ShadowGraphReuseCompat.BOX_DIST_FALLBACK,
                "unpatched object must map to BOX_DIST_FALLBACK");
        ShadowGraphReuseCompat.BoxCullerAccess exact = () -> 128.0D;
        assertTrue(ShadowGraphReuseCompat.extractExactBoxMaxDist(exact) == 128.0F,
                "exact float double 128.0 must extract directly");
        ShadowGraphReuseCompat.BoxCullerAccess inexact = () -> 128.1D;
        assertTrue(ShadowGraphReuseCompat.extractExactBoxMaxDist(inexact) == ShadowGraphReuseCompat.BOX_DIST_FALLBACK,
                "inexact float double 128.1 must fall back to BoxCuller.isCulledSodium");

        // 3. Live JVM execution of the REAL bytecode-patched BoxCuller + AdvancedShadowCullingFrustum!
        try (URLClassLoader jarLoader = createRealModsClassLoader(mcDir)) {
            ClassNode boxNode = readClassNode(jarLoader, ShadowGraphReusePatcher.BOX_CULLER, 0);
            ClassNode advNode = loadAdvancedFrustumWithMergedTestAab(jarLoader, 0);
            assertTrue(ShadowGraphReusePatcher.patchBoxCuller(boxNode), "BoxCuller patch failed");
            assertTrue(ShadowGraphReusePatcher.patchAdvancedFrustum(advNode), "AdvancedFrustum patch failed");

            byte[] boxBytes = writeBytes(boxNode, jarLoader, true);
            byte[] advBytes = writeBytes(advNode, jarLoader, true);

            Map<String, byte[]> overrides = new HashMap<>();
            overrides.put(ShadowGraphReusePatcher.BOX_CULLER, boxBytes);
            overrides.put(ShadowGraphReusePatcher.ADVANCED_FRUSTUM, advBytes);
            OverridingClassLoader liveLoader = new OverridingClassLoader(
                    ShadowAndBerFixesSmokeTest.class.getClassLoader(), overrides);

            Class<?> liveBoxClass = liveLoader.loadClass(ShadowGraphReusePatcher.BOX_CULLER);
            Class<?> liveAdvClass = liveLoader.loadClass(ShadowGraphReusePatcher.ADVANCED_FRUSTUM);
            Constructor<?> boxCtor = liveBoxClass.getConstructor(double.class);
            Constructor<?> advCtor = liveAdvClass.getConstructor(
                    Matrix4f.class, Matrix4f.class, Vector3f.class, liveBoxClass);
            Method testAab = liveAdvClass.getMethod("testAab",
                    float.class, float.class, float.class, float.class, float.class, float.class);
            Method checkCorner = liveAdvClass.getDeclaredMethod("checkCornerVisibility",
                    float.class, float.class, float.class, float.class, float.class, float.class);
            checkCorner.setAccessible(true);
            Method isCulledSodium = liveBoxClass.getMethod("isCulledSodium",
                    double.class, double.class, double.class, double.class, double.class, double.class);

            Object boxExact = boxCtor.newInstance(96.0D);
            Object boxInexact = boxCtor.newInstance(96.1D);
            Matrix4f mv = new Matrix4f().lookAt(0.0F, 64.0F, 0.0F, 10.0F, 60.0F, -15.0F, 0.0F, 1.0F, 0.0F);
            Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70.0D), 16.0F / 9.0F, 0.05F, 256.0F);
            Vector3f sun = new Vector3f(0.3F, 0.85F, 0.43F).normalize();

            for (Object box : new Object[]{boxExact, boxInexact, null}) {
                Object frustum = advCtor.newInstance(mv, proj, sun, box);
                assertTrue(frustum instanceof ShadowGraphReuseCompat.AdvancedFrustumAccess,
                        "Patched AdvancedShadowCullingFrustum must implement AdvancedFrustumAccess");
                for (int i = 0; i < 1000; i++) {
                    float minX = (float) (rng.nextDouble() * 300.0D - 150.0D);
                    float minY = (float) (rng.nextDouble() * 300.0D - 150.0D);
                    float minZ = (float) (rng.nextDouble() * 300.0D - 150.0D);
                    float maxX = minX + 18.25F;
                    float maxY = minY + 18.25F;
                    float maxZ = minZ + 18.25F;

                    boolean culledByBox = box != null && (boolean) isCulledSodium.invoke(
                            box, (double) minX, (double) minY, (double) minZ,
                            (double) maxX, (double) maxY, (double) maxZ);
                    boolean expected = !culledByBox
                            && ((int) checkCorner.invoke(frustum, minX, minY, minZ, maxX, maxY, maxZ)) > 0;
                    boolean actual = (boolean) testAab.invoke(frustum, minX, minY, minZ, maxX, maxY, maxZ);
                    if (expected != actual) {
                        throw new AssertionError("Live patched AdvancedShadowCullingFrustum.testAab mismatch (box="
                                + box + "): expected=" + expected + " actual=" + actual);
                    }
                }
            }
        }
    }

    private static void testCagedMobsAndShadowBerDistance() {
        // Outside shadow pass, Caged Mobs rendering must NOT be skipped.
        assertFalse(CagedMobsShadowCompat.shouldSkipCagedMobRender(),
                "Caged Mobs must never be skipped outside shadow pass");

        // Shadow BER distance culling logic:
        StubBlockEntity near = new StubBlockEntity(new BlockPos(20, 64, 0), new AABB(20, 64, 0, 21, 65, 1));
        StubBlockEntity paddingEdge = new StubBlockEntity(new BlockPos(33, 64, 0), new AABB(33, 64, 0, 34, 65, 1));
        StubBlockEntity farNormal = new StubBlockEntity(new BlockPos(50, 64, 0), new AABB(50, 64, 0, 51, 65, 1));
        StubBlockEntity farHuge = new StubBlockEntity(new BlockPos(50, 64, 0), new AABB(25, 64, 0, 55, 70, 5));
        StubBlockEntity farBeacon = new StubBlockEntity(new BlockPos(90, 64, 0), IForgeBlockEntity.INFINITE_EXTENT_AABB);

        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(near, 32.0D, 0.0D, 64.0D, 0.0D),
                "Near BE within maxDist must not be culled");
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(paddingEdge, 32.0D, 0.0D, 64.0D, 0.0D),
                "BE within maxDist + 1.0 padding must not be culled");
        assertTrue(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farNormal, 32.0D, 0.0D, 64.0D, 0.0D),
                "Far 1-block BE beyond maxDist must be culled");
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farHuge, 32.0D, 0.0D, 64.0D, 0.0D),
                "Large multi-block BE whose render AABB overlaps shadow distance must not be culled");
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farBeacon, 32.0D, 0.0D, 64.0D, 0.0D),
                "Infinite-extent BE (beacon) must never be culled");

        // Active window lifecycle:
        CagedMobsShadowCompat.beginShadowBlockEntityDistance(false, 64.0F, 1.0F, 0.5F, 0.0D, 64.0D, 0.0D);
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farNormal),
                "hasEntityFrustum=false must keep distance culling inactive");

        CagedMobsShadowCompat.beginShadowBlockEntityDistance(true, 64.0F, 1.0F, 1.0F, 0.0D, 64.0D, 0.0D);
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farNormal),
                "multiplier >= 1.0 must keep distance culling inactive");

        CagedMobsShadowCompat.beginShadowBlockEntityDistance(true, 64.0F, 1.0F, 0.5F, 0.0D, 64.0D, 0.0D);
        assertTrue(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farNormal),
                "Active multiplier=0.5 (maxDist=32) must cull BE at distance 50");
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(near),
                "Active multiplier=0.5 (maxDist=32) must keep BE at distance 20");

        CagedMobsShadowCompat.endShadowBlockEntityDistance();
        assertFalse(CagedMobsShadowCompat.shouldCullShadowBlockEntity(farNormal),
                "endShadowBlockEntityDistance must clear active culling window");
    }

    private static void testEmfEtfCachesAndResourceLocationZeroCir(Path mcDir) throws Exception {
        EmfEtfCacheCompat.clearCachesForTesting();

        // 1. EMF BlockEntityType.toString() cache: exact value, same String identity, NPE on null.
        AtomicInteger toStringCalls = new AtomicInteger();
        Object fakeType = new Object() {
            @Override
            public String toString() {
                toStringCalls.incrementAndGet();
                return "net.minecraft.world.level.block.entity.BlockEntityType@12345";
            }
        };
        String s1 = EmfEtfCacheCompat.cachedBlockEntityTypeString(fakeType);
        String s2 = EmfEtfCacheCompat.cachedBlockEntityTypeString(fakeType);
        assertTrue(s1 == s2, "cachedBlockEntityTypeString must return identical cached String instance");
        assertTrue(toStringCalls.get() == 1, "toString() must be called exactly once per type");
        boolean threwNpe = false;
        try {
            EmfEtfCacheCompat.cachedBlockEntityTypeString(null);
        } catch (NullPointerException expected) {
            threwNpe = true;
        }
        assertTrue(threwNpe, "cachedBlockEntityTypeString(null) must preserve NullPointerException semantics");

        // 2. ETFUtils2.res(String) & res(String, String) caches + invalid exception preservation.
        ResourceLocation r1 = EmfEtfCacheCompat.cachedRes("minecraft:textures/entity/zombie/zombie.png");
        ResourceLocation r2 = EmfEtfCacheCompat.cachedRes("minecraft:textures/entity/zombie/zombie.png");
        assertTrue(r1 == r2, "cachedRes(String) must return cached ResourceLocation identity on hit");
        ResourceLocation r3 = EmfEtfCacheCompat.cachedRes("minecraft", "textures/entity/creeper/creeper.png");
        ResourceLocation r4 = EmfEtfCacheCompat.cachedRes("minecraft", "textures/entity/creeper/creeper.png");
        assertTrue(r3 == r4, "cachedRes(String, String) must return cached ResourceLocation identity on hit");

        boolean threwInvalid1 = false;
        try {
            EmfEtfCacheCompat.cachedRes("minecraft:INVALID_UPPER");
        } catch (ResourceLocationException expected) {
            threwInvalid1 = true;
        }
        assertTrue(threwInvalid1, "cachedRes(String) must still throw ResourceLocationException on illegal path");

        boolean threwInvalid2 = false;
        try {
            EmfEtfCacheCompat.cachedRes("minecraft", "INVALID_UPPER");
        } catch (ResourceLocationException expected) {
            threwInvalid2 = true;
        }
        assertTrue(threwInvalid2, "cachedRes(String, String) must still throw ResourceLocationException on illegal path");

        // 3. Live JVM execution of patched ETFUtils2, OuterWrappedRenderType, and ResourceLocation.m_135841_!
        assertTrue(EmfEtfCacheCompat.cachedBlockEntityTranslationKey(null) == null,
                "cachedBlockEntityTranslationKey(null) must return null");

        try (URLClassLoader jarLoader = createRealModsClassLoader(mcDir)) {
            // 3a. Live patched ETFUtils2.res(String) & res(String, String)
            ClassNode etfUtilsNode = readClassNode(jarLoader, EmfEtfCachePatcher.ETF_UTILS2, 0);
            assertTrue(EmfEtfCachePatcher.patchEtfUtilsRes(etfUtilsNode), "ETFUtils2 patch failed");
            Map<String, byte[]> etfOverrides = new HashMap<>();
            etfOverrides.put(EmfEtfCachePatcher.ETF_UTILS2, writeBytes(etfUtilsNode, jarLoader, true));
            OverridingClassLoader etfLoader = new OverridingClassLoader(jarLoader, etfOverrides);
            Class<?> liveEtfUtils = etfLoader.loadClass(EmfEtfCachePatcher.ETF_UTILS2);
            Method res1 = liveEtfUtils.getMethod("res", String.class);
            Method res2 = liveEtfUtils.getMethod("res", String.class, String.class);
            assertTrue(res1.invoke(null, "minecraft:textures/entity/zombie/zombie.png") == r1,
                    "Live patched ETFUtils2.res(String) must hit EmfEtfCacheCompat cache");
            assertTrue(res2.invoke(null, "minecraft", "textures/entity/creeper/creeper.png") == r3,
                    "Live patched ETFUtils2.res(String, String) must hit EmfEtfCacheCompat cache");

            // 3b. Live patched OuterWrappedRenderType.wrapExactlyOnce (with stripped RenderType.<clinit>
            //     so offline JVM tests do not require Forge Bootstrap / OpenGL).
            ClassNode rtNode = readClassNode(jarLoader, "net.minecraft.client.renderer.RenderType", 0);
            rtNode.methods.removeIf(m -> (m.access & ACC_STATIC) != 0);
            ClassNode rssNode = readClassNode(jarLoader, "net.minecraft.client.renderer.RenderStateShard", 0);
            rssNode.methods.removeIf(m -> (m.access & ACC_STATIC) != 0);

            ClassNode outerNode = readClassNode(jarLoader, EmfEtfCachePatcher.OUTER_WRAPPED_RT, 0);
            assertTrue(EmfEtfCachePatcher.patchOuterWrappedRenderType(outerNode),
                    "OuterWrappedRenderType patch failed");

            Map<String, byte[]> outerOverrides = new HashMap<>();
            outerOverrides.put("net.minecraft.client.renderer.RenderType", writeBytes(rtNode, jarLoader, true));
            outerOverrides.put("net.minecraft.client.renderer.RenderStateShard", writeBytes(rssNode, jarLoader, true));
            outerOverrides.put("net.irisshaders.batchedentityrendering.impl.WrappableRenderType",
                    writeBytes(readClassNode(jarLoader, "net.irisshaders.batchedentityrendering.impl.WrappableRenderType", 0), jarLoader, false));
            outerOverrides.put(EmfEtfCachePatcher.OUTER_WRAPPED_RT, writeBytes(outerNode, jarLoader, true));
            outerOverrides.put(EmfEtfCacheCompat.class.getName(), readOwnClassBytes(EmfEtfCacheCompat.class));
            outerOverrides.put(EmfEtfCacheCompat.class.getName() + "$Res1Entry",
                    readOwnClassBytesByName(EmfEtfCacheCompat.class.getName() + "$Res1Entry"));
            outerOverrides.put(EmfEtfCacheCompat.class.getName() + "$Res2Entry",
                    readOwnClassBytesByName(EmfEtfCacheCompat.class.getName() + "$Res2Entry"));
            outerOverrides.put(EmfEtfCacheCompat.class.getName() + "$OuterWrapBridge",
                    readOwnClassBytesByName(EmfEtfCacheCompat.class.getName() + "$OuterWrapBridge"));
            outerOverrides.put(EmfEtfCacheCompat.class.getName() + "$OuterWrapBridge$WrapEntry",
                    readOwnClassBytesByName(EmfEtfCacheCompat.class.getName() + "$OuterWrapBridge$WrapEntry"));
            outerOverrides.put(StubRenderType.class.getName(), readOwnClassBytes(StubRenderType.class));
            outerOverrides.put(StubShard.class.getName(), readOwnClassBytes(StubShard.class));
            OverridingClassLoader outerLoader = new OverridingClassLoader(
                    ShadowAndBerFixesSmokeTest.class.getClassLoader(), outerOverrides);

            Class<?> liveRtClass = outerLoader.loadClass("net.minecraft.client.renderer.RenderType");
            Class<?> liveRssClass = outerLoader.loadClass("net.minecraft.client.renderer.RenderStateShard");
            Class<?> liveOuterClass = outerLoader.loadClass(EmfEtfCachePatcher.OUTER_WRAPPED_RT);
            Object baseRt = outerLoader.loadClass(StubRenderType.class.getName())
                    .getDeclaredConstructor(String.class, boolean.class).newInstance("test:base", false);
            Constructor<?> shardCtor = outerLoader.loadClass(StubShard.class.getName())
                    .getDeclaredConstructor(String.class);
            Object extraA = shardCtor.newInstance("test:a");
            Object extraB = shardCtor.newInstance("test:b");

            Method wrapOnce = liveOuterClass.getMethod("wrapExactlyOnce", String.class, liveRtClass, liveRssClass);
            Method unwrap = liveOuterClass.getMethod("unwrap");
            Object w1 = wrapOnce.invoke(null, "iris:entity", baseRt, extraA);
            Object w2 = wrapOnce.invoke(null, "iris:entity", baseRt, extraA);
            Object wUnwrapped = wrapOnce.invoke(null, "iris:entity", w1, extraA);
            Object wDiffExtra = wrapOnce.invoke(null, "iris:entity", baseRt, extraB);
            Object wDiffName = wrapOnce.invoke(null, "iris:block_entity", baseRt, extraA);
            assertTrue(w1 == w2, "Live patched OuterWrappedRenderType.wrapExactlyOnce must return cached instance");
            assertTrue(wUnwrapped == w1, "wrapExactlyOnce must unwrap nested OuterWrappedRenderType once and hit cache");
            assertTrue(wDiffExtra != w1 && unwrap.invoke(wDiffExtra) == baseRt,
                    "wrapExactlyOnce must differentiate distinct RenderStateShard extras");
            assertTrue(wDiffName != w1 && unwrap.invoke(wDiffName) == baseRt,
                    "wrapExactlyOnce must differentiate distinct wrapper names");

            // 3c. Real ResourceLocation with ETF RETURN CIR + FTB Library HEAD CIR + Oculus/Mekalus HEAD CIR!
            ClassNode rlNode = buildResourceLocationWithEtfCir(jarLoader, false, false);
            assertTrue(EmfEtfCachePatcher.patchResourceLocationValidPath(rlNode),
                    "patchResourceLocationValidPath must patch real ResourceLocation + ETF CIR");
            assertFalse(EmfEtfCachePatcher.patchResourceLocationValidPath(rlNode),
                    "patchResourceLocationValidPath must be idempotent");
            byte[] rlBytes = writeBytes(rlNode, jarLoader, true);

            // Foreign mod also injecting at RETURN must safely reject patching!
            ClassNode rlWithForeign = buildResourceLocationWithEtfCir(jarLoader, true, false);
            assertFalse(EmfEtfCachePatcher.patchResourceLocationValidPath(rlWithForeign),
                    "ResourceLocation with foreign mod handler at RETURN must NOT be patched");

            // Full 1.6.8 stack: FTB Library + Mekalus HEAD CIR on all 4 methods + ETF RETURN CIR on m_135841_!
            ClassNode rlFull = buildResourceLocationWithEtfCir(jarLoader, false, true);
            assertTrue(EmfEtfCachePatcher.patchResourceLocationValidPath(rlFull),
                    "patchResourceLocationValidPath must patch full FTB + Mekalus + ETF ResourceLocation");
            assertFalse(EmfEtfCachePatcher.patchResourceLocationValidPath(rlFull),
                    "patchResourceLocationValidPath must be idempotent on full FTB + Mekalus + ETF ResourceLocation");
            assertTrue(countNewType(findMethod(rlFull, "m_135841_", "(Ljava/lang/String;)Z"), CIR_INT) == 1,
                    "Patched m_135841_ must only keep the single return-false ETF CIR");
            assertTrue(countNewType(findMethod(rlFull, "m_135843_", "(Ljava/lang/String;)Z"), CIR_INT) == 0,
                    "Patched m_135843_ must have 0 CIR allocations");
            assertTrue(countNewType(findMethod(rlFull, "m_135828_", "(C)Z"), CIR_INT) == 0,
                    "Patched m_135828_ must have 0 CIR allocations");
            assertTrue(countNewType(findMethod(rlFull, "m_135835_", "(C)Z"), CIR_INT) == 0,
                    "Patched m_135835_ must have 0 CIR allocations");
            byte[] rlFullBytes = writeBytes(rlFull, jarLoader, true);

            // Load and execute the full FTB + Mekalus + ETF patched ResourceLocation in an isolated classloader!
            Map<String, byte[]> overrides = new HashMap<>();
            overrides.put(EmfEtfCachePatcher.RESOURCE_LOCATION, rlFullBytes);
            OverridingClassLoader liveLoader = new OverridingClassLoader(jarLoader, overrides);
            Class<?> liveRl = liveLoader.loadClass(EmfEtfCachePatcher.RESOURCE_LOCATION);
            Class<?> ftbStringUtils = liveLoader.loadClass("dev.ftb.mods.ftblibrary.util.StringUtils");
            Field ftbIgnoreField = ftbStringUtils.getField("ignoreResourceLocationErrors");
            Method isValidPath = liveRl.getMethod("m_135841_", String.class);
            Method isValidNs = liveRl.getMethod("m_135843_", String.class);
            Method validPathChar = liveRl.getMethod("m_135828_", char.class);
            Method validNsChar = liveRl.getMethod("m_135835_", char.class);

            ftbIgnoreField.setBoolean(null, false);
            EtfProbe.calls.set(0);
            EtfProbe.overrideToTrue.set(true);
            assertTrue((boolean) isValidPath.invoke(null, "textures/entity/zombie.png"),
                    "Valid path must return true");
            assertTrue(EtfProbe.calls.get() == 0,
                    "Valid path must bypass ETF CIR handler completely (0 CIR allocations!)");
            assertTrue((boolean) isValidPath.invoke(null, "textures/entity/UpperAllowedByIris.png"),
                    "Uppercase path must return true via inlined iris$allowInvalidPaths without invoking ETF");
            assertTrue(EtfProbe.calls.get() == 0,
                    "Iris-allowed uppercase path must still have 0 ETF CIR calls");
            assertFalse((boolean) isValidPath.invoke(null, "DUMMY"),
                    "DUMMY must be blocked by inlined iris$blockDUMMY when FTB ignore flag is false");
            assertTrue(EtfProbe.calls.get() == 0,
                    "DUMMY short-circuit must bypass ETF RETURN CIR");

            assertTrue((boolean) isValidPath.invoke(null, "textures/entity/Illegal Space.png"),
                    "Illegal space path must still invoke ETF handler and allow override to true");
            assertTrue(EtfProbe.calls.get() == 1,
                    "Illegal path must invoke ETF handler exactly once");

            EtfProbe.overrideToTrue.set(false);
            assertFalse((boolean) isValidPath.invoke(null, "textures/entity/Illegal Space.png"),
                    "Illegal path without ETF override must still return false");
            assertTrue(EtfProbe.calls.get() == 2,
                    "Illegal path must still invoke ETF handler when override disabled");

            assertTrue((boolean) isValidNs.invoke(null, "minecraft"), "Valid namespace must return true");
            assertFalse((boolean) isValidNs.invoke(null, "BAD_NS"), "Invalid namespace must return false");
            assertTrue((boolean) validPathChar.invoke(null, 'A'), "iris$allowInvalidPaths must allow 'A'");
            assertFalse((boolean) validNsChar.invoke(null, 'A'), "validNamespaceChar must reject 'A'");

            // Flip FTB ignoreResourceLocationErrors=true and verify exact FTB-before-Iris order!
            ftbIgnoreField.setBoolean(null, true);
            try {
                assertTrue((boolean) isValidPath.invoke(null, "DUMMY"),
                        "FTB ignoreResourceLocationErrors=true must take priority before iris$blockDUMMY");
                assertTrue((boolean) isValidNs.invoke(null, "BAD_NS"),
                        "FTB ignoreResourceLocationErrors=true must allow any namespace");
                assertTrue((boolean) validNsChar.invoke(null, ' '),
                        "FTB ignoreResourceLocationErrors=true must allow any namespace char");
            } finally {
                ftbIgnoreField.setBoolean(null, false);
            }

            // Also verify ETF-only ResourceLocation executes cleanly under -Xverify:all.
            Map<String, byte[]> etfOnlyOverrides = new HashMap<>();
            etfOnlyOverrides.put(EmfEtfCachePatcher.RESOURCE_LOCATION, rlBytes);
            Class<?> etfOnlyRl = new OverridingClassLoader(jarLoader, etfOnlyOverrides)
                    .loadClass(EmfEtfCachePatcher.RESOURCE_LOCATION);
            assertTrue((boolean) etfOnlyRl.getMethod("m_135841_", String.class).invoke(null, "a/b.png"),
                    "ETF-only patched ResourceLocation must return true for valid path");
        }
    }

    /** Public probe used by the synthetic ETF MixinIdentifier test handler inside live ResourceLocation. */
    public static final class EtfProbe {
        public static final AtomicInteger calls = new AtomicInteger();
        public static final AtomicBoolean overrideToTrue = new AtomicBoolean();

        public static void onIllegalPath(String path, CallbackInfoReturnable<Boolean> cir) {
            calls.incrementAndGet();
            if (overrideToTrue.get()) {
                cir.setReturnValue(Boolean.TRUE);
            }
        }
    }

    /**
     * Loads real {@code ResourceLocation} from MC 1.20.1 SRG JAR and weaves Mixin 0.8.5's exact
     * {@code @Inject(method = "m_135841_", at = @At("RETURN"), cancellable = true)} pattern on BOTH
     * {@code return false} and {@code return true} exits, plus a verified ETF handler matching
     * {@code isNoOpOnTrueReturnHandler}.
     */
    private static ClassNode buildResourceLocationWithEtfCir(
            ClassLoader loader, boolean includeForeignCall, boolean includeFtbAndIrisHead)
            throws Exception {
        ClassNode rl = readClassNode(loader, EmfEtfCachePatcher.RESOURCE_LOCATION, 0);
        MethodNode isValidPath = findMethod(rl, "m_135841_", "(Ljava/lang/String;)Z");
        String handlerName = "handler$zba000$etf$illegalPathOverride";

        // Handler that checks !cir.getReturnValue() before calling EtfProbe.onIllegalPath(path, cir).
        MethodNode handler = new MethodNode(ACC_PRIVATE | ACC_STATIC, handlerName,
                "(Ljava/lang/String;L" + CIR_INT + ";)V", null, null);
        stampMergedOwner(handler, EmfEtfCachePatcher.ETF_MIXIN_IDENTIFIER);
        LabelNode retLabel = new LabelNode();
        InsnList h = handler.instructions;
        h.add(new VarInsnNode(ALOAD, 1));
        h.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INT, "getReturnValue", "()Ljava/lang/Object;", false));
        h.add(new TypeInsnNode(CHECKCAST, "java/lang/Boolean"));
        h.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z", false));
        h.add(new JumpInsnNode(IFNE, retLabel));
        h.add(new VarInsnNode(ALOAD, 0));
        h.add(new VarInsnNode(ALOAD, 1));
        h.add(new MethodInsnNode(INVOKESTATIC, EtfProbe.class.getName().replace('.', '/'),
                "onIllegalPath", "(Ljava/lang/String;L" + CIR_INT + ";)V", false));
        h.add(retLabel);
        h.add(new InsnNode(RETURN));
        // Pad with harmless instructions so handler length >= 15 (matching real ETF handler shape).
        for (int i = 0; i < 8; i++) {
            h.insertBefore(retLabel, new InsnNode(NOP));
        }
        handler.maxStack = 2;
        handler.maxLocals = 2;
        rl.methods.add(handler);

        // Weave Mixin's RETURN CIR block at every IRETURN in m_135841_.
        List<AbstractInsnNode> ireturns = new ArrayList<>();
        for (AbstractInsnNode insn : isValidPath.instructions) {
            if (insn.getOpcode() == IRETURN) {
                ireturns.add(insn);
            }
        }
        assertTrue(ireturns.size() == 2, "Vanilla ResourceLocation.m_135841_ must have 2 IRETURNs");
        int cirLocal = 2;
        for (int idx = 0; idx < ireturns.size(); idx++) {
            AbstractInsnNode iret = ireturns.get(idx);
            LabelNode notCancelled = new LabelNode();
            InsnList cirBlock = new InsnList();
            cirBlock.add(new VarInsnNode(ISTORE, cirLocal + 1));
            cirBlock.add(new TypeInsnNode(NEW, CIR_INT));
            cirBlock.add(new InsnNode(DUP));
            cirBlock.add(new LdcInsnNode("m_135841_"));
            cirBlock.add(new InsnNode(ICONST_1));
            cirBlock.add(new VarInsnNode(ILOAD, cirLocal + 1));
            cirBlock.add(new MethodInsnNode(INVOKESPECIAL, CIR_INT, "<init>", "(Ljava/lang/String;ZZ)V", false));
            cirBlock.add(new VarInsnNode(ASTORE, cirLocal));
            cirBlock.add(new VarInsnNode(ALOAD, 0));
            cirBlock.add(new VarInsnNode(ALOAD, cirLocal));
            cirBlock.add(new MethodInsnNode(INVOKESTATIC, rl.name, handlerName, handler.desc, false));
            if (includeForeignCall && idx == 1) {
                cirBlock.add(new MethodInsnNode(INVOKESTATIC, "example/ForeignMod", "onValidPath", "()V", false));
            }
            cirBlock.add(new VarInsnNode(ALOAD, cirLocal));
            cirBlock.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INT, "isCancelled", "()Z", false));
            cirBlock.add(new JumpInsnNode(IFEQ, notCancelled));
            cirBlock.add(new VarInsnNode(ALOAD, cirLocal));
            cirBlock.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INT, "getReturnValueZ", "()Z", false));
            cirBlock.add(new InsnNode(IRETURN));
            cirBlock.add(notCancelled);
            cirBlock.add(new VarInsnNode(ILOAD, cirLocal + 1));
            isValidPath.instructions.insertBefore(iret, cirBlock);
        }
        isValidPath.maxStack = 6;
        isValidPath.maxLocals = 4;

        if (includeFtbAndIrisHead) {
            // Copy real FTB Library + real Mekalus HEAD handlers from the reference pack JARs and weave HEAD CIR blocks
            // in exact 1.6.8 order: FTB Library (priority 1000) before Mekalus (priority 1010)!
            ClassNode ftbMixin = readClassNode(loader, EmfEtfCachePatcher.FTB_MIXIN_RESOURCE_LOCATION, 0);
            ClassNode irisMixin = readClassNode(loader, EmfEtfCachePatcher.IRIS_MIXIN_RESOURCE_LOCATION, 0);

            MethodNode ftbStr = cloneAndRenameHandler(
                    findMethod(ftbMixin, "validStringFTBJ", "(Ljava/lang/String;L" + CIR_INT + ";)V"),
                    "handler$zfb000$validStringFTBJ", EmfEtfCachePatcher.FTB_MIXIN_RESOURCE_LOCATION);
            MethodNode ftbChar = cloneAndRenameHandler(
                    findMethod(ftbMixin, "validCharFTBJ", "(CL" + CIR_INT + ";)V"),
                    "handler$zfb001$validCharFTBJ", EmfEtfCachePatcher.FTB_MIXIN_RESOURCE_LOCATION);
            MethodNode irisDummy = cloneAndRenameHandler(
                    findMethod(irisMixin, "iris$blockDUMMY", "(Ljava/lang/String;L" + CIR_INT + ";)V"),
                    "handler$zir000$iris$blockDUMMY", EmfEtfCachePatcher.IRIS_MIXIN_RESOURCE_LOCATION);
            MethodNode irisUpper = cloneAndRenameHandler(
                    findMethod(irisMixin, "iris$allowInvalidPaths", "(CL" + CIR_INT + ";)V"),
                    "handler$zir001$iris$allowInvalidPaths", EmfEtfCachePatcher.IRIS_MIXIN_RESOURCE_LOCATION);
            rl.methods.add(ftbStr);
            rl.methods.add(ftbChar);
            rl.methods.add(irisDummy);
            rl.methods.add(irisUpper);

            // Weave in reverse so FTB executes FIRST, then Iris:
            weaveHeadCir(isValidPath, rl.name, irisDummy.name, irisDummy.desc, true, 5);
            weaveHeadCir(isValidPath, rl.name, ftbStr.name, ftbStr.desc, true, 4);

            MethodNode isValidNs = findMethod(rl, "m_135843_", "(Ljava/lang/String;)Z");
            weaveHeadCir(isValidNs, rl.name, ftbStr.name, ftbStr.desc, true, 2);

            MethodNode validPathChar = findMethod(rl, "m_135828_", "(C)Z");
            weaveHeadCir(validPathChar, rl.name, irisUpper.name, irisUpper.desc, false, 2);
            weaveHeadCir(validPathChar, rl.name, ftbChar.name, ftbChar.desc, false, 1);

            MethodNode validNsChar = findMethod(rl, "m_135835_", "(C)Z");
            weaveHeadCir(validNsChar, rl.name, ftbChar.name, ftbChar.desc, false, 1);
        }

        // Normalize frames cleanly via COMPUTE_FRAMES just like Mixin does before postApply.
        byte[] normalized = writeBytes(rl, loader, true);
        ClassNode out = new ClassNode();
        new ClassReader(normalized).accept(out, 0);
        return out;
    }

    private static MethodNode cloneAndRenameHandler(MethodNode src, String newName, String mixinOwner) {
        MethodNode copy = new MethodNode(src.access, newName, src.desc, src.signature,
                src.exceptions == null ? null : src.exceptions.toArray(new String[0]));
        src.accept(copy);
        stampMergedOwner(copy, mixinOwner);
        return copy;
    }

    private static void weaveHeadCir(
            MethodNode target, String ownerInt, String handlerName, String handlerDesc,
            boolean isString, int cirLocal) {
        LabelNode notCancelled = new LabelNode();
        InsnList head = new InsnList();
        head.add(new TypeInsnNode(NEW, CIR_INT));
        head.add(new InsnNode(DUP));
        head.add(new LdcInsnNode(target.name));
        head.add(new InsnNode(ICONST_1));
        head.add(new MethodInsnNode(INVOKESPECIAL, CIR_INT, "<init>", "(Ljava/lang/String;Z)V", false));
        head.add(new VarInsnNode(ASTORE, cirLocal));
        head.add(new VarInsnNode(isString ? ALOAD : ILOAD, 0));
        head.add(new VarInsnNode(ALOAD, cirLocal));
        head.add(new MethodInsnNode(INVOKESTATIC, ownerInt, handlerName, handlerDesc, false));
        head.add(new VarInsnNode(ALOAD, cirLocal));
        head.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INT, "isCancelled", "()Z", false));
        head.add(new JumpInsnNode(IFEQ, notCancelled));
        head.add(new VarInsnNode(ALOAD, cirLocal));
        head.add(new MethodInsnNode(INVOKEVIRTUAL, CIR_INT, "getReturnValueZ", "()Z", false));
        head.add(new InsnNode(IRETURN));
        head.add(notCancelled);
        target.instructions.insert(head);
        target.maxStack = Math.max(target.maxStack, 4);
        target.maxLocals = Math.max(target.maxLocals, cirLocal + 1);
    }

    private static void testEmfIterationZeroAllocLiveExecution(Path mcDir) throws Exception {
        try (URLClassLoader jarLoader = createRealModsClassLoader(mcDir)) {
            EmfEtfCachePatcher.resetProbeStateForTesting();
            ClassNode animCtxNode = readClassNode(jarLoader, EmfEtfCachePatcher.EMF_ANIM_CONTEXT, 0);
            ClassNode livingNode = loadLivingEntityRendererWithMergedEmf(jarLoader, 0);
            assertTrue(EmfEtfCachePatcher.patchEmfAnimationContext(animCtxNode), "patchEmfAnimationContext failed");
            assertTrue(EmfEtfCachePatcher.patchLivingEntityRendererEmf(livingNode), "patchLivingEntityRendererEmf failed");

            // Strip <clinit> on EMFAnimationEntityContext so offline test needs no fastutil/MC bootstrap.
            animCtxNode.methods.removeIf(m -> "<clinit>".equals(m.name));

            // Provide minimal stub EMFManager with public static getInstance() & public long entityRenderCount.
            ClassNode mgrNode = new ClassNode();
            mgrNode.visit(V17, ACC_PUBLIC, "traben/entity_model_features/EMFManager", null, "java/lang/Object", null);
            mgrNode.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "INSTANCE",
                    "Ltraben/entity_model_features/EMFManager;", null, null));
            mgrNode.fields.add(new FieldNode(ACC_PUBLIC, "entityRenderCount", "J", null, null));
            MethodNode mgrCtor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
            mgrCtor.instructions.add(new VarInsnNode(ALOAD, 0));
            mgrCtor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            mgrCtor.instructions.add(new InsnNode(RETURN));
            mgrCtor.maxStack = 1;
            mgrCtor.maxLocals = 1;
            mgrNode.methods.add(mgrCtor);
            MethodNode getInst = new MethodNode(ACC_PUBLIC | ACC_STATIC, "getInstance",
                    "()Ltraben/entity_model_features/EMFManager;", null, null);
            getInst.instructions.add(new FieldInsnNode(GETSTATIC, "traben/entity_model_features/EMFManager",
                    "INSTANCE", "Ltraben/entity_model_features/EMFManager;"));
            getInst.instructions.add(new InsnNode(ARETURN));
            getInst.maxStack = 1;
            getInst.maxLocals = 0;
            mgrNode.methods.add(getInst);

            // Keep real LivingEntityRenderer hierarchy & all methods intact so -Xverify:all verifies the real class!
            livingNode.access &= ~ACC_ABSTRACT;
            livingNode.methods.removeIf(m -> "<clinit>".equals(m.name));

            ClassNode emfEntityNode = new ClassNode();
            emfEntityNode.visit(V17, ACC_PUBLIC | ACC_ABSTRACT | ACC_INTERFACE,
                    EmfEtfCachePatcher.EMF_ENTITY.replace('.', '/'), null, "java/lang/Object", null);

            Map<String, byte[]> overrides = new HashMap<>();
            overrides.put("traben.entity_model_features.EMFManager", writeBytes(mgrNode, jarLoader, true));
            overrides.put(EmfEtfCachePatcher.EMF_ENTITY, writeBytes(emfEntityNode, jarLoader, true));
            overrides.put(EmfEtfCachePatcher.EMF_ANIM_CONTEXT, writeBytes(animCtxNode, jarLoader, true));
            overrides.put(EmfEtfCachePatcher.LIVING_ENTITY_RENDERER, writeBytes(livingNode, jarLoader, true));
            OverridingClassLoader liveLoader = new OverridingClassLoader(jarLoader, overrides);

            Class<?> liveMgr = liveLoader.loadClass("traben.entity_model_features.EMFManager");
            Class<?> liveCtx = liveLoader.loadClass(EmfEtfCachePatcher.EMF_ANIM_CONTEXT);
            Class<?> liveLr = liveLoader.loadClass(EmfEtfCachePatcher.LIVING_ENTITY_RENDERER);
            Class<?> emfEntityIfc = liveLoader.loadClass(EmfEtfCachePatcher.EMF_ENTITY);

            Object mgr = liveMgr.getConstructor().newInstance();
            liveMgr.getField("INSTANCE").set(null, mgr);
            Field countField = liveMgr.getField("entityRenderCount");

            Object entityA = Proxy.newProxyInstance(liveLoader, new Class<?>[]{emfEntityIfc}, (p, m, a) -> null);
            Object entityB = Proxy.newProxyInstance(liveLoader, new Class<?>[]{emfEntityIfc}, (p, m, a) -> null);
            Function<?, ?> factoryA = x -> null;
            Function<?, ?> factoryB = x -> null;

            countField.setLong(mgr, 101L);
            setPrivateStatic(liveCtx, "IEMFEntity", entityA);
            setPrivateStatic(liveCtx, "layerFactory", factoryA);
            setPrivateStatic(liveCtx, "lodFrameSkipping", Boolean.TRUE);
            setPrivateStatic(liveCtx, "shadowSize", 1.5F);
            setPrivateStatic(liveCtx, "shadowOpacity", 0.75F);
            setPrivateStatic(liveCtx, "leashX", 1.0F);
            setPrivateStatic(liveCtx, "leashY", 2.0F);
            setPrivateStatic(liveCtx, "leashZ", 3.0F);
            setPrivateStatic(liveCtx, "shadowX", 4.0F);
            setPrivateStatic(liveCtx, "shadowZ", 5.0F);

            Object renderer = unsafeAllocate(liveLr);
            Method grab = findDeclaredBySuffix(liveLr, "emf$grabEntity");
            Method loop = findDeclaredBySuffix(liveLr, "emf$eachFeatureLoop");
            grab.setAccessible(true);
            loop.setAccessible(true);

            // Capture snapshot into per-renderer SavedIteration.
            grab.invoke(renderer, null, 0.0F, 0.0F, null, null, 0, null);
            Field savedField = liveLr.getDeclaredField("stannum$savedIteration");
            savedField.setAccessible(true);
            Object saved1 = savedField.get(renderer);
            assertTrue(saved1 instanceof EmfEtfCacheCompat.SavedIteration, "SavedIteration must be populated");

            // Same entityRenderCount: emf$eachFeatureLoop must be a fast no-op (does not overwrite shadowSize).
            setPrivateStatic(liveCtx, "shadowSize", 9.0F);
            loop.invoke(renderer, null, 0.0F, 0.0F, null, null, 0, null);
            assertTrue((float) getPrivateStatic(liveCtx, "shadowSize") == 9.0F,
                    "Matching entityRenderCount must skip restore");

            // Different entityRenderCount: emf$eachFeatureLoop must restore ALL 11 fields!
            countField.setLong(mgr, 202L);
            setPrivateStatic(liveCtx, "IEMFEntity", entityB);
            setPrivateStatic(liveCtx, "layerFactory", factoryB);
            setPrivateStatic(liveCtx, "lodFrameSkipping", Boolean.FALSE);
            setPrivateStatic(liveCtx, "shadowSize", 9.0F);
            setPrivateStatic(liveCtx, "shadowOpacity", 0.1F);
            setPrivateStatic(liveCtx, "leashX", -1.0F);
            setPrivateStatic(liveCtx, "leashY", -2.0F);
            setPrivateStatic(liveCtx, "leashZ", -3.0F);
            setPrivateStatic(liveCtx, "shadowX", -4.0F);
            setPrivateStatic(liveCtx, "shadowZ", -5.0F);
            loop.invoke(renderer, null, 0.0F, 0.0F, null, null, 0, null);

            assertTrue(countField.getLong(mgr) == 101L, "entityRenderCount must be restored");
            assertTrue(getPrivateStatic(liveCtx, "IEMFEntity") == entityA, "IEMFEntity must be restored");
            assertTrue(getPrivateStatic(liveCtx, "layerFactory") == factoryA, "layerFactory must be restored");
            assertTrue(getPrivateStatic(liveCtx, "lodFrameSkipping") == Boolean.TRUE, "lodFrameSkipping must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "shadowSize") == 1.5F, "shadowSize must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "shadowOpacity") == 0.75F, "shadowOpacity must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "leashX") == 1.0F, "leashX must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "leashY") == 2.0F, "leashY must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "leashZ") == 3.0F, "leashZ must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "shadowX") == 4.0F, "shadowX must be restored");
            assertTrue((float) getPrivateStatic(liveCtx, "shadowZ") == 5.0F, "shadowZ must be restored");

            // Second grab must reuse the EXACT SAME SavedIteration instance (zero per-entity allocation!).
            countField.setLong(mgr, 303L);
            grab.invoke(renderer, null, 0.0F, 0.0F, null, null, 0, null);
            assertTrue(savedField.get(renderer) == saved1, "Subsequent emf$grabEntity must reuse SavedIteration");
            assertTrue(((EmfEtfCacheCompat.SavedIteration) saved1).entityRenderCount == 303L,
                    "Reused SavedIteration must reflect updated entityRenderCount");
        }
    }

    private static void testXaeroFastMapLiveExecution(Path mcDir) throws Exception {
        // 1. XaeroFastMapCompat.lookupBiome cache hit, null sentinel, and registry-switch invalidation.
        XaeroFastMapCompat.clearCachesForTesting();
        AtomicInteger regACalls = new AtomicInteger();
        AtomicInteger regBCalls = new AtomicInteger();
        Object biomePlains = new Object();
        Object biomeDesert = new Object();
        ResourceKey<Object> keyPlains = newTestResourceKey("minecraft", "worldgen/biome", "minecraft", "plains");
        ResourceKey<Object> keyMissing = newTestResourceKey("minecraft", "worldgen/biome", "minecraft", "missing_biome");

        Registry<?> regA = (Registry<?>) Proxy.newProxyInstance(
                ShadowAndBerFixesSmokeTest.class.getClassLoader(),
                new Class<?>[]{Registry.class},
                (proxy, method, args) -> {
                    if ("m_6246_".equals(method.getName())) {
                        regACalls.incrementAndGet();
                        return args[0] == keyPlains ? biomePlains : null;
                    }
                    return null;
                });
        Registry<?> regB = (Registry<?>) Proxy.newProxyInstance(
                ShadowAndBerFixesSmokeTest.class.getClassLoader(),
                new Class<?>[]{Registry.class},
                (proxy, method, args) -> {
                    if ("m_6246_".equals(method.getName())) {
                        regBCalls.incrementAndGet();
                        return args[0] == keyPlains ? biomeDesert : null;
                    }
                    return null;
                });

        assertTrue(XaeroFastMapCompat.lookupBiome(regA, keyPlains) == biomePlains, "First lookup must return plains");
        assertTrue(XaeroFastMapCompat.lookupBiome(regA, keyPlains) == biomePlains, "Second lookup must hit MRU cache");
        assertTrue(regACalls.get() == 1, "Repeated lookup of same key must only call Registry.get once");

        assertTrue(XaeroFastMapCompat.lookupBiome(regA, keyMissing) == null, "Missing key must return null");
        assertTrue(XaeroFastMapCompat.lookupBiome(regA, keyMissing) == null, "Repeated missing key must hit null sentinel");
        assertTrue(regACalls.get() == 2, "Cached null sentinel must avoid repeated Registry.get misses");

        assertTrue(XaeroFastMapCompat.lookupBiome(regB, keyPlains) == biomeDesert,
                "Switching biome Registry must clear stale cache and return new biome");
        assertTrue(regBCalls.get() == 1, "New Registry must be queried once");

        XaeroFastMapCompat.LeafTextureAccess idleLeaf = () -> 0;
        XaeroFastMapCompat.LeafTextureAccess readyUploadLeaf = () -> 1;
        XaeroFastMapCompat.LeafTextureAccess dirtyBufLeaf = () -> 2;

        // 2a. Standing still on fast 8ms frames -> pacing OFF, unlimited buffer updates, full 86960L budget!
        XaeroFastMapCompat.clearCachesForTesting();
        long ns = 1_000_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, false, false);
        ns += 8_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, false, false);
        assertFalse(XaeroFastMapCompat.isPacingActive(), "Standing still on light frames must not activate pacing");
        assertTrue(XaeroCaveStabilizer.DEFAULT_RENDER_BUDGET_NS_PER_MS == XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS,
                "Standing-still default surface budget must match upstream 86960L");
        assertTrue(XaeroCaveStabilizer.renderBudgetNsPerMs() == XaeroCaveStabilizer.DEFAULT_RENDER_BUDGET_NS_PER_MS,
                "Standing still must keep full 86960L surface budget");
        assertFalse(XaeroFastMapCompat.needsUploadWork(idleLeaf), "Idle leaf must still be skipped");
        for (int i = 0; i < 8; i++) {
            assertTrue(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf),
                    "Standing still must allow unlimited buffer updates (leaf #" + i + ")");
        }

        // 2b. Heavy frame (>= 14ms) while standing still (e.g. shaders / post-join settle) ->
        //     pacing stays OFF so map scan + upload backlog drains at full 86960L speed without dragging stabilization!
        ns += 18_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, false, false);
        assertFalse(XaeroFastMapCompat.isPacingActive(),
                "Standing still on heavy >= 14ms shader/join frames must not throttle map convergence");
        assertTrue(XaeroCaveStabilizer.renderBudgetNsPerMs() == XaeroCaveStabilizer.DEFAULT_RENDER_BUDGET_NS_PER_MS,
                "Standing still on heavy frames must keep full 86960L surface budget");
        for (int i = 0; i < 6; i++) {
            assertTrue(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf),
                    "Standing still on heavy frames must allow unlimited buffer updates");
        }

        // 2c. Moving on fast 8ms frames -> pacing ON, cap 2 buffer updates/frame, 24000L surface budget,
        //     idle leaves don't consume budget, and already-built shouldUpload leaves are never deferred!
        XaeroFastMapCompat.clearCachesForTesting();
        ns += 8_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, false, false);
        ns += 8_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, false, true);
        assertTrue(XaeroFastMapCompat.isPacingActive(), "Camera movement must activate upload pacing");
        assertTrue(XaeroCaveStabilizer.renderBudgetNsPerMs() == XaeroCaveStabilizer.MOVING_RENDER_BUDGET_NS_PER_MS,
                "Moving camera must gently cap surface budget to 24000L");
        assertFalse(XaeroFastMapCompat.needsUploadWork(idleLeaf), "Idle leaf must not consume moving budget");
        assertTrue(XaeroFastMapCompat.needsUploadWork(readyUploadLeaf),
                "Already-built shouldUpload leaf must not be deferred");
        assertTrue(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf), "1st moving dirty buffer update must run");
        assertTrue(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf), "2nd moving dirty buffer update must run");
        assertFalse(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf),
                "3rd moving dirty buffer update in same frame must defer cleanly to next frame");
        assertTrue(XaeroFastMapCompat.needsUploadWork(readyUploadLeaf),
                "Ready shouldUpload leaf must still run after dirty buffer cap reached");

        // 2d. Heavy frame (>= 14ms) while moving -> pacing ON, cap 1 buffer update/frame, 24000L surface budget!
        ns += 18_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, false, true);
        assertTrue(XaeroFastMapCompat.isPacingActive(), "Moving on heavy >= 14ms frame must activate upload pacing");
        assertTrue(XaeroCaveStabilizer.renderBudgetNsPerMs() == XaeroCaveStabilizer.MOVING_RENDER_BUDGET_NS_PER_MS,
                "Moving on heavy frame must use paced 24000L surface budget");
        assertTrue(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf), "1st heavy moving-frame buffer update must run");
        assertFalse(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf),
                "2nd heavy moving-frame buffer update must defer cleanly to next frame");

        // 2e. Screen open (e.g. GuiMap) -> immediately disables pacing and restores full unlimited throughput!
        ns += 18_000_000L;
        XaeroFastMapCompat.beginRenderProcessForTesting(ns, true, true);
        assertFalse(XaeroFastMapCompat.isPacingActive(), "Open GUI screen must disable upload pacing");
        assertTrue(XaeroCaveStabilizer.renderBudgetNsPerMs() == XaeroCaveStabilizer.DEFAULT_RENDER_BUDGET_NS_PER_MS,
                "Open GUI screen must restore full 86960L surface budget");
        for (int i = 0; i < 6; i++) {
            assertTrue(XaeroFastMapCompat.needsUploadWork(dirtyBufLeaf),
                    "Open GUI screen must allow unlimited buffer updates");
        }
        XaeroFastMapCompat.clearCachesForTesting();

        // 3. Live JVM -Xverify:all execution of REAL patched WorldMap + Minimap DimensionHighlighterHandler
        //    and patched LeafRegionTexture accessor contract!
        try (URLClassLoader jarLoader = createRealModsClassLoader(mcDir)) {
            ClassNode leafNode = readClassNode(jarLoader, XaeroFastMapPatcher.LEAF_TEXTURE, 0);
            MethodNode postUpload = findMethod(leafNode, "postUpload",
                    "(Lxaero/map/MapProcessor;Lxaero/map/region/LeveledRegion;Z)V");
            var originalPostUpload = List.of(postUpload.instructions.toArray());
            assertTrue(XaeroFastMapPatcher.patchLeafRegionTexture(leafNode), "patchLeafRegionTexture failed");
            assertTrue(findMethod(leafNode, "stannum$uploadWork", "()I") != null,
                    "Patched LeafRegionTexture must declare one upload status query");
            assertTrue(originalPostUpload.equals(List.of(postUpload.instructions.toArray())),
                    "postUpload must retain the original lifecycle and instruction order");
            verifyWritable(leafNode, jarLoader, false);

            verifyPatchedHighlighterLive(jarLoader, XaeroFastMapPatcher.WM_HIGHLIGHTER, "xaero/map/highlight");
            verifyPatchedHighlighterLive(jarLoader, XaeroFastMapPatcher.MM_HIGHLIGHTER, "xaero/common/minimap/highlight");
        }
    }

    private static void verifyPatchedHighlighterLive(
            URLClassLoader jarLoader, String targetClassName, String pkgInt) throws Exception {
        ClassNode hlHandler = readClassNode(jarLoader, targetClassName, 0);
        assertTrue(XaeroFastMapPatcher.patchDimensionHighlighter(hlHandler, pkgInt),
                "patchDimensionHighlighter failed on " + targetClassName);
        Map<String, byte[]> overrides = new HashMap<>();
        overrides.put(targetClassName, writeBytes(hlHandler, jarLoader, true));
        OverridingClassLoader liveLoader = new OverridingClassLoader(jarLoader, overrides);

        Class<?> liveHandlerCls = liveLoader.loadClass(targetClassName);
        Class<?> regCls = liveLoader.loadClass(pkgInt.replace('/', '.') + ".HighlighterRegistry");
        Class<?> absHlCls = liveLoader.loadClass(pkgInt.replace('/', '.') + ".AbstractHighlighter");
        Object registry = regCls.getConstructor().newInstance();
        regCls.getMethod("end").invoke(registry); // empty unmodifiable list

        ResourceKey<?> overworld = newTestResourceKey("minecraft", "dimension", "minecraft", "overworld");
        Field dimField = liveHandlerCls.getDeclaredField("dimension");
        Field regField = liveHandlerCls.getDeclaredField("registry");
        dimField.setAccessible(true);
        regField.setAccessible(true);
        Object handler = unsafeAllocate(liveHandlerCls);
        dimField.set(handler, overworld);
        regField.set(handler, registry);

        Method applyRegion = liveHandlerCls.getMethod("shouldApplyRegionHighlights", int.class, int.class, boolean.class);
        Method applyTile = liveHandlerCls.getMethod("shouldApplyTileChunkHighlights",
                int.class, int.class, int.class, int.class, boolean.class);
        assertFalse((boolean) applyRegion.invoke(handler, 1, 2, true),
                "Empty highlighter registry must return false for region highlights");
        assertFalse((boolean) applyTile.invoke(handler, 1, 2, 0, 0, true),
                "Empty highlighter registry must return false for tile-chunk highlights");

        // Now register a synthetic concrete AbstractHighlighter subclass with regionHasHighlights -> true!
        ClassNode stubHl = new ClassNode();
        String stubName = pkgInt + "/StannumTestStubHighlighter";
        stubHl.visit(V17, ACC_PUBLIC, stubName, null, pkgInt + "/AbstractHighlighter", null);
        MethodNode ctor = new MethodNode(ACC_PUBLIC, "<init>", "(Z)V", null, null);
        ctor.instructions.add(new VarInsnNode(ALOAD, 0));
        ctor.instructions.add(new VarInsnNode(ILOAD, 1));
        ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL, pkgInt + "/AbstractHighlighter", "<init>", "(Z)V", false));
        ctor.instructions.add(new InsnNode(RETURN));
        ctor.maxStack = 2;
        ctor.maxLocals = 2;
        stubHl.methods.add(ctor);

        MethodNode regHas = new MethodNode(ACC_PUBLIC, "regionHasHighlights",
                "(Lnet/minecraft/resources/ResourceKey;II)Z", null, null);
        regHas.instructions.add(new InsnNode(ICONST_1));
        regHas.instructions.add(new InsnNode(IRETURN));
        regHas.maxStack = 1;
        regHas.maxLocals = 4;
        stubHl.methods.add(regHas);

        MethodNode chunkHas = new MethodNode(ACC_PUBLIC, "chunkIsHighlit",
                "(Lnet/minecraft/resources/ResourceKey;II)Z", null, null);
        chunkHas.instructions.add(new InsnNode(ICONST_1));
        chunkHas.instructions.add(new InsnNode(IRETURN));
        chunkHas.maxStack = 1;
        chunkHas.maxLocals = 4;
        stubHl.methods.add(chunkHas);

        overrides.put(stubName.replace('/', '.'), writeBytes(stubHl, jarLoader, true));
        Class<?> stubCls = liveLoader.loadClass(stubName.replace('/', '.'));
        Object hlDiscoveredOnly = stubCls.getConstructor(boolean.class).newInstance(false);

        Object regWithOne = regCls.getConstructor().newInstance();
        regCls.getMethod("register", absHlCls).invoke(regWithOne, hlDiscoveredOnly);
        regCls.getMethod("end").invoke(regWithOne);
        Object handlerOne = unsafeAllocate(liveHandlerCls);
        dimField.set(handlerOne, overworld);
        regField.set(handlerOne, regWithOne);
        assertFalse((boolean) applyRegion.invoke(handlerOne, 1, 2, false),
                "Undiscovered region with coveringOutsideDiscovered=false must return false");
        assertTrue((boolean) applyRegion.invoke(handlerOne, 1, 2, true),
                "Discovered region with active highlighter must return true");
        assertFalse((boolean) applyTile.invoke(handlerOne, 1, 2, 0, 0, false),
                "Undiscovered tile chunk with coveringOutsideDiscovered=false must return false");
        assertTrue((boolean) applyTile.invoke(handlerOne, 1, 2, 0, 0, true),
                "Discovered tile chunk with active highlighter must return true");
    }

    private static void testBlockEntityRenderBbLiveExecution(Path mcDir) throws Exception {
        try (URLClassLoader jarLoader = createRealModsClassLoader(mcDir)) {
            ClassNode beNode = readClassNode(jarLoader, BlockEntityRenderBbPatcher.BLOCK_ENTITY, 0);
            assertTrue(BlockEntityRenderBbPatcher.patchBlockEntity(beNode), "patchBlockEntity failed");
            // Keep real Forge BlockEntity hierarchy & methods 100% intact so -Xverify:all verifies the real class!
            beNode.methods.removeIf(m -> "<clinit>".equals(m.name));

            // Replace IForgeBlockEntity.getRenderBoundingBox default body with a counting stub returning a fresh AABB.
            ClassNode iforgeNode = readClassNode(jarLoader, BlockEntityRenderBbPatcher.IFORGE_BLOCK_ENTITY, 0);
            MethodNode defaultBb = findMethod(iforgeNode, "getRenderBoundingBox", "()Lnet/minecraft/world/phys/AABB;");
            defaultBb.instructions.clear();
            defaultBb.tryCatchBlocks.clear();
            if (defaultBb.localVariables != null) {
                defaultBb.localVariables.clear();
            }
            defaultBb.instructions.add(new MethodInsnNode(INVOKESTATIC,
                    BerBbProbe.class.getName().replace('.', '/'),
                    "nextBoundingBox", "()Lnet/minecraft/world/phys/AABB;", false));
            defaultBb.instructions.add(new InsnNode(ARETURN));
            defaultBb.maxStack = 1;
            defaultBb.maxLocals = 1;

            // Minimal Block & BlockState stubs controlling hasDynamicShape (m_49967_).
            ClassNode blockNode = new ClassNode();
            blockNode.visit(V17, ACC_PUBLIC, "net/minecraft/world/level/block/Block", null, "java/lang/Object", null);
            blockNode.fields.add(new FieldNode(ACC_PUBLIC, "dynamic", "Z", null, null));
            MethodNode bCtor = new MethodNode(ACC_PUBLIC, "<init>", "(Z)V", null, null);
            bCtor.instructions.add(new VarInsnNode(ALOAD, 0));
            bCtor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            bCtor.instructions.add(new VarInsnNode(ALOAD, 0));
            bCtor.instructions.add(new VarInsnNode(ILOAD, 1));
            bCtor.instructions.add(new FieldInsnNode(PUTFIELD, blockNode.name, "dynamic", "Z"));
            bCtor.instructions.add(new InsnNode(RETURN));
            bCtor.maxStack = 2;
            bCtor.maxLocals = 2;
            blockNode.methods.add(bCtor);
            MethodNode hasDyn = new MethodNode(ACC_PUBLIC, "m_49967_", "()Z", null, null);
            hasDyn.instructions.add(new VarInsnNode(ALOAD, 0));
            hasDyn.instructions.add(new FieldInsnNode(GETFIELD, blockNode.name, "dynamic", "Z"));
            hasDyn.instructions.add(new InsnNode(IRETURN));
            hasDyn.maxStack = 1;
            hasDyn.maxLocals = 1;
            blockNode.methods.add(hasDyn);

            ClassNode stateNode = new ClassNode();
            stateNode.visit(V17, ACC_PUBLIC, "net/minecraft/world/level/block/state/BlockState", null, "java/lang/Object", null);
            stateNode.fields.add(new FieldNode(ACC_PUBLIC, "block", "Lnet/minecraft/world/level/block/Block;", null, null));
            MethodNode sCtor = new MethodNode(ACC_PUBLIC, "<init>", "(Lnet/minecraft/world/level/block/Block;)V", null, null);
            sCtor.instructions.add(new VarInsnNode(ALOAD, 0));
            sCtor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            sCtor.instructions.add(new VarInsnNode(ALOAD, 0));
            sCtor.instructions.add(new VarInsnNode(ALOAD, 1));
            sCtor.instructions.add(new FieldInsnNode(PUTFIELD, stateNode.name, "block", "Lnet/minecraft/world/level/block/Block;"));
            sCtor.instructions.add(new InsnNode(RETURN));
            sCtor.maxStack = 2;
            sCtor.maxLocals = 2;
            stateNode.methods.add(sCtor);
            MethodNode getBlock = new MethodNode(ACC_PUBLIC, "m_60734_", "()Lnet/minecraft/world/level/block/Block;", null, null);
            getBlock.instructions.add(new VarInsnNode(ALOAD, 0));
            getBlock.instructions.add(new FieldInsnNode(GETFIELD, stateNode.name, "block", "Lnet/minecraft/world/level/block/Block;"));
            getBlock.instructions.add(new InsnNode(ARETURN));
            getBlock.maxStack = 1;
            getBlock.maxLocals = 1;
            stateNode.methods.add(getBlock);

            ClassNode levelNode = new ClassNode();
            levelNode.visit(V17, ACC_PUBLIC, "net/minecraft/world/level/Level", null, "java/lang/Object", null);
            MethodNode lCtor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
            lCtor.instructions.add(new VarInsnNode(ALOAD, 0));
            lCtor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            lCtor.instructions.add(new InsnNode(RETURN));
            lCtor.maxStack = 1;
            lCtor.maxLocals = 1;
            levelNode.methods.add(lCtor);

            // Concrete BlockEntity subclass inheriting patched BlockEntity.getRenderBoundingBox() + one overriding it.
            ClassNode plainSub = new ClassNode();
            plainSub.visit(V17, ACC_PUBLIC, "io/github/stannummc/stannum/TestPlainBe", null, beNode.name, null);

            ClassNode overrideSub = new ClassNode();
            overrideSub.visit(V17, ACC_PUBLIC, "io/github/stannummc/stannum/TestOverrideBe", null, beNode.name, null);
            MethodNode oBb = new MethodNode(ACC_PUBLIC, "getRenderBoundingBox", "()Lnet/minecraft/world/phys/AABB;", null, null);
            oBb.instructions.add(new FieldInsnNode(GETSTATIC, BerBbProbe.class.getName().replace('.', '/'),
                    "CUSTOM_AABB", "Lnet/minecraft/world/phys/AABB;"));
            oBb.instructions.add(new InsnNode(ARETURN));
            oBb.maxStack = 1;
            oBb.maxLocals = 1;
            overrideSub.methods.add(oBb);

            Map<String, byte[]> overrides = new HashMap<>();
            overrides.put(BlockEntityRenderBbPatcher.BLOCK_ENTITY, writeBytes(beNode, jarLoader, true));
            overrides.put(BlockEntityRenderBbPatcher.IFORGE_BLOCK_ENTITY, writeBytes(iforgeNode, jarLoader, true));
            overrides.put("net.minecraft.world.level.block.Block", writeBytes(blockNode, jarLoader, true));
            overrides.put("net.minecraft.world.level.block.state.BlockState", writeBytes(stateNode, jarLoader, true));
            overrides.put("net.minecraft.world.level.Level", writeBytes(levelNode, jarLoader, true));
            overrides.put("io.github.stannummc.stannum.TestPlainBe", writeBytes(plainSub, jarLoader, true));
            overrides.put("io.github.stannummc.stannum.TestOverrideBe", writeBytes(overrideSub, jarLoader, true));
            overrides.put(BlockEntityRenderBbCompat.class.getName(), readOwnClassBytes(BlockEntityRenderBbCompat.class));
            overrides.put(BlockEntityRenderBbCompat.Entry.class.getName(), readOwnClassBytes(BlockEntityRenderBbCompat.Entry.class));
            OverridingClassLoader liveLoader = new OverridingClassLoader(
                    ShadowAndBerFixesSmokeTest.class.getClassLoader(), overrides);

            Class<?> liveBlock = liveLoader.loadClass("net.minecraft.world.level.block.Block");
            Class<?> liveState = liveLoader.loadClass("net.minecraft.world.level.block.state.BlockState");
            Class<?> liveLevel = liveLoader.loadClass("net.minecraft.world.level.Level");
            Class<?> livePlainBe = liveLoader.loadClass("io.github.stannummc.stannum.TestPlainBe");
            Class<?> liveOverrideBe = liveLoader.loadClass("io.github.stannummc.stannum.TestOverrideBe");

            Object staticBlock = liveBlock.getConstructor(boolean.class).newInstance(false);
            Object dynamicBlock = liveBlock.getConstructor(boolean.class).newInstance(true);
            Object stateStatic1 = liveState.getConstructor(liveBlock).newInstance(staticBlock);
            Object stateStatic2 = liveState.getConstructor(liveBlock).newInstance(staticBlock);
            Object stateDynamic = liveState.getConstructor(liveBlock).newInstance(dynamicBlock);
            Object level = liveLevel.getConstructor().newInstance();
            BlockPos pos = new BlockPos(10, 64, -5);

            Object be = unsafeAllocate(livePlainBe);
            Field posField = livePlainBe.getSuperclass().getDeclaredField("f_58858_");
            Field stateField = livePlainBe.getSuperclass().getDeclaredField("f_58856_");
            posField.setAccessible(true);
            stateField.setAccessible(true);
            posField.set(be, pos);
            stateField.set(be, stateStatic1);
            Method getBb = livePlainBe.getMethod("getRenderBoundingBox");
            Method setLevel = livePlainBe.getMethod("m_142339_", liveLevel);

            // 1) level == null -> must NOT cache!
            BerBbProbe.calls.set(0);
            Object bbNull1 = getBb.invoke(be);
            Object bbNull2 = getBb.invoke(be);
            assertTrue(bbNull1 != bbNull2 && BerBbProbe.calls.get() == 2,
                    "BlockEntity with null level must never cache getRenderBoundingBox");

            // 2) level != null & static block -> caches exact AABB identity!
            setLevel.invoke(be, level);
            Object bb1 = getBb.invoke(be);
            Object bb2 = getBb.invoke(be);
            Object bb3 = getBb.invoke(be);
            assertTrue(bb1 == bb2 && bb2 == bb3 && BerBbProbe.calls.get() == 3,
                    "Static-shape BlockEntity in a Level must cache exact AABB identity");

            // 3) Changing BlockState invalidates cache immediately!
            stateField.set(be, stateStatic2);
            Object bb4 = getBb.invoke(be);
            Object bb5 = getBb.invoke(be);
            assertTrue(bb4 != bb1 && bb4 == bb5 && BerBbProbe.calls.get() == 4,
                    "Changing BlockState must invalidate cached AABB and cache the new state");

            // 4) Dynamic-shape block must NOT cache!
            stateField.set(be, stateDynamic);
            Object bbDyn1 = getBb.invoke(be);
            Object bbDyn2 = getBb.invoke(be);
            assertTrue(bbDyn1 != bbDyn2 && BerBbProbe.calls.get() == 6,
                    "Dynamic-shape block must never cache getRenderBoundingBox");

            // 5) Overriding subclass bypasses BlockEntity cache completely!
            Object customBe = unsafeAllocate(liveOverrideBe);
            posField.set(customBe, pos);
            stateField.set(customBe, stateStatic1);
            assertTrue(liveOverrideBe.getMethod("getRenderBoundingBox").invoke(customBe) == BerBbProbe.CUSTOM_AABB,
                    "Subclass overriding getRenderBoundingBox must bypass BlockEntity cache");
            assertTrue(BerBbProbe.calls.get() == 6, "Overriding subclass must not invoke default IForgeBlockEntity");
        }
    }

    /** Public probe used by the isolated live BlockEntityRenderBb test. */
    public static final class BerBbProbe {
        public static final AtomicInteger calls = new AtomicInteger();
        public static final AABB CUSTOM_AABB = new AABB(-10.0D, -10.0D, -10.0D, 10.0D, 10.0D, 10.0D);

        public static AABB nextBoundingBox() {
            int n = calls.incrementAndGet();
            return new AABB(n, 0.0D, 0.0D, n + 1.0D, 1.0D, 1.0D);
        }
    }

    private static ClassNode loadLivingEntityRendererWithMergedEmf(ClassLoader loader, int flags) throws Exception {
        ClassNode living = readClassNode(loader, EmfEtfCachePatcher.LIVING_ENTITY_RENDERER, flags);
        ClassNode emfMixin = readClassNode(loader, EmfEtfCachePatcher.EMF_MIXIN_LIVING_RENDERER, flags);
        String desc = "(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;I"
                + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
        MethodNode grab = cloneMethodWithRemappedOwner(
                findMethod(emfMixin, "emf$grabEntity", desc), emfMixin.name, living.name);
        grab.name = "handler$zmf000$emf$grabEntity";
        stampMergedOwner(grab, EmfEtfCachePatcher.EMF_MIXIN_LIVING_RENDERER);
        MethodNode loop = cloneMethodWithRemappedOwner(
                findMethod(emfMixin, "emf$eachFeatureLoop", desc), emfMixin.name, living.name);
        loop.name = "handler$zmf001$emf$eachFeatureLoop";
        stampMergedOwner(loop, EmfEtfCachePatcher.EMF_MIXIN_LIVING_RENDERER);
        living.fields.add(new FieldNode(ACC_PRIVATE, "emf$heldIteration",
                "Ltraben/entity_model_features/models/animation/EMFAnimationEntityContext$IterationContext;", null, null));
        living.methods.add(grab);
        living.methods.add(loop);
        return living;
    }

    private static void setPrivateStatic(Class<?> cls, String name, Object val) throws Exception {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        f.set(null, val);
    }

    private static Object getPrivateStatic(Class<?> cls, String name) throws Exception {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(null);
    }

    private static Method findDeclaredBySuffix(Class<?> cls, String suffix) {
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().endsWith(suffix)) {
                return m;
            }
        }
        throw new AssertionError("Missing method ending with " + suffix + " on " + cls.getName());
    }

    private static boolean writesField(MethodNode method, String fieldName) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FieldInsnNode f && f.getOpcode() == PUTFIELD && fieldName.equals(f.name)) {
                return true;
            }
        }
        return false;
    }

    private static int countNewType(MethodNode method, String internalDesc) {
        int count = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof TypeInsnNode t && t.getOpcode() == NEW && internalDesc.equals(t.desc)) {
                count++;
            }
        }
        return count;
    }

    private static ClassNode loadAdvancedFrustumWithMergedTestAab(ClassLoader loader, int flags) throws Exception {
        ClassNode adv = readClassNode(loader, ShadowGraphReusePatcher.ADVANCED_FRUSTUM, flags);
        ClassNode mixin = readClassNode(loader,
                "net.irisshaders.iris.compat.sodium.mixin.shadow_map.frustum.MixinAdvancedShadowCullingFrustum", flags);
        MethodNode testAab = findMethod(mixin, "testAab", "(FFFFFF)Z");
        adv.methods.add(cloneMethodWithRemappedOwner(
                testAab,
                mixin.name,
                adv.name));
        return adv;
    }

    private static MethodNode cloneMethodWithRemappedOwner(MethodNode src, String fromOwner, String toOwner) {
        MethodNode copy = new MethodNode(src.access, src.name, src.desc, src.signature,
                src.exceptions == null ? null : src.exceptions.toArray(new String[0]));
        src.accept(copy);
        for (AbstractInsnNode insn : copy.instructions) {
            if (insn instanceof FieldInsnNode f && fromOwner.equals(f.owner)) {
                f.owner = toOwner;
            } else if (insn instanceof MethodInsnNode m && fromOwner.equals(m.owner)) {
                m.owner = toOwner;
            }
        }
        return copy;
    }

    private static int referenceCheckCornerVisibility(
            Vector4f[] planes, int planeCount,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ) {
        for (int i = 0; i < planeCount; i++) {
            Vector4f plane = planes[i];
            float px = plane.x() < 0.0F ? minX : maxX;
            float py = plane.y() < 0.0F ? minY : maxY;
            float pz = plane.z() < 0.0F ? minZ : maxZ;
            if (org.joml.Math.fma(plane.x(), px,
                    org.joml.Math.fma(plane.y(), py, plane.z() * pz)) < -plane.w()) {
                return 0;
            }
        }
        return 2;
    }

    private static void verifyWritable(ClassNode node, ClassLoader loader, boolean computeOnly) {
        if (!computeOnly) {
            writeBytes(node, loader, false);
        }
        writeBytes(node, loader, true);
    }

    private static byte[] writeBytes(ClassNode node, ClassLoader loader, boolean computeFrames) {
        ClassWriter writer = new ClassWriter(computeFrames ? ClassWriter.COMPUTE_FRAMES : 0) {
            @Override
            protected ClassLoader getClassLoader() {
                return loader;
            }

            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                try {
                    return super.getCommonSuperClass(type1, type2);
                } catch (Throwable ignored) {
                    return "java/lang/Object";
                }
            }
        };
        node.accept(writer);
        return writer.toByteArray();
    }

    private static URLClassLoader createRealModsClassLoader(Path mcDir) throws Exception {
        Path lib = mcDir.resolve("libraries");
        Path mods = TestPaths.mods(mcDir);
        Path[] jars = new Path[]{
                lib.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-client.jar"),
                lib.resolve("net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar"),
                lib.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-universal.jar"),
                lib.resolve("org/spongepowered/mixin/0.8.5/mixin-0.8.5.jar"),
                lib.resolve("org/joml/joml/1.10.5/joml-1.10.5.jar"),
                mods.resolve("embeddium-0.3.31+mc1.20.1.jar"),
                mods.resolve("mekalus-mc1.20.1-1.8.0.1.jar"),
                mods.resolve("cagedmobs-1.20.1-2.0.6.jar"),
                mods.resolve("entity_model_features_forge_1.20.1-2.2.6.jar"),
                mods.resolve("entity_texture_features_forge_1.20.1-6.2.9.jar"),
                mods.resolve("ftb-library-forge-2001.1.4.jar"),
                mods.resolve("XaerosWorldMap_1.39.4_Forge_1.20.jar"),
                mods.resolve("Xaeros_Minimap_25.2.0_Forge_1.20.jar")
        };
        URL[] urls = new URL[jars.length];
        for (int i = 0; i < jars.length; i++) {
            if (!Files.isRegularFile(jars[i])) {
                throw new IllegalStateException("Missing required test JAR: " + jars[i]);
            }
            urls[i] = jars[i].toUri().toURL();
        }
        return new URLClassLoader(urls, ShadowAndBerFixesSmokeTest.class.getClassLoader());
    }

    private static BytecodeProbe probeWithOverride(ClassLoader loader, String overriddenClass, ClassNode replacement) {
        return new BytecodeProbe(name -> {
            if (overriddenClass.equals(name)) {
                return replacement;
            }
            return readClassNode(loader, name, 0);
        });
    }

    private static ClassNode readClassNode(ClassLoader loader, String dotName, int flags) throws Exception {
        String res = dotName.replace('.', '/') + ".class";
        try (InputStream in = loader.getResourceAsStream(res)) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, flags);
            return node;
        }
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        throw new AssertionError("Missing method " + node.name + "." + name + desc);
    }

    private static boolean callsMethod(MethodNode method, String name) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && name.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static void stampMergedOwner(MethodNode method, String mixinClass) {
        AnnotationNode merged = new AnnotationNode(MIXIN_MERGED_DESC);
        merged.values = List.of("mixin", mixinClass);
        if (method.visibleAnnotations == null) {
            method.visibleAnnotations = new ArrayList<>();
        }
        method.visibleAnnotations.add(merged);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> ResourceKey<T> newTestResourceKey(
            String regNs, String regPath, String locNs, String locPath) throws Exception {
        Constructor<ResourceKey> ctor = ResourceKey.class.getDeclaredConstructor(
                ResourceLocation.class, ResourceLocation.class);
        ctor.setAccessible(true);
        return (ResourceKey<T>) ctor.newInstance(
                new ResourceLocation(regNs, regPath),
                new ResourceLocation(locNs, locPath));
    }

    private static Object unsafeAllocate(Class<?> cls) {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            var f = unsafeClass.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            Object unsafe = f.get(null);
            return unsafeClass.getMethod("allocateInstance", Class.class)
                    .invoke(unsafe, cls);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    private static final class StubBlockEntity extends BlockEntity {
        private final AABB bounds;

        StubBlockEntity(BlockPos pos, AABB bounds) {
            super(null, pos, null);
            this.bounds = bounds;
        }

        @Override
        public AABB getRenderBoundingBox() {
            return bounds;
        }
    }

    public static final class StubRenderType extends RenderType implements RenderTypeAccessor {
        private final boolean sortOnUpload;

        public StubRenderType(String name, boolean sortOnUpload) {
            super(name, null, VertexFormat.Mode.QUADS, 256, false, sortOnUpload,
                    () -> {}, () -> {});
            this.sortOnUpload = sortOnUpload;
        }

        @Override
        public boolean shouldSortOnUpload() {
            return sortOnUpload;
        }
    }

    public static final class StubShard extends RenderStateShard {
        public StubShard(String name) {
            super(name, () -> {}, () -> {});
        }
    }

    private static byte[] readOwnClassBytes(Class<?> cls) throws Exception {
        return readOwnClassBytesByName(cls.getName());
    }

    private static byte[] readOwnClassBytesByName(String dotName) throws Exception {
        String res = dotName.replace('.', '/') + ".class";
        try (InputStream in = ShadowAndBerFixesSmokeTest.class.getClassLoader().getResourceAsStream(res)) {
            if (in == null) {
                throw new IllegalStateException("Missing class resource: " + res);
            }
            return in.readAllBytes();
        }
    }

    private static final class OverridingClassLoader extends ClassLoader {
        private final Map<String, byte[]> overrides;

        OverridingClassLoader(ClassLoader parent, Map<String, byte[]> overrides) {
            super(parent);
            this.overrides = overrides;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            byte[] bytes = overrides.get(name);
            if (bytes != null) {
                Class<?> existing = findLoadedClass(name);
                if (existing == null) {
                    existing = defineClass(name, bytes, 0, bytes.length);
                }
                if (resolve) {
                    resolveClass(existing);
                }
                return existing;
            }
            return super.loadClass(name, resolve);
        }
    }

    private static ShadowGraphReuseCompat.Snapshot withEpoch(ShadowGraphReuseCompat.Snapshot s, long epoch) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), epoch, s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withWorld(ShadowGraphReuseCompat.Snapshot s, Object world) {
        return new ShadowGraphReuseCompat.Snapshot(world, s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withShadowLists(ShadowGraphReuseCompat.Snapshot s, Object lists) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), lists, s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withSpectator(ShadowGraphReuseCompat.Snapshot s, boolean spectator) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), spectator,
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withRenderDist(ShadowGraphReuseCompat.Snapshot s, int rd) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                rd, s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withShadowDist(ShadowGraphReuseCompat.Snapshot s, int sd) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), sd,
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withFrustumClass(ShadowGraphReuseCompat.Snapshot s, Class<?> cls) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), cls, s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withPrimaryMaxDist(ShadowGraphReuseCompat.Snapshot s, double d) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), d,
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withSectionX(ShadowGraphReuseCompat.Snapshot s, int sx) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), sx, s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withCamX(ShadowGraphReuseCompat.Snapshot s, double camX) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), camX, s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withYaw(ShadowGraphReuseCompat.Snapshot s, float yaw) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                yaw, s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withProjM00(ShadowGraphReuseCompat.Snapshot s, float m00) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), m00, s.projM11(), s.projM22(), s.projM32(),
                s.sunX(), s.sunY(), s.sunZ());
    }

    private static ShadowGraphReuseCompat.Snapshot withSun(
            ShadowGraphReuseCompat.Snapshot s, float x, float y, float z) {
        return new ShadowGraphReuseCompat.Snapshot(s.world(), s.shadowRenderLists(), s.spectator(),
                s.renderDistance(), s.shadowRenderDistance(),
                s.irisShadowDistance(), s.epoch(), s.frustumKind(), s.frustumClass(), s.primaryMaxDist(),
                s.secondaryMaxDist(), s.camSecX(), s.camSecY(), s.camSecZ(), s.camX(), s.camY(), s.camZ(),
                s.camYaw(), s.camPitch(), s.projM00(), s.projM11(), s.projM22(), s.projM32(),
                x, y, z);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    private static void assertFalse(boolean cond, String msg) {
        if (cond) {
            throw new AssertionError(msg);
        }
    }
}
