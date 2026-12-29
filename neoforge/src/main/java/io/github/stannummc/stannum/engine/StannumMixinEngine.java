package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.FluidRenderTypeEventBytecodePatcher;
import io.github.stannummc.stannum.compat.FogColorSamplePatcher;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.render.*;
import io.github.stannummc.stannum.engine.terrain.*;
import io.github.stannummc.stannum.engine.worldgen.*;
import io.github.stannummc.stannum.worldgen.*;
import net.neoforged.fml.loading.FMLEnvironment;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.ArrayList;
import io.github.stannummc.stannum.compat.SlashBladeCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.ShetiphianCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher;
import java.util.List;
import java.util.Set;

public final class StannumMixinEngine implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger("Stannum");
    private final BytecodeProbe probe = BytecodeProbe.runtime();

    @Override
    public List<String> getMixins() {
        var result = new ArrayList<String>();
        for (var module : MixinModules.all()) {
            if (!FMLEnvironment.dist.isClient() && module.units().stream().noneMatch(MixinModule.Unit::dedicatedServer)) {
                continue;
            }
            if (!enabled(module.propertyKeys()) || !ModDetector.detect(module, probe).present()) continue;
            for (var unit : module.units()) {
                if (!unit.dedicatedServer() && !FMLEnvironment.dist.isClient()) continue;
                if (!enabled(unit.propertyKeys())
                        || (unit.optInProperty() != null && !Boolean.getBoolean(unit.optInProperty()))) continue;
                probe.clearDiagnostic();
                try {
                    if (unit.compatibilityCheck().test(probe)) {
                        result.addAll(unit.mixinNames());
                    } else {
                        LOGGER.debug("Skipping {}: {}", unit.mixinNames(), probe.lastDiagnostic());
                    }
                } catch (RuntimeException | LinkageError failure) {
                    OptimizationWarnings.fallback(module.id(), unit.mixinNames().toString(), failure);
                }
            }
        }
        if (!result.contains("vanilla.EntityBufferMixin")) {
            result.removeAll(List.of("geckolib.GeoBoneBatchMixin", "geckolib.GeoRendererArenaMixin",
                    "tacz.TacZCubeGeometryMixin", "tacz.TacZPartPoseMixin", "maid.MaidBedrockPartArenaMixin",
                    "vanilla.VertexMultiConsumerDoubleAccess", "vanilla.ShaderVertexTailMixin"));
        }
        LOGGER.debug("Selected Stannum optimizations: {}", result);
        return result;
    }

    private static boolean enabled(List<String> keys) {
        for (String key : keys) {
            if (!Boolean.parseBoolean(System.getProperty(key, "true"))) return false;
        }
        return true;
    }

    public void onLoad(String pkg) { MergedMixinTargetSelector.ensureRegistered(); }
    public String getRefMapperConfig() { return null; }
    public boolean shouldApplyMixin(String target, String name) { return probe.hasClass(target); }
    public void acceptTargets(Set<String> mine, Set<String> others) {}
    public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}

    @Override
    public void postApply(String target, ClassNode node, String name, IMixinInfo info) {
        var transformer = MixinModules.PATCHES.get(name);
        if (transformer != null) {
            if (!transformer.test(node)) LOGGER.debug("Skipped {} after target changed", name);
            return;
        }
        switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "BladeRenderContextMixin" -> io.github.stannummc.stannum.compat.BelatedGiftBladeContextPatcher.patch(node);
            case "CitadelFluidRenderTypeHookMixin" -> FluidRenderTypeEventBytecodePatcher.patchCitadel(node);
            case "LionfishFluidRenderTypeHookMixin" -> FluidRenderTypeEventBytecodePatcher.patchLionfish(node);
            case "BmdMobWardMixin" -> BmdMobWardPatcher.patch(node);
            case "SlashBladeCollisionHookMixin" -> SlashBladeCollisionBytecodePatcher.patchPostApply(target, node);
            case "ShetiphianCollisionHookMixin" -> ShetiphianCollisionBytecodePatcher.patchPostApply(target, node);
            case "PhysicsModelVertexCallbackMixin" -> PhysicsVertexCallbackPatcher.patch(node);
            case "RelicsFluidCollisionMixin" -> io.github.stannummc.stannum.compat.RelicsFluidGuard.apply(node);
            case "ParticleEngineZeroLocalRefMixin" -> ParticleEngineLocalRefPatcher.patch(node);
            case "SingleQuadParticleZeroCiMixin" -> ParticleCallbacks.patch(node);
            case "MeteorParticleEngineHookMixin" -> io.github.stannummc.stannum.compat.MeteorParticleTrailPatcher.patch(node);
            case "OculusBooleanStateZeroCiMixin" -> BooleanStateCirPatcher.patch(node);
            case "ProgramUniformsDeoptMixin" -> OculusShaderDeoptPatcher.patchProgramUniforms(node);
            case "ExtendedShaderDeoptMixin" -> OculusShaderDeoptPatcher.patchExtendedShader(node);
            case "FinalPassBarrierMixin" -> FinalPassBarrierPatcher.patch(node);
            case "TerrainWriteQueueMixin" -> TerrainQueuePatcher.patchQueue(node);
            case "TerrainOcclusionQueueMixin" -> TerrainQueuePatcher.patchCuller(node);
            case "TerrainDrawCommandsMixin" -> TerrainDrawCommandsPatcher.patch(node);
            case "BiomeColorCacheUniformMixin" -> io.github.stannummc.stannum.compat.BiomeColorCacheBytecodePatcher.patch(node);
            case "ChunkMeshingZeroCirMixin" -> ChunkMeshingCirPatcher.patchMeshingTask(node);
            case "FluidRendererZeroAllocMixin" -> ChunkMeshingCirPatcher.patchFluidRenderer(node);
            case "WroughtnautColumnMixin" -> FastNoiseColumnPatcher.patch(node);
            case "TamedAvoidGoalMixin" -> TamedAvoidGoalPatcher.patch(node);
            case "RainbowFurnaceTickMixin" -> RainbowFurnacePatcher.patch(node);
            case "XaeroFastMapMixin", "XaeroMinimapFastHighlighterMixin" -> XaeroFastMapPatcher.patchPostApply(target, node);
            case "SuperbWarfareCannonShellChunkMixin", "SuperbWarfareCannonTicketMixin" ->
                    io.github.stannummc.stannum.compat.superbwarfare.SbwCannonHooks.confirm(name, node);
            case "SuperbWarfareObbWorldQueryMixin" -> SuperbWarfareObbBytecodePatcher.patchPostApply(target, node);
            case "EclipticSeasonsColorMixin" ->
                    io.github.stannummc.stannum.compat.eclipticseasons.EclipticColorBytecodePatcher.patch(node);
            case "VillagerNameKeyMixin" -> VillagerNameKeyPatcher.patch(node);
            case "HierarchicalModelCacheMixin" -> HierarchicalModelCachePatcher.patch(node);
            case "WeatherRendererMixin" -> WeatherRendererExtension.install();
            case "BlockLightSnapshotMixin", "SkyLightSnapshotMixin" -> LightSnapshotPatcher.patch(node);
            case "NumericVertexSortingMixin", "EmbeddiumQuadSortScratchMixin",
                    "EmbeddiumChunkQuadSortScratchMixin" -> EmbeddiumQuadSortPatcher.patch(node, probe);
            case "ImprovedNoisePermutationMixin" -> NativeKernelPatcher.exposeImprovedPairs(node);
            case "NativePerlinNoiseMixin" -> NativeKernelPatcher.patchPerlin(node);
            case "ChunkBufferSorterDirectMixin" -> DirectQuadSortPatcher.patch(node);
            case "NativeMeshUnpackMixin" -> NativeKernelPatcher.patchMesh(node);
            case "BatchNoiseMixin" -> BatchNoisePatcher.patch(target, node);
            case "FastBiomeBatchMixin" -> FastBiomeBatchPatcher.patch(target, node);
            case "ItemModelGeneratorMixin" -> ItemModelSpanPatcher.patch(node);
            case "BeardifierFastMixin" -> BeardifierBytecodePatcher.patchPostApply(target, node);
            case "RandomBlockTickMixin" -> RandomBlockTickPatcher.patch(node);
            case "FluidCacheEmptyMixin" -> ModernFixFluidCachePatcher.patch(node);
            case "ClientFallbackBiomeMixin" -> {
                if (Boolean.parseBoolean(System.getProperty("stannum.skyColorVectors", "true"))) {
                    SkyColorSamplePatcher.patch(node);
                }
            }
            case "FogColorSampleMixin" -> FogColorSamplePatcher.patch(node);
            case "ProtoChunkHeightmapMixin" -> ProtoChunkHeightmapPatcher.patch(node);
            case "ParticleMovementMixin" -> ParticleMovementPatcher.patch(node);
            case "CollisionCursorMixin" -> CollisionCursorPatcher.patch(node);
            case "EntitySectionRangeMixin" -> EntitySectionRangePatcher.patch(node);
            case "SurfaceRuleBiomeConditionMixin" -> SurfaceRuleBiomeConditionHelper.patchPostApply(target, node);
            case "NoiseChunkWrapMixin" -> NoiseChunkWrapHelper.patchPostApply(target, node);
            case "VisGraphZeroAllocMixin" -> ChunkMeshingCirPatcher.patchVisGraph(node);
            case "EntityRendererZeroAllocCullMixin" -> EntityRendererCullPatcher.patch(node);
            case "LivingEntityRendererZeroCiMixin" -> LivingEntityRendererZeroCiPatcher.patch(node);
        }
    }
}
