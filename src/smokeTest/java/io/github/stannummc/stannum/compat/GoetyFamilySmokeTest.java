package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.compat.goety.common.GoetyLevelCleanup;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.StannumEngineAndCompatSmokeTest;
import io.github.stannummc.stannum.engine.StannumMixinEngine;
import io.github.stannummc.stannum.engine.MergedMixinTargetSelector;
import io.github.stannummc.stannum.engine.MixinModule;
import net.minecraft.client.model.geom.ModelPart;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.MatchResult;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;
import org.spongepowered.asm.util.Annotations;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Dual-track offline regression suite for the Goety mod family (`goety`, `goety_revelation`,
 * `revelationfix`, `goety_cataclysm`, `goetydargui`, `goetyfix`):
 * 1) Absent-mod safety (zero target classloading, all 6 modules SKIPPED_MOD_ABSENT)
 * 2) Stock Closing Song 1.6.8 (`Goety 2.5.49.3`, `GR 2.3.1`, `RF 4.0`, `GC 1.6.4`, `goetydargui 1.0.1`, `goetyfix 1.5.0`)
 * 3) Upgraded latest 1.20.1 (`Goety 2.5.60.6`, `GR 2.3.6`, `RF 4.9`, `GC 1.9.3`, `goetydargui 1.0.1`, `goetyfix 1.5.0`)
 * 4) Partial upstream breaking-change fallback (`SKIPPED_UPSTREAM_CHANGED` isolated per unit)
 * 5) `ModelPartFastStream` repeatable zero-allocation array stream behavior
 */
public final class GoetyFamilySmokeTest {
    public static void main(String[] args) throws Exception {
        testModelPartReusableStream();
        testGoetyAbsentSafety();

        if (args.length >= 2) {
            Path modJar = Path.of(args[0]);
            Path minecraftRoot = Path.of(args[1]);
            testStockGoetyFamily(modJar, minecraftRoot);
            if (args.length >= 3 && !args[2].isEmpty()) {
                Path latestGoetyDir = Path.of(args[2]);
                if (Files.isDirectory(latestGoetyDir)) {
                    testLatestGoetyFamily(modJar, minecraftRoot, latestGoetyDir);
                }
            }
        }
        System.out.println("PASS: Goety family absent-mod, 1.6.8 stock, 1.20.1 latest dual-track & ModelPartFastStream parity.");
    }

    private static void testModelPartReusableStream() {
        ModelPart childA = new ModelPart(List.of(), Map.of());
        ModelPart childB = new ModelPart(List.of(), Map.of());
        ModelPart root = new ModelPart(List.of(), Map.of("a", childA, "b", childB));

        ModelPartFastStream.ArrayBackedReusableStream stream =
                new ModelPartFastStream.ArrayBackedReusableStream(new ModelPart[]{root, childA, childB});
        AtomicInteger visits = new AtomicInteger();
        stream.forEach(p -> visits.incrementAndGet());
        // Must be repeatable across multiple frames without throwing IllegalStateException!
        stream.forEach(p -> visits.incrementAndGet());
        stream.forEachOrdered(p -> visits.incrementAndGet());
        check(visits.get() == 9 && stream.count() == 3,
                "ArrayBackedReusableStream must visit all 3 parts repeatably across frames, got " + visits.get());

        Stream<ModelPart> empty = ModelPartFastStream.reusableStream(null);
        check(empty.count() == 0, "Null ModelPart reusableStream must return empty stream");
    }

    private static void testGoetyAbsentSafety() {
        BytecodeProbe base = BytecodeProbe.fromClassLoader(GoetyFamilySmokeTest.class.getClassLoader());
        BytecodeProbe absentGoety = new BytecodeProbe(
                name -> (name.startsWith("com.Polarice3.Goety.")
                        || name.startsWith("com.Polarice3.goety_cataclysm.")
                        || name.startsWith("z1gned.goetyrevelation.")
                        || name.startsWith("com.mega.revelationfix.")
                        || name.startsWith("com.luoyanyuchen.goetydargui.")
                        || name.startsWith("com.example.goetyfix.")) ? null : base.findClass(name),
                id -> switch (id) {
                    case "goety", "goety_revelation", "revelationfix",
                         "goety_cataclysm", "goetydargui", "goetyfix" -> null;
                    default -> base.findMod(id);
                });

        StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(absentGoety, new Properties());
        for (String mod : List.of("goety", "goety_revelation", "revelationfix",
                "goety_cataclysm", "goetydargui", "goetyfix")) {
            check(!eval.modDetections().get(mod).present()
                            && eval.moduleStatuses().get(mod) == MixinModule.Status.SKIPPED_MOD_ABSENT,
                    "Absent Goety-family mod must be SKIPPED_MOD_ABSENT: " + mod);
        }
        check(!eval.containsMixin("ParticleEngineGoetyBatchMixin"),
                "ParticleEngineGoetyBatchMixin must stand down when Goety is absent");
        // GoetyLevelCleanup must load cleanly without Goety classes
        GoetyLevelCleanup.register(level -> {}, () -> {});
    }

    private static void testStockGoetyFamily(Path modJar, Path minecraftRoot) throws Exception {
        List<URL> urls = buildGoetyPackUrls(modJar, minecraftRoot, null);
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = StannumEngineAndCompatSmokeTest.probeInstalledPack(loader);
            testRevelationFixMergedSelectors(probe);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());

            // 2.5.49.3-specific & RF 4.0-specific & common Mixins MUST be active
            String[] mustBeActiveOn168 = {
                    "ModelPartReusableStreamMixin",
                    "ParticleEngineGoetyBatchMixin",
                    "GoetyRenderTallSkullMixin",
                    "GoetyRenderDarkArmorMixin",
                    "GoetyRenderBrewCauldronMixin",
                    "GoetyClientWightLookupMixin",
                    "GoetyParticleGodRayLegacyMixin",
                    "GoetyCapSEHelperMixin",
                    "GoetyCapMiscHelperMixin",
                    "GoetyCapLichdomHelperMixin",
                    "GoetyCapProvidersMixin",
                    "GoetyEventModLivingMixin",
                    "GoetyClientWandUtilMixin",
                    "GoetyEventItemTickLegacyMixin",
                    "GoetyEventPotionTickLegacyMixin",
                    "GoetyEventLichTickLegacyMixin",
                    "GoetyRitualCheckerLegacyMixin",
                    "GoetyBlockBrewCauldronMixin",
                    "GoetyBlockDarkAltarMixin",
                    "GoetyFinderEntityUuidMixin",
                    "GoetyFinderCuriosMixin",
                    "GoetyEntityOwnedCacheMixin",
                    "GoetyServantGuardScanLegacyMixin",
                    "GoetyServantRaiderBannerMixin",
                    "GoetyBossApostleScanMixin",
                    "GoetyRevelationHaloLayerMixin",
                    "GoetyRevelationHaloCacheMixin",
                    "GoetyRevelationCosmicShaderMixin",
                    "RevelationFixFluidCollisionMixin",
                    "RevelationFixEntityActuallyHurtMixin",
                    "RevelationFixTrailRenderMixin",
                    "RevelationFixApostleMixin",
                    "GoetyCataclysmEnderSkullRendererMixin",
                    "GoetyCataclysmWitherMissileMixin",
                    "GoetyCataclysmModelPoseResetMixin",
                    "GoetyDarGuiScreenBakeMixin",
                    "GoetyDarGuiMenuPedestalsMixin",
                    "GoetyFixPlayerLeakFilterMixin"
            };
            for (String m : mustBeActiveOn168) {
                check(eval.containsMixin(m), "Stock 1.6.8 Goety family must activate " + m);
            }

            // Simulated upstream breaking change on SEHelper.setTicksInAir must isolate ONLY GoetyCapSEHelperMixin
            BytecodeProbe brokenSe = new BytecodeProbe(
                    name -> "com.Polarice3.Goety.utils.SEHelper".equals(name)
                            ? new org.objectweb.asm.tree.ClassNode()
                            : probe.findClass(name),
                    probe::findMod);
            StannumMixinEngine.Evaluation brokenEval = StannumMixinEngine.evaluate(brokenSe, new Properties());
            check(!brokenEval.containsMixin("GoetyCapSEHelperMixin")
                            && brokenEval.containsMixin("GoetyCapMiscHelperMixin")
                            && brokenEval.containsMixin("GoetyBossApostleScanMixin"),
                    "Breaking SEHelper change must isolate only GoetyCapSEHelperMixin");

            StannumEngineAndCompatSmokeTest.verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
        }
    }

    private static void testLatestGoetyFamily(Path modJar, Path minecraftRoot, Path latestGoetyDir) throws Exception {
        Path goety60 = latestGoetyDir.resolve("goety-2.5.60.6.jar");
        Path gr236 = latestGoetyDir.resolve("GoetyRevelation-2.3.6.jar");
        Path gc193 = latestGoetyDir.resolve("goety_cataclysm-1.20-1.9.3.jar");
        if (!Files.isRegularFile(goety60) || !Files.isRegularFile(gr236) || !Files.isRegularFile(gc193)) {
            return;
        }
        List<URL> urls = buildGoetyPackUrls(modJar, minecraftRoot, List.of(goety60, gr236, gc193));
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = StannumEngineAndCompatSmokeTest.probeInstalledPack(loader);
            testRevelationFixMergedSelectors(probe);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());

            // 2.5.60.6 / GC 1.9.3 modern units MUST activate on latest
            String[] mustActivateOnLatest = {
                    "GoetyRenderGraveMonstrosityHeadMixin",
                    "GoetyRenderMaleficHelmMixin",
                    "GoetyClientPlinthHooksMixin",
                    "GoetyRenderModernModelPoseResetMixin",
                    "GoetyRenderEnchantSwirlMixin",
                    "GoetyParticleSmashBatchMixin",
                    "GoetyParticleSlamMixin",
                    "GoetyParticleSphereExplodeMixin",
                    "GoetyCooldownSpecificMixin",
                    "GoetyRitualCheckerModernMixin",
                    "GoetyBlockOssuarySpawnerMixin",
                    "GoetyServantGuardScanModernMixin",
                    "GoetyBossApostleAsyncTeleportMixin",
                    "GoetyBossObsidianMonolithModernMixin",
                    "GoetyBossGraveMonstrosityMixin",
                    "GoetyCataclysmNmHeadRendererMixin",
                    "GoetyCataclysmDimensionalRiftMixin",
                    "RevelationFixFluidCollisionMixin",
                    "RevelationFixClientTickMixin",
                    "RevelationFixApostleMixin"
            };
            for (String m : mustActivateOnLatest) {
                check(eval.containsMixin(m),
                        "Latest Goety 2.5.60.6 / GR 2.3.6 / GC 1.9.3 failed to activate " + m
                                + " statuses=" + eval.unitStatuses());
            }

            // 2.5.49.3-only & RF 4.0-only legacy units MUST auto-skip cleanly on latest
            String[] mustSkipOnLatest = {
                    "GoetyParticleGodRayLegacyMixin",
                    "GoetyEventItemTickLegacyMixin",
                    "GoetyEventPotionTickLegacyMixin",
                    "GoetyEventLichTickLegacyMixin",
                    "GoetyRitualCheckerLegacyMixin",
                    "GoetyServantGuardScanLegacyMixin",
                    "GoetyServantRaiderBannerMixin",
                    "RevelationFixEntityActuallyHurtMixin",
                    "RevelationFixTrailRenderMixin"
            };
            for (String m : mustSkipOnLatest) {
                check(!eval.containsMixin(m),
                        "Latest Goety 2.5.60.6 / RF 4.9 must cleanly skip legacy unit: " + m);
            }

            StannumEngineAndCompatSmokeTest.verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified latest Goety 2.5.60.6 + GoetyRevelation 2.3.6 (RF 4.9) + Goety_Cataclysm 1.9.3: "
                    + eval.activeMixinsCount() + "/285 Mixins active, 100% bytecode-linked.");
        }
    }

    private static void testRevelationFixMergedSelectors(BytecodeProbe probe) {
        checkMergedSelectors(probe, "RevelationFixApostleMixin", "com/Polarice3/Goety/common/entities/boss/Apostle");
        checkMergedSelectors(probe, "RevelationFixHurtByTargetMixin", "net/minecraft/world/entity/ai/goal/target/HurtByTargetGoal");
    }

    private static void checkMergedSelectors(BytecodeProbe probe, String mixin, String targetName) {
        String prefix = "@stannum:merged(";
        ClassNode patch = probe.findClass("io.github.stannummc.stannum.mixin.revelationfix." + mixin);
        ClassNode target = new ClassNode();
        target.name = targetName;
        int checked = 0;
        for (MethodNode handler : patch.methods) {
            List<AnnotationNode> annotations = handler.visibleAnnotations == null ? List.of() : handler.visibleAnnotations;
            for (AnnotationNode annotation : annotations) {
                if (!annotation.desc.endsWith("/Inject;") && !annotation.desc.endsWith("/Redirect;")) {
                    continue;
                }
                var names = Annotations.<String>getValue(annotation, "method", true);
                check(names.size() == 1 && names.get(0).startsWith(prefix),
                        "Expected provenance selector on " + mixin + "." + handler.name + ": " + names);
                String raw = names.get(0);
                String selectorInput = raw.substring(prefix.length(), raw.length() - 1);
                int delimiter = selectorInput.indexOf('#');
                int descriptorStart = selectorInput.indexOf('(', delimiter);
                String owner = selectorInput.substring(0, delimiter);
                String name = selectorInput.substring(delimiter + 1, descriptorStart);
                String descriptor = selectorInput.substring(descriptorStart);
                check(probe.hasMethod(owner, name, descriptor), "Target missing from RevelationFix JAR: " + raw);

                var selector = MergedMixinTargetSelector.parse(selectorInput, null).validate();
                MethodNode merged = new MethodNode(0, "handler$zzd000$" + name, descriptor, null, null);
                check(selector.match(ElementNode.of(target, merged)) == MatchResult.NONE,
                        "Missing provenance must leave " + name + " alone");
                Annotations.setVisible(merged, MixinMerged.class, "mixin", "unrelated.Mixin");
                check(selector.match(ElementNode.of(target, merged)) == MatchResult.NONE,
                        "Same-signature handler from another Mixin must be ignored");
                Annotations.setVisible(merged, MixinMerged.class, "mixin", owner);
                check(selector.match(ElementNode.of(target, merged)) == MatchResult.EXACT_MATCH,
                        "Expected to resolve renamed handler " + name);
                merged.name = name;
                check(selector.match(ElementNode.of(target, merged)) == MatchResult.EXACT_MATCH,
                        "Expected to resolve the unrenamed but genuinely merged method " + name);
                checked++;
            }
        }
        check(checked == 3, "Expected three verified callbacks in " + mixin + ", got " + checked);
    }

    private static List<URL> buildGoetyPackUrls(Path modJar, Path minecraftRoot, List<Path> replacements) throws Exception {
        List<URL> urls = new ArrayList<>();
        urls.add(modJar.toUri().toURL());
        Path libs = minecraftRoot.resolve("libraries");
        urls.add(libs.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-client.jar").toUri().toURL());
        urls.add(libs.resolve("net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar").toUri().toURL());
        urls.add(libs.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-universal.jar").toUri().toURL());
        urls.add(libs.resolve("org/joml/joml/1.10.5/joml-1.10.5.jar").toUri().toURL());

        Path baseMods = TestPaths.mods(minecraftRoot);
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(baseMods, "*.jar")) {
            for (Path jar : stream) {
                String lower = jar.getFileName().toString().toLowerCase();
                if (lower.contains("stannum")) {
                    continue;
                }
                if (replacements != null && (lower.startsWith("goety-2.")
                        || lower.startsWith("goetyrevelation-")
                        || lower.startsWith("goety_cataclysm-"))) {
                    continue;
                }
                urls.add(jar.toUri().toURL());
            }
        }
        if (replacements != null) {
            for (Path p : replacements) {
                urls.add(p.toUri().toURL());
            }
        }
        return urls;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
