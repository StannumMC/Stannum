package io.github.stannummc.stannum.engine;

import cpw.mods.modlauncher.Launcher;
import io.github.stannummc.stannum.compat.BelatedGiftBladeContextPatcher;
import io.github.stannummc.stannum.compat.BiomeColorCacheBytecodePatcher;
import io.github.stannummc.stannum.compat.BiomeCornerLookupBytecodePatcher;
import io.github.stannummc.stannum.compat.CapabilityProviderMemoizer;
import io.github.stannummc.stannum.compat.CullLessLeavesBytecodePatcher;
import io.github.stannummc.stannum.compat.FluidRenderTypeEventBytecodePatcher;
import io.github.stannummc.stannum.compat.FogColorSamplePatcher;
import io.github.stannummc.stannum.compat.MeteorParticleTrailPatcher;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.PotsAndMimicsShapeCache;
import io.github.stannummc.stannum.compat.ShetiphianCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.SlashBladeCollisionBytecodePatcher;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticColorBytecodePatcher;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticModelBytecodePatcher;
import io.github.stannummc.stannum.compat.oculus.OculusRenderTypePatcher;
import io.github.stannummc.stannum.compat.oculus.OculusShaderDeoptPatcher;
import io.github.stannummc.stannum.compat.superbwarfare.SbwCannonHooks;
import io.github.stannummc.stannum.engine.render.BlockEntityRenderBbPatcher;
import io.github.stannummc.stannum.engine.render.EmfEtfCachePatcher;
import io.github.stannummc.stannum.engine.render.EntityRendererCullPatcher;
import io.github.stannummc.stannum.engine.render.FinalPassBarrierPatcher;
import io.github.stannummc.stannum.engine.render.HierarchicalModelCachePatcher;
import io.github.stannummc.stannum.engine.render.ItemModelSpanPatcher;
import io.github.stannummc.stannum.engine.render.LivingEntityRendererZeroCiPatcher;
import io.github.stannummc.stannum.engine.render.ModelPartTraversalExtension;
import io.github.stannummc.stannum.engine.render.ParticleEngineLocalRefPatcher;
import io.github.stannummc.stannum.engine.render.PoseStackPoolPatcher;
import io.github.stannummc.stannum.engine.render.ShaderVertexTailPatcher;
import io.github.stannummc.stannum.engine.render.ShadowGraphReusePatcher;
import io.github.stannummc.stannum.engine.render.ShadowPlaneOrderPatcher;
import io.github.stannummc.stannum.engine.render.SkyColorSamplePatcher;
import io.github.stannummc.stannum.engine.render.SubtleEffectsPatcher;
import io.github.stannummc.stannum.engine.render.WeatherRendererExtension;
import io.github.stannummc.stannum.engine.render.WhitelistLogPatcher;
import io.github.stannummc.stannum.engine.terrain.ChunkMeshingCirPatcher;
import io.github.stannummc.stannum.engine.terrain.DirectQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.EmbeddiumQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.IrisQuadSortingPatcher;
import io.github.stannummc.stannum.engine.terrain.LightSnapshotPatcher;
import io.github.stannummc.stannum.engine.terrain.TerrainDrawCommandsPatcher;
import io.github.stannummc.stannum.engine.terrain.TerrainQueuePatcher;
import io.github.stannummc.stannum.engine.terrain.XhfpTerrainBatchPatcher;
import io.github.stannummc.stannum.engine.worldgen.BatchNoisePatcher;
import io.github.stannummc.stannum.engine.worldgen.BiomeClimateBoxingPatcher;
import io.github.stannummc.stannum.engine.worldgen.FastBiomeBatchPatcher;
import io.github.stannummc.stannum.engine.worldgen.FastNoiseColumnPatcher;
import io.github.stannummc.stannum.engine.worldgen.ProtoChunkHeightmapPatcher;
import io.github.stannummc.stannum.worldgen.BeardifierBytecodePatcher;
import io.github.stannummc.stannum.worldgen.NoiseChunkWrapHelper;
import io.github.stannummc.stannum.worldgen.SurfaceRuleBiomeConditionHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Pre-launch per-mod Mixin configuration engine with automatic Mod existence detection.
 *
 * Workflow per {@link MixinModule}:
 * 1) Automatically detects whether the target Mod exists via {@link ModDetector} (Forge LoadingModList +
 *    mods.toml + ASM anchor fallback). Absent mods are skipped in O(1) without touching their Mixins.
 * 2) For every detected Mod, verifies each optimization unit's exact bytecode contract via {@link BytecodeProbe}
 *    so both legacy and upgraded 1.20.1 mod versions work seamlessly without MixinApplyError.
 */
public final class StannumMixinEngine implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/MixinEngine");

    public record Evaluation(
            List<String> activeMixins,
            Map<String, ModDetector.Detection> modDetections,
            Map<String, MixinModule.Status> moduleStatuses,
            Map<String, MixinModule.Status> unitStatuses,
            int detectedModsCount,
            int totalModsCount,
            int activeMixinsCount,
            int totalMixinsCount,
            int activeModulesCount,
            int totalModulesCount,
            int skippedUpstreamCount,
            int skippedModAbsentCount,
            int skippedDisabledCount
    ) {
        public boolean containsMixin(String simpleOrQualifiedName) {
            if (activeMixins.contains(simpleOrQualifiedName)) {
                return true;
            }
            String suffix = "." + simpleOrQualifiedName;
            for (String active : activeMixins) {
                if (active.endsWith(suffix)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static volatile Evaluation latestEvaluation = new Evaluation(
            List.of(), Map.of(), Map.of(), Map.of(),
            0, MixinModules.all().size(), 0, 0, 0, MixinModules.all().size(), 0, 0, 0);

    private BytecodeProbe probe;
    private Consumer<ClassNode> methodProtection;

    public static Evaluation summary() {
        return latestEvaluation;
    }

    public static Evaluation evaluate(BytecodeProbe probe, Properties properties) {
        return evaluate(probe, properties, false);
    }

    static Evaluation evaluate(BytecodeProbe probe, Properties properties, boolean dedicatedServer) {
        MergedMixinTargetSelector.ensureRegistered();
        List<String> active = new ArrayList<>(80);
        Map<String, ModDetector.Detection> detections = new LinkedHashMap<>();
        Map<String, MixinModule.Status> modStatuses = new LinkedHashMap<>();
        Map<String, MixinModule.Status> unitStatuses = new LinkedHashMap<>();
        int detectedMods = 0;
        int totalMixins = 0;
        int activeModules = 0;
        int skippedUpstream = 0;
        int skippedAbsent = 0;
        int skippedDisabled = 0;

        List<MixinModule> modules = MixinModules.all();
        for (MixinModule module : modules) {
            List<MixinModule.Unit> units = dedicatedServer
                    ? module.units().stream().filter(MixinModule.Unit::dedicatedServer).toList()
                    : module.units();
            if (units.isEmpty()) {
                continue;
            }
            ModDetector.Detection detection = ModDetector.detect(module, probe);
            detections.put(module.id(), detection);
            if (detection.present()) {
                detectedMods++;
            }

            boolean moduleEnabled = areAllEnabled(properties, module.propertyKeys());
            if (!moduleEnabled) {
                modStatuses.put(module.id(), MixinModule.Status.SKIPPED_DISABLED);
                for (MixinModule.Unit unit : units) {
                    int count = unit.mixinNames().size();
                    totalMixins += count;
                    skippedDisabled += count;
                    unitStatuses.put(unitKey(module, unit), MixinModule.Status.SKIPPED_DISABLED);
                }
                continue;
            }

            if (!detection.present()) {
                modStatuses.put(module.id(), MixinModule.Status.SKIPPED_MOD_ABSENT);
                for (MixinModule.Unit unit : units) {
                    int count = unit.mixinNames().size();
                    totalMixins += count;
                    skippedAbsent += count;
                    unitStatuses.put(unitKey(module, unit), MixinModule.Status.SKIPPED_MOD_ABSENT);
                }
                continue;
            }

            boolean moduleHasActive = false;
            boolean moduleAllDisabled = true;
            for (MixinModule.Unit unit : units) {
                int count = unit.mixinNames().size();
                totalMixins += count;
                String key = unitKey(module, unit);

                if (!areAllEnabled(properties, unit.propertyKeys())
                        || (unit.optInProperty() != null
                        && !Boolean.parseBoolean(properties.getProperty(unit.optInProperty())))) {
                    unitStatuses.put(key, MixinModule.Status.SKIPPED_DISABLED);
                    skippedDisabled += count;
                    continue;
                }
                moduleAllDisabled = false;

                probe.clearDiagnostic();
                boolean compatible;
                String failure = null;
                try {
                    compatible = unit.compatibilityCheck().test(probe);
                    if (!compatible) {
                        failure = probe.lastDiagnostic();
                    }
                } catch (RuntimeException | LinkageError error) {
                    compatible = false;
                    failure = error.toString();
                    OptimizationWarnings.fallback(key, detection.version(), error);
                } finally {
                    probe.clearDiagnostic();
                }

                if (compatible) {
                    active.addAll(unit.mixinNames());
                    unitStatuses.put(key, MixinModule.Status.ACTIVE);
                    moduleHasActive = true;
                } else {
                    unitStatuses.put(key, MixinModule.Status.SKIPPED_UPSTREAM_CHANGED);
                    skippedUpstream += count;
                    LOGGER.debug("Skipped {} ({}): {}", key, detection.version(),
                            failure == null ? "compatibility rule declined" : failure);
                }
            }

            if (moduleHasActive) {
                activeModules++;
                modStatuses.put(module.id(), MixinModule.Status.ACTIVE);
            } else if (moduleAllDisabled) {
                modStatuses.put(module.id(), MixinModule.Status.SKIPPED_DISABLED);
            } else {
                modStatuses.put(module.id(), MixinModule.Status.SKIPPED_UPSTREAM_CHANGED);
            }
        }

        return new Evaluation(
                Collections.unmodifiableList(active),
                Collections.unmodifiableMap(detections),
                Collections.unmodifiableMap(modStatuses),
                Collections.unmodifiableMap(unitStatuses),
                detectedMods,
                modStatuses.size(),
                active.size(),
                totalMixins,
                activeModules,
                modStatuses.size(),
                skippedUpstream,
                skippedAbsent,
                skippedDisabled
        );
    }

    private static String unitKey(MixinModule module, MixinModule.Unit unit) {
        return module.id() + ":" + String.join("+", unit.simpleMixinNames());
    }

    private static boolean areAllEnabled(Properties properties, List<String> keys) {
        for (String key : keys) {
            if (!isEnabled(properties, key)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isEnabled(Properties properties, String key) {
        String raw = properties.getProperty(key);
        return raw == null || Boolean.parseBoolean(raw);
    }

    private static boolean isDedicatedServer() {
        try {
            Class<?> fmlLoader = Class.forName("net.minecraftforge.fml.loading.FMLLoader",
                    false, StannumMixinEngine.class.getClassLoader());
            Object dist = fmlLoader.getMethod("getDist").invoke(null);
            return dist != null && "DEDICATED_SERVER".equals(dist.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public void onLoad(String mixinPackage) {
        MergedMixinTargetSelector.ensureRegistered();
        this.probe = BytecodeProbe.runtime();
        if (!System.getProperty("stannum.protectedMethods", "").isBlank() && Launcher.INSTANCE != null) {
            Launcher.INSTANCE.environment().findLaunchPlugin("stannum_protected_methods")
                    .ifPresent(plugin -> methodProtection = plugin.getExtension());
        }
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (probe == null) {
            return true;
        }
        return probe.hasClass(targetClassName);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        boolean dedicatedServer = isDedicatedServer();
        if (probe == null) {
            probe = BytecodeProbe.runtime();
        }
        long start = System.nanoTime();
        Evaluation result = evaluate(probe, System.getProperties(), dedicatedServer);
        BytecodeProbe.Stats stats = probe.stats();
        if (Boolean.parseBoolean(System.getProperty("stannum.releaseProbeIndexes", "true"))) {
            probe.discardClassIndexes();
        }
        LOGGER.debug("Mixin probe: {} class lookups, {} method bodies indexed, {} ms",
                stats.classReads(), stats.indexedMethodBodies(), (System.nanoTime() - start) / 1_000_000);
        latestEvaluation = result;
        if (!dedicatedServer && result.containsMixin("ModelPoseResetAccessMixin")) {
            ModelPartTraversalExtension.install();
        }
        if (dedicatedServer) {
            LOGGER.info("Dedicated server: activated {}/{} server-safe Mixins {}",
                    result.activeMixinsCount(), result.totalMixinsCount(), result.activeMixins());
            return new ArrayList<>(result.activeMixins());
        }

        List<String> detectedNames = new ArrayList<>();
        result.modDetections().forEach((modId, det) -> {
            if (det.present()) {
                MixinModule.Status st = result.moduleStatuses().get(modId);
                detectedNames.add(st == MixinModule.Status.ACTIVE ? modId : modId + "(adapted)");
            }
        });
        LOGGER.info("Auto-detected {}/{} target mods {}; activated {}/{} Mixins across {} mod modules "
                        + "(absent-mod skips: {}, upstream-adapted skips: {}, disabled: {})",
                result.detectedModsCount(),
                result.totalModsCount(),
                detectedNames,
                result.activeMixinsCount(),
                result.totalMixinsCount(),
                result.activeModulesCount(),
                result.skippedModAbsentCount(),
                result.skippedUpstreamCount(),
                result.skippedDisabledCount());
        return new ArrayList<>(result.activeMixins());
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        var transformer = MixinModules.PATCHES.get(mixinClassName);
        if (transformer != null) {
            if (!transformer.test(targetClass)) LOGGER.debug("Skipped {} after target changed", mixinClassName);
            return;
        }
        if ("io.github.stannummc.stannum.mixin.superbwarfare.SuperbWarfareObbWorldQueryMixin".equals(mixinClassName)) {
            SuperbWarfareObbBytecodePatcher.patchPostApply(targetClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.vanilla.BeardifierFastMixin".equals(mixinClassName)) {
            BeardifierBytecodePatcher.patchPostApply(targetClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.vanilla.ItemModelGeneratorMixin".equals(mixinClassName)) {
            LOGGER.debug("Generated item span scan on {}: {}", targetClassName,
                    ItemModelSpanPatcher.patch(targetClass) ? "installed" : "skipped (different method body)");
        } else if ("io.github.stannummc.stannum.mixin.vanilla.WeatherRendererMixin".equals(mixinClassName)) {
            WeatherRendererExtension.install();
        } else if ("io.github.stannummc.stannum.mixin.vanilla.ShaderVertexTailMixin".equals(mixinClassName)) {
            LOGGER.debug("Shader entity vertex attribute writes: {}", ShaderVertexTailPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.RandomBlockTickMixin".equals(mixinClassName)) {
            LOGGER.debug("Lazy random tick positions: {}", RandomBlockTickPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.modernfix.FluidCacheEmptyMixin".equals(mixinClassName)) {
            LOGGER.debug("ModernFix empty fluid cache on {}: {}", targetClassName, ModernFixFluidCachePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.eclipticseasons.RandomTickCropGuardMixin".equals(mixinClassName)) {
            LOGGER.debug("Ecliptic Seasons random tick crop guard: {}", RandomBlockTickPatcher.installCropGuard(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.BlockLightSnapshotMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.vanilla.SkyLightSnapshotMixin".equals(mixinClassName)) {
            LOGGER.debug("Light snapshot shards on {}: {}", targetClassName, LightSnapshotPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.alexscaves.AlexsCavesCollisionListsMixin".equals(mixinClassName)) {
            LOGGER.debug("Alex's Caves collision list reuse: {}", AlexsCavesCollisionListPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.flib.ItemCapabilityInitMixin".equals(mixinClassName)) {
            LOGGER.debug("FLib overwritten capability initializer on {}: {}", targetClassName,
                    RedundantCapabilityInitPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.mowziesmobs.WroughtnautColumnMixin".equals(mixinClassName)) {
            LOGGER.debug("Mowzie's Mobs structure noise column reuse: {}", FastNoiseColumnPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.mowziesmobs.TamedAvoidGoalMixin".equals(mixinClassName)) {
            LOGGER.debug("Mowzie's Mobs tamed mob avoidance bypass: {}", TamedAvoidGoalPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.polymorph.RecipeListenerTickMixin".equals(mixinClassName)) {
            LOGGER.debug("Polymorph single recipe listener tick: {}", RecipeListenerTickPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.bomd.BmdMobWardMixin".equals(mixinClassName)) {
            LOGGER.debug("BOMD Mob Ward direct lookup: {}", BmdMobWardPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.ironfurnaces.RainbowFurnaceTickMixin".equals(mixinClassName)) {
            LOGGER.debug("Iron Furnaces loaded-only rainbow links: {}", RainbowFurnacePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.solcarrot.FoodGlobMixin".equals(mixinClassName)) {
            LOGGER.debug("Spice of Life compiled food globs: {}", FoodGlobPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.cerbons.OrientedBoxVerticesMixin".equals(mixinClassName)) {
            LOGGER.debug("Cerbons direct collision corners: {}", AabbCornerPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.pathfinder.PathfinderVariablesMixin".equals(mixinClassName)) {
            LOGGER.debug("Pathfinder lazy variable fallbacks: {}", PathfinderFallbackPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.champions.ChampionHudProfilerMixin".equals(mixinClassName)) {
            LOGGER.debug("Champions HUD profiler scope: {}", ChampionHudProfilerPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.BiomeCornerLookupMixin".equals(mixinClassName)
                && Boolean.parseBoolean(System.getProperty("stannum.biomeCornerDirect", "true"))) {
            LOGGER.debug("Biome corner lookup callback elision: {}", BiomeCornerLookupBytecodePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.ClientFallbackBiomeMixin".equals(mixinClassName)
                && Boolean.parseBoolean(System.getProperty("stannum.skyColorVectors", "true"))) {
            LOGGER.debug("Sky color sample vector reuse: {}", SkyColorSamplePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.TerrainWriteQueueMixin".equals(mixinClassName)) {
            LOGGER.debug("Adaptive terrain queue growth: {}", TerrainQueuePatcher.patchQueue(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.TerrainOcclusionQueueMixin".equals(mixinClassName)) {
            LOGGER.debug("Per-node terrain queue reservation elision: {}", TerrainQueuePatcher.patchCuller(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.BiomeColorCacheUniformMixin".equals(mixinClassName)) {
            LOGGER.debug("BiomeColorCache zero-alloc uniform lookup: {}",
                    BiomeColorCacheBytecodePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsColorMixin".equals(mixinClassName)) {
            LOGGER.debug("Ecliptic Seasons zero-alloc color resolvers: {} methods",
                    EclipticColorBytecodePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsModelMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.eclipticseasons.EclipticSeasonsExtraModelMixin".equals(mixinClassName)) {
            LOGGER.debug("Ecliptic Seasons zero-alloc model resolvers on {}: {} methods",
                    targetClassName, EclipticModelBytecodePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.FogColorSampleMixin".equals(mixinClassName)) {
            LOGGER.debug("Fog color zero-Vec3 cubic sampler: {}",
                    FogColorSamplePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.abelatedgift.BladeRenderContextMixin".equals(mixinClassName)) {
            LOGGER.debug("A Belated Gift BladeRenderContext fast stack: {}",
                    BelatedGiftBladeContextPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.meteorshower.MeteorParticleEngineHookMixin".equals(mixinClassName)) {
            LOGGER.debug("Meteor Shower particle trail skip guard: {}",
                    MeteorParticleTrailPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.culllessleaves.CullLessLeavesSliceMixin".equals(mixinClassName)) {
            LOGGER.debug("CullLessLeaves zero-alloc leaf-line check: {}",
                    CullLessLeavesBytecodePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.citadel.CitadelFluidRenderTypeHookMixin".equals(mixinClassName)) {
            LOGGER.debug("Citadel fluid render type event guard: {}",
                    FluidRenderTypeEventBytecodePatcher.patchCitadel(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.lionfishapi.LionfishFluidRenderTypeHookMixin".equals(mixinClassName)) {
            LOGGER.debug("LionfishAPI fluid render type event guard: {}",
                    FluidRenderTypeEventBytecodePatcher.patchLionfish(targetClass));
        } else if (TacZArcanaSurfacePatcher.CUBE_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("TacZ original polygons for Arcana on {}: {}", targetClassName, TacZArcanaSurfacePatcher.patchCube(targetClass));
        } else if (TacZArcanaSurfacePatcher.PART_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("TacZ original surface compile for Arcana on {}: {}", targetClassName, TacZArcanaSurfacePatcher.patchPart(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.taczexpands.ArcanaResourceBudgetMixin".equals(mixinClassName)) {
            LOGGER.debug("Arcana resource cache snapshot: {}", ArcanaResourcePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.taczexpands.ArcanaGunIdCacheMixin".equals(mixinClassName)) {
            LOGGER.debug("Arcana cached gun and display ID lookups: {}", ArcanaGunLookupPatcher.patchGunIds(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.taczexpands.ArcanaAttachmentLookupMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.taczexpands.ArcanaGunSkillLookupMixin".equals(mixinClassName)) {
            LOGGER.debug("Arcana resource list lookup on {}: {}", targetClassName, ArcanaGunLookupPatcher.patchAttachments(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.taczexpands.ArcanaCameraSelectionMixin".equals(mixinClassName)) {
            LOGGER.debug("Arcana camera candidate selection: {}", ArcanaCameraSelectionPatcher.patch(targetClass));
        } else if (RulebreakerInventoryPatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Rulebreaker indexed equipment scan: {}", RulebreakerInventoryPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.tacztest.RulebreakerFieldCensusMixin".equals(mixinClassName)) {
            LOGGER.debug("Rulebreaker field-only class scan: {}", RulebreakerFieldCensusPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.tacztest.RulebreakerStarsLookupMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.tacztest.RulebreakerBossLookupMixin".equals(mixinClassName)) {
            LOGGER.debug("Rulebreaker entity lookup on {}: {}", targetClassName, RulebreakerEntityLookupPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.ProtoChunkHeightmapMixin".equals(mixinClassName)) {
            LOGGER.debug("ProtoChunk heightmap iterators replaced: {}", ProtoChunkHeightmapPatcher.patch(targetClass));
        } else if (NativeKernelPatcher.PERLIN_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Rust Perlin octave entry applied: {}", NativeKernelPatcher.patchPerlin(targetClass));
        } else if (NativeKernelPatcher.IMPROVED_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Rust Perlin permutation source verified: {}", NativeKernelPatcher.exposeImprovedPairs(targetClass));
        } else if (NativeKernelPatcher.MESH_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Rust Embeddium mesh palette entry applied: {}", NativeKernelPatcher.patchMesh(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.ParticleMovementMixin".equals(mixinClassName)) {
            LOGGER.debug("Particle collision result branches replaced: {}", ParticleMovementPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.CollisionCursorMixin".equals(mixinClassName)) {
            LOGGER.debug("Incremental block collision cursor: {}", CollisionCursorPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.EntitySectionRangeMixin".equals(mixinClassName)) {
            LOGGER.debug("Direct entity section range iterator: {}", EntitySectionRangePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.VillagerNameKeyMixin".equals(mixinClassName)) {
            LOGGER.debug("Forge villager name key reuse: {}", VillagerNameKeyPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.TerrainDrawCommandsMixin".equals(mixinClassName)) {
            LOGGER.debug("Embeddium sparse terrain commands: {}", TerrainDrawCommandsPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.PhysicsModelVertexCallbackMixin".equals(mixinClassName)) {
            LOGGER.debug("Unused Physics Mod vertex callback removed on {}: {}",
                    targetClassName, PhysicsVertexCallbackPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.EmbeddiumQuadSortScratchMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.embeddium.EmbeddiumChunkQuadSortScratchMixin".equals(mixinClassName)) {
            LOGGER.debug("Embeddium reusable sort workspace: {}", EmbeddiumQuadSortPatcher.patch(targetClass, probe));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.NumericVertexSortingMixin".equals(mixinClassName)) {
            LOGGER.debug("Numeric vertex sort: {}", EmbeddiumQuadSortPatcher.patch(targetClass, probe));
        } else if ("io.github.stannummc.stannum.mixin.oculus.IrisQuadSortingBufferMixin".equals(mixinClassName)) {
            LOGGER.debug("Iris transient quad sort centers: {}", IrisQuadSortingPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.FinalPassBarrierMixin".equals(mixinClassName)) {
            LOGGER.debug("Oculus final pass barrier coalesced: {}", FinalPassBarrierPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.ShadowPlaneOrderMixin".equals(mixinClassName)) {
            LOGGER.debug("Oculus coherent shadow plane checks: {}", ShadowPlaneOrderPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddiumplus.EmbeddiumPlusWhitelistLogMixin".equals(mixinClassName)) {
            LOGGER.debug("Embeddium++ render whitelist diagnostic deferred: {}", WhitelistLogPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.ExtendedShaderDeoptMixin".equals(mixinClassName)) {
            LOGGER.debug("Oculus ExtendedShader deopt elimination: {}",
                    OculusShaderDeoptPatcher.patchExtendedShader(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.ProgramUniformsDeoptMixin".equals(mixinClassName)) {
            LOGGER.debug("Oculus ProgramUniforms deopt elimination: {}",
                    OculusShaderDeoptPatcher.patchProgramUniforms(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.OculusMeshingRenderTypesMixin".equals(mixinClassName)) {
            LOGGER.debug("Oculus chunk meshing render-type fast lookup: {}",
                    OculusRenderTypePatcher.patchMeshingTask(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.OculusItemBlockRenderTypesMixin".equals(mixinClassName)) {
            LOGGER.debug("Oculus ItemBlockRenderTypes fast lookup: {}",
                    OculusRenderTypePatcher.patchItemBlockRenderTypes(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.SurfaceRuleBiomeConditionMixin".equals(mixinClassName)) {
            SurfaceRuleBiomeConditionHelper.patchPostApply(targetClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.vanilla.NoiseChunkWrapMixin".equals(mixinClassName)) {
            NoiseChunkWrapHelper.patchPostApply(targetClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.slashblade.SlashBladeCollisionHookMixin".equals(mixinClassName)) {
            SlashBladeCollisionBytecodePatcher.patchPostApply(targetClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.shetiphiancore.ShetiphianCollisionHookMixin".equals(mixinClassName)) {
            ShetiphianCollisionBytecodePatcher.patchPostApply(targetClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.potsandmimics.PotsAndMimicsShapeMixin".equals(mixinClassName)) {
            PotsAndMimicsShapeCache.patchPostApply(targetClass);
        } else if ("io.github.stannummc.stannum.mixin.superbwarfare.SuperbWarfareCannonShellChunkMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.superbwarfare.SuperbWarfareCannonTicketMixin".equals(mixinClassName)) {
            SbwCannonHooks.confirm(mixinClassName, targetClass);
        } else if ("io.github.stannummc.stannum.mixin.goety.GoetyCapProvidersMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.lrtactical.LRTacticalCapProvidersMixin".equals(mixinClassName)
                || "io.github.stannummc.stannum.mixin.ysm.YsmCapabilityProvidersMixin".equals(mixinClassName)) {
            CapabilityProviderMemoizer.patchPostApply(targetClass);
        } else if (ShadowGraphReusePatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Oculus/Embeddium shadow graph reuse & flat frustum on {}: {}",
                    targetClassName, ShadowGraphReusePatcher.patchPostApply(targetClassName, targetClass));
        } else if (CagedMobsShadowPatcher.CAGED_MOBS_MIXIN.equals(mixinClassName)
                || CagedMobsShadowPatcher.SHADOW_BER_DISTANCE_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Shadow BER culling on {}: {}",
                    targetClassName, CagedMobsShadowPatcher.patchPostApply(targetClassName, targetClass));
        } else if (EmfEtfCachePatcher.EMF_MIXIN.equals(mixinClassName)
                || EmfEtfCachePatcher.ETF_MIXIN.equals(mixinClassName)
                || EmfEtfCachePatcher.OUTER_WRAPPED_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("EMF/ETF/OuterWrapped allocation fix on {}: {}",
                    targetClassName, EmfEtfCachePatcher.patchPostApply(targetClassName, targetClass));
        } else if ("io.github.stannummc.stannum.mixin.subtleeffects.SubtleEffectsCommonLogicMixin".equals(mixinClassName)) {
            LOGGER.debug("SubtleEffects scalar frustum culling: {}",
                    SubtleEffectsPatcher.patchCommonMixinLogic(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.subtleeffects.SubtleEffectsUtilMixin".equals(mixinClassName)) {
            LOGGER.debug("SubtleEffects cached BCWP pack check: {}",
                    SubtleEffectsPatcher.patchUtil(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.SingleQuadParticleZeroCiMixin".equals(mixinClassName)) {
            LOGGER.debug("SingleQuadParticle HEAD CallbackInfo stripped: {}",
                    SubtleEffectsPatcher.patchSingleQuadParticle(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.ChunkMeshingZeroCirMixin".equals(mixinClassName)) {
            LOGGER.debug("ChunkBuilderMeshingTask unused CIRs eliminated: {}",
                    ChunkMeshingCirPatcher.patchMeshingTask(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.embeddium.FluidRendererZeroAllocMixin".equals(mixinClassName)) {
            LOGGER.debug("FluidRenderer zero-alloc sites patched: {}",
                    ChunkMeshingCirPatcher.patchFluidRenderer(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.eclipticseasons.BiomeClimateBoxingMixin".equals(mixinClassName)) {
            LOGGER.debug("BiomeClimateManager zero-boxing methods patched: {}",
                    BiomeClimateBoxingPatcher.patchClimateManager(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.eclipticseasons.BiomeBaseTempZeroCirMixin".equals(mixinClassName)) {
            LOGGER.debug("Biome.getBaseTemperature CIR eliminated: {}",
                    BiomeClimateBoxingPatcher.patchBiomeBaseTemp(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.PoseStackPoolMixin".equals(mixinClassName)) {
            LOGGER.debug("PoseStack bounded pool installed: {}",
                    PoseStackPoolPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.oculus.OculusBooleanStateZeroCiMixin".equals(mixinClassName)) {
            LOGGER.debug("GlStateManager$BooleanState CI inlined: {}",
                    BooleanStateCirPatcher.patch(targetClass));
        } else if (AdvancedModelBoxArenaPatcher.MODEL_BOX_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("LLibrary ModelBox arena packing: {}",
                    AdvancedModelBoxArenaPatcher.patchModelBox(targetClass));
        } else if (AdvancedModelBoxArenaPatcher.ADVANCED_RENDERER_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("LLibrary AdvancedModelRenderer batch hook: {}",
                    AdvancedModelBoxArenaPatcher.patchAdvancedRenderer(targetClass));
        } else if (AdvancedModelBoxArenaPatcher.BASIC_RENDERER_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("LLibrary BasicModelRenderer translateRotate zero-alloc: {}",
                    AdvancedModelBoxArenaPatcher.patchBasicRenderer(targetClass));
        } else if (BatchNoisePatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Batch worldgen noise on {}: {}",
                    targetClassName, BatchNoisePatcher.patch(targetClassName, targetClass));
        } else if (FastBiomeBatchPatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Noise Boost batch biome climate on {}: {}",
                    targetClassName, FastBiomeBatchPatcher.patch(targetClassName, targetClass));
        } else if (XhfpTerrainBatchPatcher.XHFP_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Oculus XHFPTerrainVertex deferred finalizer: {}",
                    XhfpTerrainBatchPatcher.patchXhfpVertex(targetClass));
        } else if (XhfpTerrainBatchPatcher.BUILDER_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Embeddium ChunkMeshBufferBuilder XHFP slice flush: {}",
                    XhfpTerrainBatchPatcher.patchChunkMeshBufferBuilder(targetClass));
        } else if (DirectQuadSortPatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Embeddium ChunkBufferSorter direct zero-copy sort: {}",
                    DirectQuadSortPatcher.patch(targetClass));
        } else if (GeckoLibArenaPatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("GeckoLib GeoRenderer NativeEntityArena hook: {}",
                    GeckoLibArenaPatcher.patchGeoRenderer(targetClass));
        } else if (MaidBedrockArenaPatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Touhou Little Maid BedrockPart NativeEntityArena hook: {}",
                    MaidBedrockArenaPatcher.patchBedrockPart(targetClass));
        } else if (XaeroFastMapPatcher.WORLDMAP_MIXIN.equals(mixinClassName)
                || XaeroFastMapPatcher.MINIMAP_MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Xaero fast map optimization on {}: {}",
                    targetClassName, XaeroFastMapPatcher.patchPostApply(targetClassName, targetClass));
        } else if (BlockEntityRenderBbPatcher.MIXIN.equals(mixinClassName)) {
            LOGGER.debug("Forge BlockEntity static render AABB cache on {}: {}",
                    targetClassName, BlockEntityRenderBbPatcher.patchPostApply(targetClassName, targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.HierarchicalModelCacheMixin".equals(mixinClassName)) {
            LOGGER.debug("HierarchicalModel descendant lookup cache installed: {}",
                    HierarchicalModelCachePatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.ParticleEngineZeroLocalRefMixin".equals(mixinClassName)) {
            LOGGER.debug("ParticleEngine read-only LocalRefImpl eliminated: {}",
                    ParticleEngineLocalRefPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.VisGraphZeroAllocMixin".equals(mixinClassName)) {
            LOGGER.debug("VisGraph zero-alloc BFS installed: {}",
                    ChunkMeshingCirPatcher.patchVisGraph(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.EntityRendererZeroAllocCullMixin".equals(mixinClassName)) {
            LOGGER.debug("EntityRenderer zero-alloc frustum culling installed: {}",
                    EntityRendererCullPatcher.patch(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.subtleeffects.SubtleEffectsParticlePassMixin".equals(mixinClassName)) {
            LOGGER.debug("SubtleEffects ParticleEngine per-pass frustum hoist installed: {}",
                    SubtleEffectsPatcher.patchParticleEnginePass(targetClass));
        } else if ("io.github.stannummc.stannum.mixin.vanilla.LivingEntityRendererZeroCiMixin".equals(mixinClassName)) {
            LOGGER.debug("LivingEntityRenderer unused CallbackInfo allocations eliminated: {}",
                    LivingEntityRendererZeroCiPatcher.patch(targetClass));
        }
        if (methodProtection != null) methodProtection.accept(targetClass);
    }
}
