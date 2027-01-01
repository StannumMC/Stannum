package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.compat.FoodGlobMatcher;
import io.github.stannummc.stannum.compat.YsmInventoryPreview;
import io.github.stannummc.stannum.config.PerformanceSettings.Profile;
import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.engine.render.FinalPassBarrierPatcher;
import io.github.stannummc.stannum.engine.render.ModelPoseResetPatcher;
import io.github.stannummc.stannum.engine.terrain.EmbeddiumQuadSortPatcher;
import io.github.stannummc.stannum.engine.terrain.IrisQuadSortingPatcher;
import io.github.stannummc.stannum.engine.terrain.LightSnapshotPatcher;
import io.github.stannummc.stannum.engine.worldgen.FastNoiseColumnPatcher;
import io.github.stannummc.stannum.natives.NativeKernels;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.apache.maven.artifact.versioning.VersionRange;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class StannumEngineAndCompatSmokeTest {
    private static final long MIB = 1024L * 1024L;
    private static final int REGISTERED_MIXINS = 615;
    private static final Set<String> NATIVE_ONLY_STOCK = Set.of(
            "minecraft:BatchNoiseChunkAccessMixin+BatchNoiseSliceProviderMixin+BatchNoiseMixin",
            "embeddium:NativeMeshUnpackMixin",
            "embeddium:ChunkMeshBufferBuilderXhfpMixin",
            "embeddium:ChunkBufferSorterDirectMixin",
            "oculus:XhfpTerrainVertexBatchMixin",
            "geckolib:GeoRendererArenaMixin",
            "touhou_little_maid:MaidBedrockPartArenaMixin");

    private static int missingNativeMixins() {
        return NativeKernels.hasBundledNativeLibrary() ? 0 : 9;
    }

    public static void main(String[] args) throws Exception {
        testAdaptiveSettings();
        testMavenUnboundedVersionRange();
        testSharedBytecodeProbe();
        testEngineModuleTogglesAndSyntheticUpgrades();

        if (args.length >= 2) {
            Path modJar = Path.of(args[0]);
            Path minecraftRoot = Path.of(args[1]);
            Path upgradedModsDir = args.length >= 3 && !args[2].isEmpty() ? Path.of(args[2]) : null;
            Path sbwDir = args.length >= 4 && !args[3].isEmpty() ? Path.of(args[3]) : null;

            testPerModClassificationAndNoOrphans(modJar);
            testBaselineModpack(modJar, minecraftRoot);

            if (sbwDir != null && Files.isDirectory(sbwDir)) {
                Path sbw0892 = sbwDir.resolve("superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar");
                Path sbm251 = sbwDir.resolve("simplebedrockmodel-2.5.1-forge-mc1.20.1.jar");
                Path mae114 = sbwDir.resolve("mae-1.1.4.jar");
                Path sbw089 = sbwDir.resolve("superbwarfare-0.8.9-final-mc1.20.1-6effe4385-all.jar");
                Path sbm233 = sbwDir.resolve("simplebedrockmodel-2.3.3-forge-mc1.20.1.jar");
                Path mae112 = sbwDir.resolve("mae-1.1.2.jar");
                Path sbw088 = sbwDir.resolve("superbwarfare-1.20.1-0.8.8-final-6a6b54795.jar");
                if (Files.isRegularFile(sbw0892) && Files.isRegularFile(sbm251) && Files.isRegularFile(mae114)) {
                    testSuperbWarfare0892Modpack(modJar, minecraftRoot, sbw0892, sbm251, mae114);
                }
                if (Files.isRegularFile(sbw089) && Files.isRegularFile(sbm233) && Files.isRegularFile(mae112)) {
                    testSuperbWarfare089Modpack(modJar, minecraftRoot, sbw089, sbm233, mae112);
                }
                if (Files.isRegularFile(sbw088)) {
                    testSuperbWarfare088Modpack(modJar, minecraftRoot, sbw088);
                }
            }

            if (upgradedModsDir != null && Files.isDirectory(upgradedModsDir)) {
                if (Files.isDirectory(upgradedModsDir.resolve("sliceA"))
                        && Files.isDirectory(upgradedModsDir.resolve("sliceB"))
                        && Files.isDirectory(upgradedModsDir.resolve("sliceC"))
                        && Files.isDirectory(upgradedModsDir.resolve("sliceD"))) {
                    testFullLatestModpack(modJar, minecraftRoot, upgradedModsDir, true);
                    testFullLatestModpack(modJar, minecraftRoot, upgradedModsDir, false);
                } else {
                    testUpgradedModpack(modJar, minecraftRoot, upgradedModsDir, "tacz-1.20.1-1.1.8-hotfix2.jar", List.of());
                    List<Path> extraTacz120 = new ArrayList<>();
                    if (sbwDir != null) {
                        Path sbm251 = sbwDir.resolve("simplebedrockmodel-2.5.1-forge-mc1.20.1.jar");
                        Path mae114 = sbwDir.resolve("mae-1.1.4.jar");
                        Path sbw0892 = sbwDir.resolve("superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar");
                        if (Files.isRegularFile(sbm251)) extraTacz120.add(sbm251);
                        if (Files.isRegularFile(mae114)) extraTacz120.add(mae114);
                        if (Files.isRegularFile(sbw0892)) extraTacz120.add(sbw0892);
                    }
                    testUpgradedModpack(modJar, minecraftRoot, upgradedModsDir, "tacz-forge-1.20.1-1.2.0-hotfix.jar", extraTacz120);
                }
            }
        }
        testCannonChunkPatchContracts();
        System.out.println("PASS: adaptive hardware profile, per-mod classification, ModDetector, SBW 0.8.8/0.8.9.2 & upward compatibility.");
    }

    private static void testSharedBytecodeProbe() {
        ClassNode target = new ClassNode();
        target.name = "test/BytecodeTarget";
        MethodNode method = new MethodNode(Opcodes.ACC_STATIC, "renamed", "()V", null, null);
        var call = new MethodInsnNode(Opcodes.INVOKESTATIC, "test/Owner", "hook", "()V", false);
        method.instructions.add(new LabelNode());
        method.instructions.add(call);
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        target.methods.add(method);
        BytecodeProbe probe = new BytecodeProbe(name -> {
            if ("test.Invalid".equals(name)) {
                throw new java.io.IOException("fixture failure");
            }
            return "test.BytecodeTarget".equals(name) ? target : null;
        });
        var sequence = List.of(BytecodeInstructions.member(Opcodes.INVOKESTATIC, "test.Owner", "hook", "()V"),
                BytecodeInstructions.opcode(Opcodes.RETURN));
        check(probe.hasMethod(target.name, "renamed", "()V") && probe.stats().indexedMethodBodies() == 0,
                "A signature query should leave the method body unloaded");
        check(probe.methodCallsOnce(target.name, "renamed", "()V", Opcodes.INVOKESTATIC, "test/Owner", "hook", "()V")
                        && probe.methodCallsOnce("test.BytecodeTarget", "renamed", "()V", "test.Owner", "hook", "()V")
                        && probe.stats().equals(new BytecodeProbe.Stats(1, 1)),
                "Member queries must share normalized class and instruction indexes");
        check(probe.resolveMethod(target.name, "old", "()V", candidate -> BytecodeInstructions.of(candidate).matches(0, sequence)) == method,
                "Expected a unique structurally compatible renamed method");
        var second = new MethodNode(Opcodes.ACC_STATIC, "alsoRenamed", "()V", null, null);
        method.accept(second);
        target.methods.add(second);
        BytecodeProbe ambiguous = new BytecodeProbe(name -> target);
        check(ambiguous.resolveMethod(target.name, "old", "()V", candidate -> BytecodeInstructions.of(candidate).matches(0, sequence)) == null
                        && ambiguous.lastDiagnostic().contains("ambiguous"),
                "Two structural candidates must be rejected");
        LabelNode end = new LabelNode();
        method.instructions.insert(new JumpInsnNode(Opcodes.GOTO, end));
        method.instructions.insert(call, end);
        check(!BytecodeInstructions.of(method).matches(1, sequence), "Sequences must respect jump destinations");
        probe.clearDiagnostic();
        check(!probe.hasClass("test.Invalid") && probe.lastDiagnostic().contains("unreadable"),
                "Read errors must be distinguishable from missing classes");
        probe.discardClassIndexes();
        check(probe.stats().classReads() == 1 && !probe.hasClass("test.Invalid")
                        && probe.findClass(target.name) == target && probe.stats().classReads() == 2,
                "Releasing startup indexes must preserve failed checks and support late patch lookups");

        int[] providerCalls = {0};
        BytecodeProbe runtimeFallback = new BytecodeProbe(BytecodeProbe.withRawResourceFallback(name -> {
            providerCalls[0]++;
            throw new IllegalArgumentException("ModLauncher service does not currently support retrieval of untransformed bytecode");
        }, name -> target));
        check(runtimeFallback.hasClass("test.First") && runtimeFallback.hasClass("test.Second") && providerCalls[0] == 1,
                "Forge ModLauncher should fall back to resources and avoid repeating the unsupported request");
        BytecodeProbe unreadable = new BytecodeProbe(BytecodeProbe.withRawResourceFallback(name -> {
            throw new IllegalArgumentException("invalid class contents");
        }, name -> target));
        check(!unreadable.hasClass("test.Broken") && unreadable.lastDiagnostic().contains("invalid class contents"),
                "Invalid bytecode should report the read failure");
    }

    private static void testCannonChunkPatchContracts() throws Exception {
        String shellMixin = "SuperbWarfareCannonShellChunkMixin";
        String ticketMixin = "SuperbWarfareCannonTicketMixin";
        var noSbw = StannumMixinEngine.evaluate(BytecodeProbe.fromClassLoader(ClassLoader.getPlatformClassLoader()),
                new Properties(), true);
        check(noSbw.activeMixins().isEmpty(), "Dedicated server must skip the cannon patch when SBW is absent");
        Path fixtures = Path.of(System.getProperty("stannum.sbwSlice",
                TestPaths.fixtures().resolve("sliceA").toString()));
        for (String filename : List.of("superbwarfare-1.20.1-0.8.8-final-6a6b54795.jar",
                "superbwarfare-0.8.9-final-mc1.20.1-6effe4385-all.jar",
                "superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar")) {
            Path jar = fixtures.resolve(filename);
            if (!Files.isRegularFile(jar)) {
                continue;
            }
            try (URLClassLoader loader = new URLClassLoader(new URL[]{jar.toUri().toURL()}, null)) {
                BytecodeProbe probe = probeInstalledPack(loader);
                var active = StannumMixinEngine.evaluate(probe, new Properties());
                check(active.containsMixin(shellMixin) && active.containsMixin(ticketMixin),
                        "Cannon guard and ticket hook must activate together for " + filename);
                var server = StannumMixinEngine.evaluate(probe, new Properties(), true);
                check(server.totalMixinsCount() == 139 && server.activeMixinsCount() == 2
                                && server.containsMixin(shellMixin) && server.containsMixin(ticketMixin),
                        "Dedicated server with only SBW installed must activate only the cannon pair for " + filename);
                Properties disabled = new Properties();
                disabled.setProperty("stannum.sbwCannonChunkBudget", "false");
                var original = StannumMixinEngine.evaluate(probe, disabled);
                check(!original.containsMixin(shellMixin) && !original.containsMixin(ticketMixin),
                        "Disabling the cannon budget must preserve both upstream paths for " + filename);
                check(StannumMixinEngine.evaluate(probe, disabled, true).activeMixins().isEmpty(),
                        "Dedicated servers must respect the cannon budget switch for " + filename);
            }
        }
    }

    private static void testPerModClassificationAndNoOrphans(Path modJar) throws Exception {
        Set<String> registeredMixins = new LinkedHashSet<>();
        Set<String> registeredSubpackages = new LinkedHashSet<>();
        for (MixinModule module : MixinModules.all()) {
            check(!module.subpackage().isEmpty(), "Module subpackage must not be empty: " + module.id());
            check(registeredSubpackages.add(module.subpackage()),
                    "Duplicate subpackage across MixinModules: " + module.subpackage());
            for (MixinModule.Unit unit : module.units()) {
                for (String mixinName : unit.mixinNames()) {
                    check(mixinName.startsWith(module.subpackage() + "."),
                            "Mixin " + mixinName + " must reside inside subpackage " + module.subpackage());
                    check(registeredMixins.add(mixinName), "Duplicate Mixin registration: " + mixinName);
                }
            }
        }
        check(MixinModules.all().size() == 130, "Expected 130 per-mod MixinModules, got " + MixinModules.all().size());
        check(registeredMixins.size() == REGISTERED_MIXINS, "Unexpected registered Mixin count: " + registeredMixins.size());

        Set<String> jarMixins = new LinkedHashSet<>();
        String prefix = "io/github/stannummc/stannum/mixin/";
        try (JarFile jar = new JarFile(modJar.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName();
                check(!name.startsWith("com/") && !name.startsWith("kotlin/")
                                && !name.startsWith("me/") && !name.startsWith("xaero/")
                                && !name.startsWith("z1gned/") && !name.startsWith("top/")
                                && !name.startsWith("it/") && !name.startsWith("net/"),
                        "compileOnly stub leaked into release JAR: " + name);
                if (!name.startsWith(prefix) || !name.endsWith(".class") || name.contains("$")) {
                    continue;
                }
                String rel = name.substring(prefix.length(), name.length() - ".class".length());
                check(rel.contains("/"),
                        "Unclassified root Mixin found outside per-mod subpackage: " + name);
                String dotted = rel.replace('/', '.');
                jarMixins.add(dotted);

                try (InputStream in = jar.getInputStream(entry)) {
                    ClassNode cn = new ClassNode();
                    new ClassReader(in).accept(cn, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
                    boolean isMixin = hasAnnotation(cn.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;")
                            || hasAnnotation(cn.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Mixin;");
                    check(isMixin, "Non-@Mixin class placed inside io.github.stannummc.stannum.mixin.*: " + name);
                    if (countMixinTargets(cn) > 1 && cn.methods != null) {
                        for (MethodNode mn : cn.methods) {
                            boolean hasOverwrite = hasAnnotation(mn.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Overwrite;")
                                    || hasAnnotation(mn.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Overwrite;");
                            check(!hasOverwrite,
                                    "Multi-target @Mixin cannot declare @Overwrite in SpongePowered Mixin 0.8.5: "
                                            + name + "#" + mn.name);
                        }
                    }
                }
            }
        }
        check(jarMixins.equals(registeredMixins),
                "JAR Mixins mismatch registered Mixins!\nIn JAR only: "
                        + diff(jarMixins, registeredMixins)
                        + "\nIn Registry only: " + diff(registeredMixins, jarMixins));
        System.out.println("  Verified JAR packaging: 0 compileOnly leaks, " + registeredMixins.size()
                + " Mixins strictly classified across " + MixinModules.all().size() + " mod subpackages.");
    }

    private static Set<String> diff(Set<String> a, Set<String> b) {
        Set<String> out = new LinkedHashSet<>(a);
        out.removeAll(b);
        return out;
    }

    private static int countMixinTargets(ClassNode cn) {
        List<AnnotationNode> all = new ArrayList<>();
        if (cn.invisibleAnnotations != null) all.addAll(cn.invisibleAnnotations);
        if (cn.visibleAnnotations != null) all.addAll(cn.visibleAnnotations);
        int count = 0;
        for (AnnotationNode an : all) {
            if (!"Lorg/spongepowered/asm/mixin/Mixin;".equals(an.desc) || an.values == null) {
                continue;
            }
            for (int i = 0; i + 1 < an.values.size(); i += 2) {
                String key = String.valueOf(an.values.get(i));
                if (("value".equals(key) || "targets".equals(key)) && an.values.get(i + 1) instanceof List<?> list) {
                    count += list.size();
                }
            }
        }
        return count;
    }

    private static void testAdaptiveSettings() {
        Profile desktop = PerformanceSettings.resolve(4096L * MIB, 12, null);
        check(desktop.autoDetected() && desktop.parallelModels() && desktop.regionReservePercent() == 100,
                "Desktop reserve/parallel mismatch");
        check(desktop.audioCacheMiB() == 20 && desktop.clonedSectionCacheLimit() == 1536, "Desktop caches mismatch");

        Profile lowRamModernCpu = PerformanceSettings.resolve(3400L * MIB, 16, "auto");
        check(lowRamModernCpu.lowMemory() && !lowRamModernCpu.lowCores() && lowRamModernCpu.nearChunkLookahead() == 48,
                "3.4G/16T must isolate the resource budget from the CPU");
        check(lowRamModernCpu.regionReservePercent() == 50 && lowRamModernCpu.clonedSectionCacheLimit() == 512
                && lowRamModernCpu.audioCacheMiB() == 10, "Low-RAM budget did not scale down");

        Profile highRamLowCore = PerformanceSettings.resolve(6144L * MIB, 6, null);
        check(!highRamLowCore.lowMemory() && highRamLowCore.lowCores()
                && !highRamLowCore.parallelModels() && highRamLowCore.nearChunkLookahead() == 24,
                "6G/6T should use the CPU-specific settings");
        check(highRamLowCore.regionReservePercent() == 100 && highRamLowCore.audioCacheMiB() == 20,
                "6G RAM should retain full region & audio reserves");

        Profile tightLaptop = PerformanceSettings.resolve(3072L * MIB, 4, null);
        check(tightLaptop.audioCacheMiB() == 6 && tightLaptop.regionReservePercent() == 50,
                "3G/4T tight laptop safeguard mismatch");

        Profile forcedHigh = PerformanceSettings.resolve(3072L * MIB, 4, "high");
        check(!forcedHigh.autoDetected() && !forcedHigh.lowMemory() && forcedHigh.lowCores()
                && forcedHigh.regionReservePercent() == 100 && forcedHigh.audioCacheMiB() == 20,
                "Explicit heap budget override must preserve CPU detection");

        Profile retired = PerformanceSettings.resolve(8192L * MIB, 16, "memory");
        check(retired.autoDetected() && !retired.lowMemory() && !retired.lowCores()
                && retired.detectedProcessors() == 16, "Retired memory profile should use automatic budgets");
    }

    private static void testMavenUnboundedVersionRange() throws Exception {
        VersionRange anyModVersion = VersionRange.createFromVersionSpec("[0,)");
        VersionRange forge47Plus = VersionRange.createFromVersionSpec("[47,)");
        check(forge47Plus.containsVersion(new DefaultArtifactVersion("47.3.22"))
                        && forge47Plus.containsVersion(new DefaultArtifactVersion("47.4.0")),
                "Forge [47,) range must match both 47.3.22 and 47.4.0");
        String[] realWorldModTomlVersions = {
                "0.0.1", "0.8.8", "0.8.9.2", "2.5.1",
                "1.1.7-hotfix2", "1.1.8-hotfix2", "1.2.0-hotfix",
                "5.28.8+mc1.20.1", "0.3.31+mc1.20.1", "0.5.3",
                "1.39.4", "1.47.0", "5.3.1", "1.20.1-3.16.4",
                "1.0.41+1.20.1-forge", "1.4.10-1.20.1-forge", "1.8.0"
        };
        for (String v : realWorldModTomlVersions) {
            check(anyModVersion.containsVersion(new DefaultArtifactVersion(v)),
                    "[0,) Maven range rejected version: " + v);
        }
    }

    private static void testEngineModuleTogglesAndSyntheticUpgrades() {
        BytecodeProbe runtimeProbe = BytecodeProbe.fromClassLoader(StannumEngineAndCompatSmokeTest.class.getClassLoader());
        testSbwIndexActivation(runtimeProbe);
        Properties disabledProps = new Properties();
        disabledProps.setProperty("stannum.module.tacz_geometry", "false");
        disabledProps.setProperty("stannum.mod.embeddium", "false");
        StannumMixinEngine.Evaluation disabledEval = StannumMixinEngine.evaluate(runtimeProbe, disabledProps);
        check(!disabledEval.containsMixin("TacZCubeGeometryMixin")
                && !disabledEval.containsMixin("ChunkRenderSchedulingMixin")
                && disabledEval.moduleStatuses().get("embeddium") == MixinModule.Status.SKIPPED_DISABLED
                && disabledEval.skippedDisabledCount() >= 14, "Per-mod / unit property disable did not take effect");

        Properties nearChunkPriority = new Properties();
        nearChunkPriority.setProperty("stannum.nearChunkPriority", "false");
        var disabledNear = StannumMixinEngine.evaluate(runtimeProbe, nearChunkPriority);
        check(disabledNear.containsMixin("ChunkTaskDispatchMixin") && !disabledNear.containsMixin("ChunkQueueFocusMixin"),
                "Disabled proximity order must keep task dispatch enabled");
        nearChunkPriority.setProperty("stannum.nearChunkPriority", "true");
        var enabledNear = StannumMixinEngine.evaluate(runtimeProbe, nearChunkPriority);
        check(enabledNear.containsMixin("ChunkTaskDispatchMixin") && enabledNear.containsMixin("ChunkQueueFocusMixin"),
                "Proximity ordering should be an independent opt-in");

        BytecodeProbe simulatedBreakingUpgrade = new BytecodeProbe(name -> {
            ClassNode node = runtimeProbe.findClass(name);
            if (node == null) {
                return null;
            }
            if ("org.embeddedt.modernfix.resources.CachedResourcePath".equals(name)
                    || "com.tacz.guns.client.resource.manager.SoundAssetsManager$SoundData".equals(name)) {
                return null;
            }
            if ("com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils$ModelBox".equals(name)
                    || "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart$ModelBox".equals(name)) {
                ClassNode changed = new ClassNode();
                node.accept(changed);
                changed.fields.removeIf(field -> "posX1".equals(field.name));
                return changed;
            }
            if ("me.jellysquid.mods.sodium.client.render.chunk.RenderSectionManager".equals(name)) {
                ClassNode changed = new ClassNode();
                node.accept(changed);
                for (MethodNode method : changed.methods) {
                    if (!method.name.equals("tickVisibleRenders") || !method.desc.equals("()V")) {
                        continue;
                    }
                    for (AbstractInsnNode instruction : method.instructions) {
                        if (instruction instanceof MethodInsnNode call && call.name.equals("markSpriteActive")) {
                            method.instructions.insert(call,
                                    new MethodInsnNode(call.getOpcode(), call.owner, call.name, call.desc, call.itf));
                            break;
                        }
                    }
                }
                return changed;
            }
            return node;
        }, runtimeProbe::findMod);
        StannumMixinEngine.Evaluation simEval = StannumMixinEngine.evaluate(simulatedBreakingUpgrade, new Properties());
        check(simEval.unitStatuses().get("modernfix:ResourceListingMixin")
                        == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED,
                "ModernFix CachedResourcePath removal must classify as SKIPPED_UPSTREAM_CHANGED");
        check(simEval.unitStatuses().get("tacz:TacZSoundAssetsMixin+TacZPlaybackMixin")
                        == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED,
                "TacZ SoundAssetsManager removal must classify as SKIPPED_UPSTREAM_CHANGED");
        check(simEval.unitStatuses().get("embeddium:TerrainSpriteSchedulingMixin")
                        == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED
                && simEval.containsMixin("ChunkRenderSchedulingMixin") && simEval.containsMixin("SingleMeshUploadMixin"),
                "Embeddium sprite-call changes must only skip the affected unit");
        check(!simEval.containsMixin("CitadelModelBoxMixin") && !simEval.containsMixin("CitadelAdvancedModelBoxMixin")
                        && simEval.containsMixin("CitadelTabulaModelMixin"),
                "Missing Citadel box origin must skip the geometry group without disabling Tabula lookup");
        check(!simEval.containsMixin("LionfishModelBoxMixin") && !simEval.containsMixin("LionfishBasicModelBoxMixin")
                        && !simEval.containsMixin("LionfishAdvancedModelBoxMixin")
                        && simEval.containsMixin("LionfishEntityFluidMixin"),
                "Missing Lionfish box origin must skip the geometry group without disabling fluid handling");
    }

    private static void testSbwIndexActivation(BytecodeProbe stock) {
        String prefix = "com.atsuishio.superbwarfare.";
        String indexProperty = "stannum.sbwEntityIndex";
        ClassNode seekTool = new ClassNode();
        seekTool.fields.add(new FieldNode(Opcodes.ACC_STATIC, "NOT_IN_SMOKE", "Ljava/util/function/Predicate;", null, null));
        seekTool.fields.add(new FieldNode(Opcodes.ACC_STATIC, "NOT_IN_SMOKE_WITH_RANGE", "Ljava/util/function/BiPredicate;", null, null));
        seekTool.methods.add(new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null));

        BytecodeProbe.Source sbwClasses = name -> switch (name) {
            case "com.atsuishio.superbwarfare.tools.SeekTool" -> seekTool;
            case "com.atsuishio.superbwarfare.tools.OBB",
                 "com.atsuishio.superbwarfare.entity.OBBEntity",
                 "com.atsuishio.superbwarfare.entity.projectile.SmokeDecoyEntity" -> new ClassNode();
            default -> name.startsWith(prefix) ? null : stock.findClass(name);
        };

        var withoutTracking = new BytecodeProbe(sbwClasses, stock::findMod);
        check(!StannumMixinEngine.evaluate(withoutTracking, new Properties()).containsMixin("SuperbWarfareSeekToolMixin"),
                "A compatible SeekTool alone must not switch to an unpopulated smoke index");

        var withTracking = new BytecodeProbe(name -> name.equals(prefix + "mixins.LevelMixin")
                ? new ClassNode() : sbwClasses.load(name), stock::findMod);
        check(StannumMixinEngine.evaluate(withTracking, new Properties()).containsMixin("SuperbWarfareSeekToolMixin"),
                "The smoke fast path should activate with the entity tracker");
        Properties disabled = new Properties();
        disabled.setProperty(indexProperty, "false");
        check(!StannumMixinEngine.evaluate(withTracking, disabled).containsMixin("SuperbWarfareSeekToolMixin"),
                "Disabling the index must turn off the smoke fast path");

        var sbw = MixinModules.all().stream().filter(module -> module.id().equals("superbwarfare")).findFirst().orElseThrow();
        var hud = sbw.units().stream().filter(unit -> unit.simpleMixinNames().contains("SuperbWarfareOverlayTraceMixin"))
                .findFirst().orElseThrow();
        check(hud.propertyKeys().contains(indexProperty), "Disabling the index must turn off the SBW HUD fast path");
    }

    private static void testFinalShaderPass(BytecodeProbe probe) {
        check(FinalPassBarrierPatcher.matches(probe), "Expected original Mekalus final pass and Program.use barrier");
        ClassNode target = copyClass(probe, FinalPassBarrierPatcher.TARGET);
        check(FinalPassBarrierPatcher.patch(target) && !FinalPassBarrierPatcher.patch(target),
                "Final pass must patch once");
        var method = target.methods.stream().filter(m -> m.name.equals("renderFinalPass")).findFirst().orElseThrow();
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        boolean beforeMipmaps = false;
        for (int i = 2; i < code.length; i++) {
            if (code[i] instanceof MethodInsnNode call && call.name.equals("memoryBarrier")) {
                beforeMipmaps = code[i - 2] instanceof JumpInsnNode jump && jump.getOpcode() == Opcodes.IFNE
                        && body.labels().get(jump.label) > i && BytecodeInstructions.isInt(code[i - 1], 8232);
            }
        }
        check(beforeMipmaps, "Mipmaps must retain their barrier and the direct path must skip it");
        BytecodeProbe missingBarrier = new BytecodeProbe(name -> {
            if (!name.equals("net.irisshaders.iris.gl.program.Program")) return probe.findClass(name);
            var copy = copyClass(probe, name);
            for (var m : copy.methods) if (m.name.equals("use")) {
                for (var n : m.instructions) if (n instanceof MethodInsnNode call && call.name.equals("memoryBarrier"))
                    call.name = "changed";
            }
            return copy;
        });
        check(!FinalPassBarrierPatcher.matches(missingBarrier), "Keep original final pass when Program.use changes");
    }

    private static void testHighHitModPatches(BytecodeProbe probe) {
        var patches = Map.of(
                "ItemCapabilityInitMixin", "stannum.flibCapabilityInit",
                "WroughtnautColumnMixin", "stannum.mowzieNoiseColumns",
                "TamedAvoidGoalMixin", "stannum.mowzieTamedAvoidGoal",
                "RecipeListenerTickMixin", "stannum.polymorphRecipeTick");
        var dedicated = StannumMixinEngine.evaluate(probe, new Properties(), true);
        int baseline = StannumMixinEngine.evaluate(probe, new Properties()).activeMixinsCount();
        check(patches.keySet().stream().allMatch(dedicated::containsMixin),
                "All four patches should also run on dedicated servers: " + dedicated.unitStatuses());
        for (var patch : patches.entrySet()) {
            Properties disabled = new Properties();
            disabled.setProperty(patch.getValue(), "false");
            var evaluation = StannumMixinEngine.evaluate(probe, disabled);
            check(!evaluation.containsMixin(patch.getKey()) && evaluation.activeMixinsCount() == baseline - 1,
                    "Each patch must have an independent switch: " + patch.getKey());
        }

        for (String owner : List.of(RedundantCapabilityInitPatcher.ITEM_ENERGY, RedundantCapabilityInitPatcher.STORED_ENERGY)) {
            ClassNode node = copyClass(probe, owner);
            check(RedundantCapabilityInitPatcher.patch(node), "FLib constructor must patch: " + owner);
            var constructor = node.methods.stream().filter(m -> m.name.equals("<init>")).findFirst().orElseThrow();
            var create = BytecodeInstructions.member(Opcodes.INVOKESTATIC, "net/minecraftforge/common/util/LazyOptional", "of", null);
            check(java.util.Arrays.stream(constructor.instructions.toArray()).filter(create).count() == 1,
                    "FLib must retain one LazyOptional initializer: " + owner);
            check(!RedundantCapabilityInitPatcher.patch(node), "FLib must skip a different constructor body");
        }

        ClassNode chamber = copyClass(probe, FastNoiseColumnPatcher.TARGET);
        check(FastNoiseColumnPatcher.patch(chamber), "Wroughtnaut structure must patch");
        ClassNode partial = copyClass(probe, FastNoiseColumnPatcher.TARGET);
        var search = partial.methods.stream().filter(m -> m.name.equals("tryWroughtChamber")).findFirst().orElseThrow();
        for (AbstractInsnNode instruction : search.instructions) {
            if (instruction instanceof MethodInsnNode call && call.name.equals("m_214184_")) {
                call.name = "changedByUpstream";
                break;
            }
        }
        check(!FastNoiseColumnPatcher.patch(partial), "A partially changed search must keep its original lookups");

        ClassNode goal = copyClass(probe, TamedAvoidGoalPatcher.TARGET);
        check(TamedAvoidGoalPatcher.patch(goal), "Mowzie avoidance goal must patch");
        var goalMethod = goal.methods.stream().filter(m -> m.name.equals("m_8036_")).findFirst().orElseThrow();
        var code = BytecodeInstructions.of(goalMethod).code();
        check(code[13].getOpcode() == Opcodes.ILOAD && code[14].getOpcode() == Opcodes.IFNE,
                "Tamed mobs must branch out before calling the parent goal");

        ClassNode events = copyClass(probe, RecipeListenerTickPatcher.TARGET);
        check(RecipeListenerTickPatcher.patch(events), "Polymorph level tick must patch");
        check(!RecipeListenerTickPatcher.patch(events), "Polymorph must skip a different tick body");
    }

    private static void testTwoHitModPatches(BytecodeProbe probe) {
        var dedicated = StannumMixinEngine.evaluate(probe, new Properties(), true);
        check(dedicated.containsMixin("BmdMobWardMixin") && dedicated.containsMixin("BmdChunkBlockCacheMixin")
                && dedicated.containsMixin("RainbowFurnaceTickMixin")
                && !dedicated.containsMixin("CanvasTextureReleaseMixin"), "Client texture hooks must stay client-only");

        var ward = copyClass(probe, BmdMobWardPatcher.TARGET);
        check(BmdMobWardPatcher.patch(ward) && !BmdMobWardPatcher.patch(ward),
                "Only the original spawn contract should receive the index fast path");

        var furnace = copyClass(probe, RainbowFurnacePatcher.TARGET);
        check(RainbowFurnacePatcher.patch(furnace), "Rainbow controller tick must patch");
        var tick = furnace.methods.stream().filter(m -> m.name.equals("tick")).findFirst().orElseThrow();
        var code = BytecodeInstructions.of(tick).code();
        int listStart = -1;
        int typeCheck = -1;
        int forcedLoads = 0;
        int loadedLookups = 0;
        for (int i = 0; i < code.length; i++) {
            if (code[i] instanceof org.objectweb.asm.tree.TypeInsnNode type) {
                if (listStart < 0 && type.getOpcode() == Opcodes.NEW && type.desc.equals("java/util/ArrayList")) listStart = i;
                if (typeCheck < 0 && type.getOpcode() == Opcodes.INSTANCEOF && type.desc.endsWith("/BlockMillionFurnaceTile")) typeCheck = i;
            }
            if (code[i] instanceof MethodInsnNode call && call.name.equals("m_62913_")) forcedLoads++;
            if (code[i] instanceof MethodInsnNode call && call.owner.endsWith("/LoadedFurnaceLookup")) loadedLookups++;
        }
        check(listStart > typeCheck && typeCheck >= 0 && forcedLoads == 0 && loadedLookups == 1,
                "Only rainbow furnaces should allocate tier lists and linked lookups must avoid force loading");

        Properties disabled = new Properties();
        disabled.setProperty("stannum.zetterTextureLifecycle", "false");
        var noZetter = StannumMixinEngine.evaluate(probe, disabled);
        check(!noZetter.containsMixin("CanvasTextureReleaseMixin") && !noZetter.containsMixin("CanvasRendererCloseMixin"),
                "Both Zetter lifecycle hooks should follow the same switch");
    }

    private static void testSingleHitModPatches(BytecodeProbe probe) {
        var dedicated = StannumMixinEngine.evaluate(probe, new Properties(), true);
        check(dedicated.containsMixin("FoodGlobMixin") && dedicated.containsMixin("PathfinderVariablesMixin")
                        && dedicated.containsMixin("OrientedBoxVerticesMixin")
                        && !dedicated.containsMixin("ChampionHudProfilerMixin"),
                "Only the HUD profiler patch is client-only: " + dedicated.unitStatuses());

        var food = copyClass(probe, FoodGlobPatcher.TARGET);
        check(FoodGlobPatcher.patch(food) && !FoodGlobPatcher.patch(food), "Food glob matcher must patch only the known body");
        check(FoodGlobMatcher.matches("a:b.c", List.of("a:*.c"))
                        && !FoodGlobMatcher.matches("a:b+c", List.of("a:*.c"))
                        && FoodGlobMatcher.matches("a:b.c", List.of("a:b.c"))
                        && !FoodGlobMatcher.matches("a:b.c", List.of("other:*")),
                "The food matcher must preserve wildcard and literal semantics after configuration edits");

        var bounds = copyClass(probe, AabbCornerPatcher.TARGET);
        check(AabbCornerPatcher.patch(bounds) && !AabbCornerPatcher.patch(bounds),
                "Only the original oriented-box corner builder should patch");

        var paths = copyClass(probe, PathfinderFallbackPatcher.TARGET);
        check(PathfinderFallbackPatcher.patch(paths) == 17 && PathfinderFallbackPatcher.patch(paths) == 0,
                "All 17 proven fallback allocations in the Pathfinder placement procedure should become lazy");

        var mouse = copyClass(probe, ChampionHudProfilerPatcher.TARGET);
        check(ChampionHudProfilerPatcher.patch(mouse) && !ChampionHudProfilerPatcher.patch(mouse),
                "Only the Champions hit branch missing a profiler pop should change");
    }

    private static ClassNode copyClass(BytecodeProbe probe, String owner) {
        ClassNode copy = new ClassNode();
        probe.findClass(owner).accept(copy);
        return copy;
    }

    private static void testServerCaches(BytecodeProbe probe) {
        for (var target : List.of(ServerCachePatcher.CITADEL, ServerCachePatcher.WORLD, ServerCachePatcher.WHALES)) {
            check(!target.matches(new BytecodeProbe(name -> null)), "Missing target " + target.owner());
            var original = copyClass(probe, target.owner());
            check(target.matches(probe) && target.patch(original) && !target.patch(original),
                    "Patch the original body exactly once " + target.owner());
            var drift = copyClass(probe, target.owner());
            int count = drift.methods.size();
            BytecodeMatch.method(drift, "<clinit>", "()V").instructions.insert(new InsnNode(Opcodes.NOP));
            check(!target.matches(new BytecodeProbe(name -> drift)) && !target.patch(drift)
                            && drift.methods.size() == count, "Changed body must stay untouched " + target.owner());
        }
    }

    private static void testBaselineModpack(Path modJar, Path minecraftRoot) throws Exception {
        List<URL> urls = buildPackUrls(modJar, minecraftRoot, null, null, List.of());
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = probeInstalledPack(loader);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());
            check(eval.totalModsCount() == 130, "Expected 130 target mods, got " + eval.totalModsCount());
            check(eval.detectedModsCount() == 87,
                    "Expected 87/130 mods detected on the reference modpack, got " + eval.detectedModsCount()
                            + " detections=" + eval.modDetections());
            check(!eval.modDetections().get("superbwarfare").present()
                    && eval.moduleStatuses().get("superbwarfare") == MixinModule.Status.SKIPPED_MOD_ABSENT,
                    "superbwarfare must be auto-detected as SKIPPED_MOD_ABSENT on the reference modpack");
            check(!eval.modDetections().get("simplebedrockmodel").present()
                    && eval.moduleStatuses().get("simplebedrockmodel") == MixinModule.Status.SKIPPED_MOD_ABSENT,
                    "simplebedrockmodel must be auto-detected as SKIPPED_MOD_ABSENT on the reference modpack");
            check(!eval.modDetections().get("refinedstorage").present()
                    && eval.moduleStatuses().get("refinedstorage") == MixinModule.Status.SKIPPED_MOD_ABSENT,
                    "refinedstorage must be auto-detected as SKIPPED_MOD_ABSENT on the reference modpack");
            testYsmCreativePreviewActivation(probe, eval);
            testMeteorShowerActivation(probe, eval);
            testFinalShaderPass(probe);
            testNetherAndCompassActivation(probe, eval);
            testBeehiveGuardActivation(probe, eval);
            testRandomBlockTickPatch(probe, eval);
            testMaidAndStructureFixes(probe, eval);
            testHighHitModPatches(probe);
            testTwoHitModPatches(probe);
            testSingleHitModPatches(probe);
            testServerCaches(probe);
            testNativeTargets(probe);
            check(eval.totalMixinsCount() == REGISTERED_MIXINS, "Unexpected registered Mixin count: " + eval.totalMixinsCount());
            check(eval.activeMixinsCount() == 406 - missingNativeMixins(),
                    "Unexpected active Mixin count on stock 1.6.8: "
                            + eval.activeMixinsCount() + " statuses=" + eval.unitStatuses());
            check(eval.containsMixin("ShaderVertexTailMixin")
                            && eval.containsMixin("BlockLightSnapshotMixin") && eval.containsMixin("SkyLightSnapshotMixin")
                            && eval.containsMixin("AlexsCavesCollisionListsMixin")
                            && eval.containsMixin("WorldSliceLeafLineMixin")
                            && eval.containsMixin("ShadowTranslucencySkipMixin")
                            && eval.containsMixin("CitadelFluidRenderTypeHookMixin")
                            && eval.containsMixin("LionfishFluidRenderTypeHookMixin")
                            && eval.containsMixin("ExtendedShaderDeoptMixin")
                            && eval.containsMixin("ProgramUniformsDeoptMixin")
                            && eval.containsMixin("WorldRenderingSettingsCacheMixin")
                            && eval.containsMixin("OculusMeshingRenderTypesMixin")
                            && eval.containsMixin("OculusItemBlockRenderTypesMixin")
                            && eval.containsMixin("ProtoChunkHeightmapMixin") && eval.containsMixin("ParticleMovementMixin") && eval.containsMixin("VillagerNameKeyMixin") && eval.containsMixin("TerrainDrawCommandsMixin")
                            && eval.containsMixin("RenderOrderMixin") && eval.containsMixin("FinalPassBarrierMixin")
                            && eval.containsMixin("IrisQuadSortingBufferMixin")
                            && eval.containsMixin("IrisSegmentQuadSortingMixin")
                            && eval.containsMixin("EmbeddiumQuadSortScratchMixin")
                            && eval.containsMixin("EmbeddiumChunkQuadSortScratchMixin")
                            && !eval.containsMixin("NativePerlinNoiseMixin")
                            && eval.containsMixin("LlibraryModelBoxMixin")
                            && eval.containsMixin("LlibraryAdvancedModelRendererMixin")
                            && eval.containsMixin("LlibraryBasicModelRendererMixin")
                            && eval.containsMixin("ShadowGraphReuseMixin")
                            && eval.containsMixin("ShadowBerDistanceMixin")
                            && eval.containsMixin("OuterWrappedRenderTypeCacheMixin")
                            && eval.containsMixin("OculusBooleanStateZeroCiMixin")
                            && eval.containsMixin("CagedMobsShadowMixin")
                            && eval.containsMixin("EmfTypeStringCacheMixin")
                            && eval.containsMixin("EtfAllocFixMixin")
                            && eval.containsMixin("SubtleEffectsCommonLogicMixin")
                            && eval.containsMixin("SubtleEffectsUtilMixin")
                            && eval.containsMixin("SubtleEffectsFrustumAccess")
                            && eval.containsMixin("SingleQuadParticleZeroCiMixin")
                            && eval.containsMixin("PoseStackPoolMixin")
                            && eval.containsMixin("ChunkMeshingZeroCirMixin")
                            && eval.containsMixin("FluidRendererZeroAllocMixin")
                            && eval.containsMixin("BiomeClimateBoxingMixin")
                            && eval.containsMixin("BiomeBaseTempZeroCirMixin")
                            && eval.containsMixin("XaeroFastMapMixin")
                            && eval.containsMixin("XaeroMinimapFastHighlighterMixin")
                            && eval.containsMixin("BlockEntityRenderBbMixin")
                            && eval.containsMixin("HierarchicalModelCacheMixin")
                            && eval.containsMixin("ModelPartDescendantCacheMixin")
                            && eval.containsMixin("ParticleEngineZeroLocalRefMixin")
                            && eval.containsMixin("VisGraphZeroAllocMixin")
                            && eval.containsMixin("EntityRendererZeroAllocCullMixin")
                            && eval.containsMixin("FastBiomeBatchMixin")
                            && eval.containsMixin("SubtleEffectsParticlePassMixin")
                            && eval.containsMixin("LivingEntityRendererZeroCiMixin")
                            && eval.containsMixin("ModelPoseResetAccessMixin")
                            && eval.containsMixin("LegendaryMonstersModelPoseResetMixin")
                            && eval.containsMixin("ModelPoseResetCataclysmMixin")
                            && eval.containsMixin("MineTreasureBarrelRemoveMixin")
                            && eval.containsMixin("MineTreasureLootrBarrelRemoveMixin")
                            && eval.containsMixin("BladeRenderContextMixin")
                            && eval.containsMixin("FallenStarEntityMixin")
                            && eval.containsMixin("OctoLevelRenderEventsMixin")
                            && eval.containsMixin("DefaultTrailBufferAccess")
                            && eval.containsMixin("MeteorFrustumAccess")
                            && eval.containsMixin("MeteorTrailConfigManagerMixin")
                            && eval.containsMixin("MeteorParticleEngineHookMixin")
                            && eval.containsMixin("FogColorSampleMixin")
                            && eval.containsMixin("IceAndFirePathJobDirectionMixin")
                            && eval.containsMixin("XaeroWorldMapCaveMixin")
                            && eval.containsMixin("XaeroMinimapCaveMixin"),
                    "Compatible shader, Oculus, Mine Treasure, A Belated Gift, Meteor Shower, FogRenderer, chunk-worker, lighting and collision fixes must all activate by default");
            var lightingProperties = new Properties();
            lightingProperties.setProperty(LightSnapshotPatcher.PROPERTY, "false");
            var withoutLighting = StannumMixinEngine.evaluate(probe, lightingProperties);
            check(!withoutLighting.containsMixin("BlockLightSnapshotMixin") && !withoutLighting.containsMixin("SkyLightSnapshotMixin")
                            && withoutLighting.containsMixin("AlexsCavesCollisionListsMixin"),
                    "Disabling light snapshot sharding must preserve collision list reuse");
            var collisionProperties = new Properties();
            collisionProperties.setProperty(AlexsCavesCollisionListPatcher.PROPERTY, "false");
            var withoutCollision = StannumMixinEngine.evaluate(probe, collisionProperties);
            check(!withoutCollision.containsMixin("AlexsCavesCollisionListsMixin")
                            && withoutCollision.containsMixin("BlockLightSnapshotMixin") && withoutCollision.containsMixin("SkyLightSnapshotMixin"),
                    "Disabling collision list reuse must preserve light snapshot sharding");
            var sortAndPoseProperties = new Properties();
            sortAndPoseProperties.setProperty(IrisQuadSortingPatcher.PROPERTY, "false");
            sortAndPoseProperties.setProperty(EmbeddiumQuadSortPatcher.PROPERTY, "false");
            sortAndPoseProperties.setProperty(ModelPoseResetPatcher.PROPERTY, "false");
            var withoutSortAndPose = StannumMixinEngine.evaluate(probe, sortAndPoseProperties);
            check(List.of("IrisQuadSortingBufferMixin", "IrisSegmentQuadSortingMixin",
                            "EmbeddiumQuadSortScratchMixin", "EmbeddiumChunkQuadSortScratchMixin", "NumericVertexSortingMixin",
                            "ModelPoseResetAccessMixin", "LegendaryMonstersModelPoseResetMixin",
                            "ModelPoseResetCataclysmMixin").stream().noneMatch(withoutSortAndPose::containsMixin)
                            && withoutSortAndPose.activeMixinsCount() == eval.activeMixinsCount() - 8,
                    "Scratch and pose switches must disable their complete groups");
            check(eval.containsMixin("SlashBladeTradePreviewMixin"), "Stock SJAP + JER needs the trade preview fix");
            BytecodeProbe noJer = new BytecodeProbe(probe::findClass,
                    id -> "jeresources".equals(id) ? null : probe.findMod(id));
            var withoutJer = StannumMixinEngine.evaluate(noJer, new Properties());
            check(!withoutJer.containsMixin("SlashBladeTradePreviewMixin")
                            && withoutJer.containsMixin("SlashBladeCollisionHookMixin"),
                    "Skipping the optional trade preview patch must preserve the SlashBlade collision patch");
            check(eval.skippedModAbsentCount() == 118,
                    "Expected 118 absent-mod Mixins, got "
                            + eval.skippedModAbsentCount());
            Set<String> expectedModernCompanionSkips = Set.of(
                    "mowziesmobs:SpringStepMixin",
                    "entity_model_features:AnimationLodSlotMixin",
                    "embeddium:PhysicsModelVertexCallbackMixin",
                    "embeddiumplus:ChlorideFastBlocksMixin",
                    "irons_spellbooks:CauldronRecipeLookupModernMixin",
                    "eclipticseasons:EclipticSeasonsExtraModelMixin",
                    "shouldersurfing:ShoulderSurfing5DynamicOffsetsMixin",
                    "shouldersurfing:ShoulderSurfing5CollisionCacheMixin",
                    "shouldersurfing:ShoulderSurfing5CrosshairMixin",
                    "shouldersurfing:ShoulderSurfing5AimingMixin",
                    "goety:GoetyRenderGraveMonstrosityHeadMixin",
                    "goety:GoetyRenderCursedKnightNewArmorMixin",
                    "goety:GoetyRenderMaleficHelmMixin",
                    "goety:GoetyClientPlinthHooksMixin",
                    "goety:GoetyRenderModernModelPoseResetMixin+GoetyRenderModernEntityModelPoseResetMixin+GoetyRenderSarcophagusMixin",
                    "goety:GoetyRenderEnchantSwirlMixin+GoetyRenderEnchantLayerMixin",
                    "goety:GoetyParticleSmashBatchMixin+GoetyParticleSlamMixin+GoetyParticleSphereExplodeMixin",
                    "goety:GoetyCooldownSpecificMixin",
                    "goety:GoetyRitualCheckerModernMixin",
                    "goety:GoetyBlockOssuarySpawnerMixin",
                    "goety:GoetyServantGuardScanModernMixin",
                    "goety:GoetyBossApostleAsyncTeleportMixin",
                    "goety:GoetyBossObsidianMonolithModernMixin",
                    "goety:GoetyBossGraveMonstrosityMixin",
                    "goety_cataclysm:GoetyCataclysmNmHeadRendererMixin",
                    "goety_cataclysm:GoetyCataclysmDimensionalRiftMixin"
            );
            Set<String> actualUpstreamSkips = new LinkedHashSet<>();
            eval.unitStatuses().forEach((unitKey, status) -> {
                if (status == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED) {
                    actualUpstreamSkips.add(unitKey);
                }
            });
            var expectedSkips = new LinkedHashSet<>(expectedModernCompanionSkips);
            boolean nativeEnabled = NativeKernels.hasBundledNativeLibrary();
            if (!nativeEnabled) expectedSkips.addAll(NATIVE_ONLY_STOCK);
            for (String unit : NATIVE_ONLY_STOCK) {
                check(eval.unitStatuses().get(unit) == (nativeEnabled
                                ? MixinModule.Status.ACTIVE : MixinModule.Status.SKIPPED_UPSTREAM_CHANGED),
                        "Unexpected native-only Mixin state for " + unit);
            }
            check(actualUpstreamSkips.equals(expectedSkips) && eval.skippedUpstreamCount() == 31 + missingNativeMixins(),
                    "Unexpected stock 1.6.8 compatibility skips: " + actualUpstreamSkips);
            verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified the reference modpack: detected " + eval.detectedModsCount() + "/130 mods, "
                    + eval.activeMixinsCount() + "/" + REGISTERED_MIXINS + " Mixins active, 100% bytecode-linked.");
        }
    }

    private static void testNativeTargets(BytecodeProbe probe) {
        check(NativeKernelPatcher.matchesPerlin(probe) && NativeKernelPatcher.matchesMesh(probe), "Original native targets");
        var incompatible = new BytecodeProbe(name -> {
            if (!List.of(NativeKernelPatcher.PERLIN, NativeKernelPatcher.EMBEDDIUM_STORAGE).contains(name)) {
                return probe.findClass(name);
            }
            var copy = copyClass(probe, name);
            for (var method : copy.methods) {
                if (method.desc.equals(NativeKernelPatcher.NOISE_ARGS) || method.desc.equals(NativeKernelPatcher.UNPACK_ARGS)) {
                    method.instructions.insert(new InsnNode(Opcodes.NOP));
                }
            }
            return copy;
        }, probe::findMod);
        check(!NativeKernelPatcher.matchesPerlin(incompatible) && !NativeKernelPatcher.matchesMesh(incompatible),
                "Changed bodies keep the Java paths");
        var flags = new Properties();
        flags.setProperty("stannum.native", "false");
        var disabled = StannumMixinEngine.evaluate(probe, flags);
        check(!disabled.containsMixin("NativePerlinNoiseMixin") && !disabled.containsMixin("NativeMeshUnpackMixin")
                        && disabled.containsMixin("ImprovedNoisePermutationMixin")
                        && disabled.containsMixin("EmbeddiumChunkQuadSortScratchMixin"),
                "Disabling native leaves the existing Java optimizations selected");
    }

    private static void testMaidAndStructureFixes(BytecodeProbe probe, StannumMixinEngine.Evaluation fullPack) {
        var dedicated = StannumMixinEngine.evaluate(probe, new Properties(), true);
        for (String name : List.of("MaidCarryPassengerSyncMixin", "AbyssalRuinsLocateMixin", "RegionStructureScanMixin")) {
            check(fullPack.containsMixin(name) && dedicated.containsMixin(name),
                    name + " must patch integrated and dedicated servers");
        }
        var altered = new BytecodeProbe(name -> {
            if (!name.equals(AbyssalRuinsLocateCheck.STRUCTURE)) return probe.findClass(name);
            ClassNode copy = copyClass(probe, name);
            for (var method : copy.methods) {
                if (!"m_214086_".equals(method.name)) continue;
                for (var insn : method.instructions) {
                    if (insn instanceof org.objectweb.asm.tree.IntInsnNode number && number.operand == 15) {
                        number.operand = 16;
                    }
                }
            }
            return copy;
        }, probe::findMod);
        check(!AbyssalRuinsLocateCheck.matches(altered),
                "A changed Abyssal Ruins locate height must keep the original lookup");

        String storage = "net.minecraft.world.level.chunk.storage.RegionFileStorage";
        var renamedRegions = new BytecodeProbe(name -> {
            if (!name.equals(storage)) return probe.findClass(name);
            var copy = copyClass(probe, name);
            for (var method : copy.methods) {
                if (!method.name.equals("m_63711_")) continue;
                for (var instruction : method.instructions) {
                    if (instruction instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode concat
                            && concat.bsmArgs.length == 1) {
                        concat.bsmArgs = new Object[]{"r.\u0001.\u0001.mcr"};
                    }
                }
            }
            return copy;
        }, probe::findMod);
        check(!StannumMixinEngine.evaluate(renamedRegions, new Properties()).containsMixin("RegionStructureScanMixin"),
                "A changed region file name must keep the original scan");

        var disabled = new Properties();
        disabled.setProperty("stannum.maidCarryPassengerSync", "false");
        disabled.setProperty("stannum.regionStructureScan", "false");
        var original = StannumMixinEngine.evaluate(probe, disabled);
        check(!original.containsMixin("MaidCarryPassengerSyncMixin") && !original.containsMixin("RegionStructureScanMixin")
                        && original.containsMixin("AbyssalRuinsLocateMixin"),
                "The maid, region file and Abyssal Ruins patches must be independently configurable");
    }

    private static void testRandomBlockTickPatch(BytecodeProbe probe, StannumMixinEngine.Evaluation fullPack) {
        String serverLevel = "net.minecraft.server.level.ServerLevel";
        String level = "net.minecraft.world.level.Level";
        var dedicated = StannumMixinEngine.evaluate(probe, new Properties(), true);
        for (String name : List.of("RandomBlockTickMixin", "FireTickRuleMixin", "RandomTickCropGuardMixin")) {
            check(fullPack.containsMixin(name) && dedicated.containsMixin(name), name + " must apply on both server types");
        }
        check(fullPack.containsMixin("FluidCacheEmptyMixin") && dedicated.containsMixin("FluidCacheEmptyMixin"),
                "The stock ModernFix fluid handler must be recognized on both server types");
        var copy = copyClass(probe, serverLevel);
        check(RandomBlockTickPatcher.patch(copy), "The original random tick block must weave");
        var tick = copy.methods.stream().filter(m -> "m_8714_".equals(m.name)).findFirst().orElseThrow();
        int remainingVanillaPositionCalls = 0;
        int optimizedCalls = 0;
        for (var instruction : tick.instructions) {
            if (instruction instanceof MethodInsnNode call) {
                if ("m_46496_".equals(call.name)) remainingVanillaPositionCalls++;
                if (call.owner.equals("io/github/stannummc/stannum/worldgen/RandomBlockTick")) optimizedCalls++;
            }
        }
        check(remainingVanillaPositionCalls == 2 && optimizedCalls == 1 && !RandomBlockTickPatcher.patch(copy),
                "Weave the random block loop once and keep the two weather position calls");

        var changed = new BytecodeProbe(name -> {
            if (!level.equals(name)) return probe.findClass(name);
            var original = copyClass(probe, level);
            for (var method : original.methods) {
                if (!"m_46496_".equals(method.name)) continue;
                for (var instruction : method.instructions) {
                    if (instruction instanceof org.objectweb.asm.tree.LdcInsnNode constant
                            && Integer.valueOf(1013904223).equals(constant.cst)) constant.cst = 42;
                }
            }
            return original;
        }, probe::findMod);
        check(!RandomBlockTickPatcher.matches(changed), "Allow a different random sequence to run unchanged");

        String behaviour = "net.minecraft.world.level.block.state.BlockBehaviour";
        var variedFluidGetter = new BytecodeProbe(name -> {
            if (!behaviour.equals(name)) return probe.findClass(name);
            var original = copyClass(probe, behaviour);
            original.methods.stream().filter(m -> "m_5888_".equals(m.name)).findFirst().orElseThrow()
                    .instructions.insert(new org.objectweb.asm.tree.InsnNode(Opcodes.NOP));
            return original;
        }, probe::findMod);
        check(!ModernFixFluidCachePatcher.matches(variedFluidGetter)
                        && !ModernFixFluidCachePatcher.patch(copyClass(variedFluidGetter, behaviour)),
                "A nonmatching default block fluid getter must retain ModernFix's behavior");

        var disabled = new Properties();
        disabled.setProperty(RandomBlockTickPatcher.PROPERTY, "false");
        disabled.setProperty("stannum.fireTickRuleLookup", "false");
        disabled.setProperty(ModernFixFluidCachePatcher.PROPERTY, "false");
        var original = StannumMixinEngine.evaluate(probe, disabled);
        check(!original.containsMixin("RandomBlockTickMixin") && !original.containsMixin("FireTickRuleMixin")
                        && !original.containsMixin("FluidCacheEmptyMixin") && !original.containsMixin("RandomTickCropGuardMixin")
                        && original.containsMixin("VisibleChunkHolderLookupMixin"),
                "Disabling the new patches must preserve the previous chunk lookup optimization");
    }

    private static void testBeehiveGuardActivation(BytecodeProbe probe, StannumMixinEngine.Evaluation fullPack) {
        String guard = "BeehiveEmptyTrunkMixin";
        check(fullPack.containsMixin(guard) && StannumMixinEngine.evaluate(probe, new Properties(), true).containsMixin(guard),
                "The beehive guard should handle world generation on both integrated and dedicated servers");
        var disabledWorldgen = new Properties();
        disabledWorldgen.setProperty("stannum.module.vanilla_worldgen", "false");
        check(StannumMixinEngine.evaluate(probe, disabledWorldgen).containsMixin(guard),
                "The fix must remain active when optional world generation optimizations are disabled");
        String owner = "net.minecraft.world.level.levelgen.feature.treedecorators.BeehiveDecorator";
        ClassNode changed = copyClass(probe, owner);
        changed.methods.removeIf(method -> method.name.equals("m_214187_"));
        var changedProbe = new BytecodeProbe(name -> name.equals(owner) ? changed : probe.findClass(name), probe::findMod);
        check(!StannumMixinEngine.evaluate(changedProbe, new Properties()).containsMixin(guard),
                "The guard must skip an incompatible decorator");
    }

    private static void testNetherAndCompassActivation(BytecodeProbe probe, StannumMixinEngine.Evaluation fullPack) {
        String chunkLookup = "VisibleChunkHolderLookupMixin";
        String explorer = "ExplorersCompassHudMixin";
        String nature = "NaturesCompassHudMixin";
        var dedicated = StannumMixinEngine.evaluate(probe, new Properties(), true);
        check(fullPack.containsMixin(chunkLookup) && fullPack.containsMixin(explorer) && fullPack.containsMixin(nature)
                        && dedicated.containsMixin(chunkLookup) && !dedicated.containsMixin(explorer)
                        && !dedicated.containsMixin(nature),
                "Chunk lookup must apply on servers and compass HUD passes on clients");

        var disabled = new Properties();
        disabled.setProperty("stannum.compassHudOnce", "false");
        var originalHud = StannumMixinEngine.evaluate(probe, disabled);
        check(!originalHud.containsMixin(explorer) && !originalHud.containsMixin(nature)
                        && originalHud.containsMixin(chunkLookup),
                "The compass HUD switch must leave chunk lookup unchanged");

        String handler = "com.chaosthedude.explorerscompass.client.ClientEventHandler";
        String mod = "explorerscompass";
        var absent = new BytecodeProbe(name -> handler.equals(name) ? null : probe.findClass(name),
                id -> mod.equals(id) ? null : probe.findMod(id));
        var natureOnly = StannumMixinEngine.evaluate(absent, new Properties());
        check(!natureOnly.containsMixin(explorer) && natureOnly.containsMixin(nature),
                "Each compass patch must activate independently");

        var changed = new BytecodeProbe(name -> {
            if (!handler.equals(name)) return probe.findClass(name);
            var copy = copyClass(probe, handler);
            for (var method : copy.methods) {
                if (method.name.equals("onRenderTick")) {
                    method.instructions.insert(new MethodInsnNode(Opcodes.INVOKEVIRTUAL,
                            "net/minecraftforge/client/event/RenderGuiOverlayEvent$Post", "getOverlay",
                            "()Lnet/minecraftforge/client/gui/overlay/NamedGuiOverlay;", false));
                }
            }
            return copy;
        }, probe::findMod);
        check(!StannumMixinEngine.evaluate(changed, new Properties()).containsMixin(explorer),
                "A compass HUD that selects its own overlay must retain upstream rendering");

        String chunkMap = "net.minecraft.server.level.ChunkMap";
        var changedPromotion = new BytecodeProbe(name -> {
            if (!chunkMap.equals(name)) return probe.findClass(name);
            var copy = copyClass(probe, chunkMap);
            for (var method : copy.methods) {
                if (method.name.equals("m_140324_")) {
                    for (var instruction : method.instructions) {
                        if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                                && field.name.equals("f_140130_")) {
                            field.name = "differentVisibleMap";
                        }
                    }
                }
            }
            return copy;
        }, probe::findMod);
        check(!StannumMixinEngine.evaluate(changedPromotion, new Properties()).containsMixin(chunkLookup),
                "Do not reuse lookups when the cloned map is no longer published as the visible snapshot");
    }

    private static void testMeteorShowerActivation(BytecodeProbe probe, StannumMixinEngine.Evaluation fullPack) {
        String mixin = "MeteorShowerLoginMixin";
        String owner = "net.exmo.meteor_shower.server.ServerEntityManager";
        check(fullPack.containsMixin(mixin) && StannumMixinEngine.evaluate(probe, new Properties(), true).containsMixin(mixin),
                "The Meteor Shower login fix must apply on both client-integrated and dedicated servers");

        Properties disabled = new Properties();
        disabled.setProperty("stannum.meteorShowerDeferredSync", "false");
        check(!StannumMixinEngine.evaluate(probe, disabled).containsMixin(mixin),
                "Meteor Shower must retain the original login handler when disabled");

        BytecodeProbe missing = new BytecodeProbe(name -> owner.equals(name) ? null : probe.findClass(name),
                id -> "meteor_shower".equals(id) ? null : probe.findMod(id));
        check(!StannumMixinEngine.evaluate(missing, new Properties()).containsMixin(mixin),
                "Missing Meteor Shower must skip the login fix");

        BytecodeProbe changed = new BytecodeProbe(name -> {
            if (!owner.equals(name)) return probe.findClass(name);
            ClassNode copy = copyClass(probe, owner);
            for (var method : copy.methods) {
                if ("lambda$onPlayerLoggedIn$1".equals(method.name)) {
                    var code = BytecodeInstructions.of(method).code();
                    ((org.objectweb.asm.tree.LdcInsnNode) code[0]).cst = 2000L;
                }
            }
            return copy;
        }, probe::findMod);
        check(!StannumMixinEngine.evaluate(changed, new Properties()).containsMixin(mixin),
                "A changed login delay must keep its upstream handler");
    }

    private static void testYsmCreativePreviewActivation(BytecodeProbe probe, StannumMixinEngine.Evaluation fullPack) {
        String mixin = "YsmCreativeInventoryMixin";
        check(fullPack.containsMixin(mixin), "The preview fix must activate with both bundled mods installed");

        BytecodeProbe noRevelationFix = new BytecodeProbe(probe::findClass,
                id -> id.equals("revelationfix") ? null : probe.findMod(id));
        check(!StannumMixinEngine.evaluate(noRevelationFix, new Properties()).containsMixin(mixin),
                "YSM alone must use its upstream creative preview");

        BytecodeProbe noYsm = new BytecodeProbe(
                name -> name.startsWith("com.elfmcys.yesstevemodel.") ? null : probe.findClass(name),
                id -> id.equals("yes_steve_model") ? null : probe.findMod(id));
        check(!StannumMixinEngine.evaluate(noYsm, new Properties()).containsMixin(mixin),
                "RevelationFix alone must not activate a YSM preview");

        BytecodeProbe changedYsm = new BytecodeProbe(
                name -> name.equals(YsmInventoryPreview.STATE_CLASS) ? null : probe.findClass(name),
                probe::findMod);
        check(!StannumMixinEngine.evaluate(changedYsm, new Properties()).containsMixin(mixin),
                "YSM releases with a different preview interface must not activate the fix");

        ClassNode renamedState = new ClassNode();
        probe.findClass(YsmInventoryPreview.STATE_CLASS).accept(renamedState);
        for (MethodNode method : renamedState.methods) {
            if (method.name.equals(YsmInventoryPreview.STATE_ACCESSOR)) {
                if (method.desc.equals("()Z")) {
                    method.name = "getPreview";
                } else if (method.desc.equals("(Z)V")) {
                    method.name = "setPreview";
                }
            }
        }
        BytecodeProbe renamed = new BytecodeProbe(name -> name.equals(YsmInventoryPreview.STATE_CLASS)
                ? renamedState : probe.findClass(name), probe::findMod);
        check(new YsmInventoryPreview.Accessors("getPreview", "setPreview").equals(YsmInventoryPreview.resolveAccessors(renamed))
                        && StannumMixinEngine.evaluate(renamed, new Properties()).containsMixin(mixin),
                "YSM accessor rename should match the actual preview field");
        MethodNode actualGetter = renamedState.methods.stream().filter(method -> method.name.equals("getPreview"))
                .findFirst().orElseThrow();
        MethodNode duplicate = new MethodNode(actualGetter.access, "samePreviewGetter", "()Z", null, null);
        actualGetter.accept(duplicate);
        renamedState.methods.add(duplicate);
        BytecodeProbe ambiguous = new BytecodeProbe(name -> name.equals(YsmInventoryPreview.STATE_CLASS)
                ? renamedState : probe.findClass(name), probe::findMod);
        check(!StannumMixinEngine.evaluate(ambiguous, new Properties()).containsMixin(mixin),
                "Two replacement accessors for the same preview field must be skipped");
    }

    public static BytecodeProbe probeInstalledPack(ClassLoader loader) throws Exception {
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
        // Forge exposes JarJar nested dependencies (such as RevelationFix 4.0 / 4.9 inside GoetyRevelation)
        // in the loading mod list and classloader after JarJar discovery.
        String[] embeddedCandidates = {
                "META-INF/jarjar/[Forge]RevelationFix-1.20.1-4.9.jar",
                "META-INF/jarjar/[Forge]RevelationFix-1.20.1-4.0.jar"
        };
        for (String embedded : embeddedCandidates) {
            try (InputStream stream = loader.getResourceAsStream(embedded)) {
                if (stream == null) {
                    continue;
                }
                Map<String, byte[]> nestedClasses = new java.util.HashMap<>(1024);
                ModDetector.ModMetadata detectedFix = null;
                try (ZipInputStream jar = new ZipInputStream(stream)) {
                    for (ZipEntry entry; (entry = jar.getNextEntry()) != null; ) {
                        String entryName = entry.getName();
                        if (entryName.equals("META-INF/mods.toml")) {
                            String metadata = new String(jar.readAllBytes(), StandardCharsets.UTF_8);
                            if (metadata.lines().anyMatch(line -> line.matches("\\s*modId\\s*=\\s*\"revelationfix\".*"))) {
                                String ver = embedded.contains("4.9") ? "4.9" : "4.0";
                                detectedFix = new ModDetector.ModMetadata(
                                        "revelationfix", ver, ModDetector.Source.MODS_TOML);
                            }
                        } else if (entryName.endsWith(".class")) {
                            String dotName = entryName.substring(0, entryName.length() - 6).replace('/', '.');
                            nestedClasses.put(dotName, jar.readAllBytes());
                        }
                    }
                }
                if (detectedFix != null || !nestedClasses.isEmpty()) {
                    final ModDetector.ModMetadata fixMeta = detectedFix;
                    return new BytecodeProbe(
                            name -> {
                                ClassNode cn = probe.findClass(name);
                                if (cn != null) {
                                    return cn;
                                }
                                byte[] bytes = nestedClasses.get(name);
                                if (bytes == null) {
                                    return null;
                                }
                                ClassNode parsed = new ClassNode();
                                new ClassReader(bytes).accept(parsed, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                                return parsed;
                            },
                            id -> (fixMeta != null && id.equals(fixMeta.modId())) ? fixMeta : probe.findMod(id));
                }
            }
        }
        return probe;
    }

    private static void testSuperbWarfare0892Modpack(Path modJar, Path minecraftRoot,
                                                     Path sbw0892Jar, Path sbm251Jar, Path mae114Jar) throws Exception {
        List<URL> urls = buildPackUrls(modJar, minecraftRoot, null, null, List.of(sbw0892Jar, sbm251Jar, mae114Jar));
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = probeInstalledPack(loader);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());
            check(eval.detectedModsCount() == 89,
                    "Expected 89/130 mods detected with SBW 0.8.9.2 + SBM 2.5.1, got " + eval.detectedModsCount());
            check(eval.modDetections().get("superbwarfare").present()
                    && eval.moduleStatuses().get("superbwarfare") == MixinModule.Status.ACTIVE,
                    "superbwarfare 0.8.9.2 must be ACTIVE");
            check(eval.modDetections().get("simplebedrockmodel").present()
                    && eval.moduleStatuses().get("simplebedrockmodel") == MixinModule.Status.ACTIVE,
                    "simplebedrockmodel 2.5.1 must be ACTIVE");
            check(eval.containsMixin("SbmV1BedrockBoneMixin") && !eval.containsMixin("SbmV1LegacyBedrockBoneMixin"),
                    "SBM 2.5.1 must select SbmV1BedrockBoneMixin and leave SbmV1LegacyBedrockBoneMixin standby");
            check(eval.activeMixinsCount() == 425 - missingNativeMixins()
                            && eval.skippedUpstreamCount() == 32 + missingNativeMixins(),
                    "Unexpected active/standby Mixins on 1.6.8 + SBW 0.8.9.2: "
                            + eval.activeMixinsCount() + " statuses=" + eval.unitStatuses());
            verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified reference pack + Superb Warfare 0.8.9.2 + SBM 2.5.1: detected "
                    + eval.detectedModsCount() + "/130 mods, " + eval.activeMixinsCount()
                    + "/" + REGISTERED_MIXINS + " Mixins active, 100% @Shadow/@Overwrite/@Accessor/@Invoker & instruction-linked.");
        }
    }

    private static void testSuperbWarfare089Modpack(Path modJar, Path minecraftRoot,
                                                    Path sbw089Jar, Path sbm233Jar, Path mae112Jar) throws Exception {
        List<URL> urls = buildPackUrls(modJar, minecraftRoot, null, null, List.of(sbw089Jar, sbm233Jar, mae112Jar));
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = probeInstalledPack(loader);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());
            check(eval.detectedModsCount() == 89,
                    "Expected 89/130 mods detected with SBW 0.8.9 + SBM 2.3.3, got " + eval.detectedModsCount());
            check(eval.containsMixin("SbmV1LegacyBedrockBoneMixin") && !eval.containsMixin("SbmV1BedrockBoneMixin"),
                    "SBM 2.3.3 (8-arg AR helper) must select SbmV1LegacyBedrockBoneMixin cleanly");
            verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified reference pack + Superb Warfare 0.8.9 + SBM 2.3.3: detected "
                    + eval.detectedModsCount() + "/130 mods, " + eval.activeMixinsCount()
                    + "/" + REGISTERED_MIXINS + " Mixins active, 100% bytecode-linked.");
        }
    }

    private static void testSuperbWarfare088Modpack(Path modJar, Path minecraftRoot, Path sbw088Jar) throws Exception {
        List<URL> urls = buildPackUrls(modJar, minecraftRoot, null, null, List.of(sbw088Jar));
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = probeInstalledPack(loader);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());
            check(eval.detectedModsCount() == 88,
                    "Expected 88/130 mods detected with SBW 0.8.8 (no SBM, no RS), got " + eval.detectedModsCount());
            check(eval.modDetections().get("superbwarfare").present()
                    && eval.moduleStatuses().get("superbwarfare") == MixinModule.Status.ACTIVE,
                    "superbwarfare 0.8.8 must be ACTIVE");
            check(!eval.modDetections().get("simplebedrockmodel").present()
                    && eval.moduleStatuses().get("simplebedrockmodel") == MixinModule.Status.SKIPPED_MOD_ABSENT,
                    "simplebedrockmodel must be SKIPPED_MOD_ABSENT on SBW 0.8.8");

            String[] activeOn088 = {
                    "SuperbWarfareEntityTrackerMixin",
                    "SuperbWarfareObbWorldQueryMixin",
                    "SuperbWarfareObbMixin",
                    "SuperbWarfareSeekToolMixin",
                    "SuperbWarfareGunDataMixin",
                    "SuperbWarfareGunResourceMixin",
                    "SuperbWarfareCustomGunRendererMixin",
                    "SuperbWarfareVehicleDataCacheMixin"
            };
            for (String m : activeOn088) {
                check(eval.containsMixin(m), "SBW 0.8.8 should activate " + m + ", statuses=" + eval.unitStatuses());
            }
            String[] skippedOn088 = {
                    "SuperbWarfareObbCompanionMixin",
                    "SuperbWarfareOverlayTraceMixin",
                    "SuperbWarfareGunDataCompanionMixin",
                    "SuperbWarfareGeoVehicleRendererMixin",
                    "SuperbWarfareLightRegistryMixin"
            };
            for (String m : skippedOn088) {
                check(!eval.containsMixin(m)
                                && eval.unitStatuses().get("superbwarfare:" + m) == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED,
                        "SBW 0.8.8 must skip 0.8.9+-only Mixin cleanly: " + m);
            }
            check(eval.activeMixinsCount() == 416 - missingNativeMixins()
                            && eval.skippedUpstreamCount() == 36 + missingNativeMixins(),
                    "Unexpected Mixin counts on SBW 0.8.8: active="
                            + eval.activeMixinsCount() + " upstream=" + eval.skippedUpstreamCount());
            verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified reference pack + Superb Warfare 0.8.8: detected "
                    + eval.detectedModsCount() + "/130 mods, 10/15 SBW Mixins active, 5 0.8.9+-only units adapted, 100% bytecode-linked.");
        }
    }

    private static void testFullLatestModpack(Path modJar, Path minecraftRoot,
                                              Path latestRoot, boolean useTacz118) throws Exception {
        Path sliceA = latestRoot.resolve("sliceA");
        Path sliceB = latestRoot.resolve("sliceB");
        Path sliceC = latestRoot.resolve("sliceC");
        Path sliceD = latestRoot.resolve("sliceD");

        List<Path> latestJars = new ArrayList<>();
        if (useTacz118) {
            latestJars.add(sliceA.resolve("tacz-1.20.1-1.1.8-hotfix2.jar"));
            latestJars.add(sliceA.resolve("simplebedrockmodel-2.2.2-forge+mc1.20.1.jar"));
        } else {
            latestJars.add(sliceA.resolve("tacz-forge-1.20.1-1.2.0-hotfix.jar"));
            latestJars.add(sliceA.resolve("simplebedrockmodel-2.6.3-forge-mc1.20.1.jar"));
            latestJars.add(sliceA.resolve("mae-1.1.4.jar"));
            latestJars.add(sliceA.resolve("superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar"));
        }
        latestJars.add(sliceA.resolve("touhoulittlemaid-1.5.3-forge+mc1.20.1.jar"));
        latestJars.add(sliceA.resolve("ysm-2.6.5-forge+mc1.20.1-release.jar"));

        latestJars.add(sliceB.resolve("L_Enders_Cataclysm-3.31.jar"));
        latestJars.add(sliceB.resolve("lionfishapi-3.0.jar"));
        latestJars.add(sliceB.resolve("citadel-2.6.3-1.20.1.jar"));
        latestJars.add(sliceB.resolve("alexscaves-2.0.2.jar"));
        latestJars.add(sliceB.resolve("iceandfire-2.1.13-1.20.1-beta-5.jar"));
        latestJars.add(sliceB.resolve("iafdragonfix-2.0.5.jar"));

        latestJars.add(sliceC.resolve("Ecliptic-Seasons-1.20.1-forge-0.15.6-all.jar"));
        latestJars.add(sliceC.resolve("ShoulderSurfing-Forge-1.20.1-5.3.1.jar"));
        latestJars.add(sliceC.resolve("xaeroworldmap-forge-1.20.1-1.47.0.jar"));
        latestJars.add(sliceC.resolve("xaerominimap-forge-1.20.1-26.6.0.jar"));
        latestJars.add(sliceC.resolve("chloride-FORGE-mc1.20.1-v1.8.1.jar"));
        latestJars.add(sliceC.resolve("flerovium-forge-1.20.1-1.2.19-all.jar"));
        latestJars.add(sliceC.resolve("embeddium-0.3.31+mc1.20.1.jar"));
        latestJars.add(sliceC.resolve("CullLessLeaves-Reforged-1.20.1-1.0.5.jar"));

        latestJars.add(sliceD.resolve("modernfix-forge-5.28.8+mc1.20.1.jar"));
        latestJars.add(sliceD.resolve("irons_spellbooks-1.20.1-3.16.4.jar"));
        latestJars.add(sliceD.resolve("butchery-5.3.1-forge-1.20.1.jar"));
        latestJars.add(sliceD.resolve("mru-1.0.41+1.20.1-forge.jar"));
        latestJars.add(sliceD.resolve("Sounds-2.2.1+1.20.1+forge.jar"));
        latestJars.add(sliceD.resolve("soulslike-weaponry-1.4.10-1.20.1-forge.jar"));
        latestJars.add(sliceD.resolve("refinedstorage-1.12.4.jar"));

        Path forge47429 = sliceD.resolve("forge-1.20.1-47.4.29-universal.jar");
        List<URL> urls = buildFullLatestUrls(modJar, minecraftRoot,
                !useTacz118 && Files.isRegularFile(forge47429) ? forge47429 : null, latestJars);

        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = probeInstalledPack(loader);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());
            int expectedDetected = useTacz118 ? 88 : 89;
            check(eval.detectedModsCount() == expectedDetected,
                    "Expected " + expectedDetected + "/130 mods detected on full latest matrix (useTacz118="
                            + useTacz118 + "), got " + eval.detectedModsCount()
                            + " detections=" + eval.modDetections());

            String[] requiredLatestMixins = {
                    // TacZ 1.1.8 & 1.2.0
                    "TacZCubeDeserializerMixin", "TacZCubeGeometryMixin", "TacZPartPoseMixin",
                    "TacZAnimationEndpointsMixin", "TacZFirstPersonBufferMixin",
                    "TacZGunDataAccessorMixin", "TacZAttachmentDataAccessorMixin",
                    "TacZGunModelRenderMixin", "TacZStencilHelperMixin",
                    "TacZDisplayAccess", "TacZHotbarPrewarmMixin", "TacZModelReloadMixin",
                    // Touhou Little Maid 1.5.3 + YSM 2.6.5
                    "MaidAnimationConstantsMixin", "MaidRawKeyframeMixin", "YsmCreativeInventoryMixin",
                    // Cataclysm 3.31 + LionfishAPI 3.0 + Citadel 2.6.3 + Alex's Caves 2.0.2
                    "CataclysmVoidRuneMixin", "CataclysmVoidForgeMixin",
                    "CataclysmScreenShakeTrackerMixin", "CataclysmScreenShakeCameraMixin",
                    "CataclysmCapabilitiesMixin", "CataclysmItemRendererMixin", "CataclysmRenderPropertiesMixin",
                    "LionfishModelBoxMixin", "LionfishBasicModelBoxMixin",
                    "LionfishAdvancedModelBoxMixin", "LionfishEntityFluidMixin",
                    "CitadelWorldOpenMixin", "CitadelModelBoxMixin",
                    "CitadelAdvancedModelBoxMixin", "CitadelTabulaModelMixin",
                    "CaveCompatibilityTimeoutMixin", "AlexsCavesVoronoiMixin", "AlexsCavesBiomeRarityMixin",
                    // Ecliptic Seasons 0.15.6 + ShoulderSurfing 5.3.1 + Chloride 1.8.1 + Xaero 1.47/26.6 + Flerovium 1.2.19
                    "EclipticSeasonsExtraModelMixin", "EclipticSeasonsColorMixin",
                    "ShoulderSurfing5DynamicOffsetsMixin", "ShoulderSurfing5CollisionCacheMixin",
                    "ShoulderSurfing5CrosshairMixin", "ShoulderSurfing5AimingMixin",
                    "ChlorideFastBlocksMixin", "FleroviumFrustumMixin",
                    "XaeroDisconnectMixin", "XaeroMapDimensionMixin", "XaeroMapSaveLoadMixin",
                    "XaeroWorldMapCaveMixin", "XaeroWorldMapCaveStartMixin", "XaeroMinimapCaveMixin",
                    // ModernFix 5.28.8 + Vanilla NoiseChunk + Iron's Spells 3.16.4 + Butchery 5.3.1 + Souls 1.4.10 + RS 1.12.4
                    "SurfaceRuleBiomeSupplierMixin", "NoiseChunkWrapMixin",
                    "CauldronRecipeLookupModernMixin", "WishboneBrewingMixin",
                    "RefinedStorageDiskStateMixin", "RefinedStorageDriveModelMixin", "RefinedStorageModelKeyMixin"
            };
            for (String required : requiredLatestMixins) {
                check(eval.containsMixin(required),
                        "Latest 1.20.1 modpack matrix (useTacz118=" + useTacz118 + ") failed to activate "
                                + required + "; statuses=" + eval.unitStatuses());
            }

            if (useTacz118) {
                check(eval.containsMixin("SbmV1LegacyBedrockBoneMixin") && !eval.containsMixin("SbmV1BedrockBoneMixin"),
                        "TacZ 1.1.8 + SBM 2.2.2 must activate SbmV1LegacyBedrockBoneMixin");
            } else {
                check(eval.containsMixin("SbmV1BedrockBoneMixin")
                                && eval.containsMixin("SbmV2BoneStateMixin")
                                && eval.containsMixin("SbmV2BoneTreeMixin")
                                && eval.containsMixin("SbmV2PosePoolMixin")
                                && !eval.containsMixin("SbmV1LegacyBedrockBoneMixin"),
                        "TacZ 1.2.0 + SBM 2.6.3 must activate SBM v1 modern + v2 Mixins");
                check(eval.containsMixin("SuperbWarfareGeoVehicleRendererMixin")
                                && eval.containsMixin("SuperbWarfareOverlayTraceMixin"),
                        "Full 28/28 latest matrix must activate all SBW 0.8.9.2 Mixins");
            }

            // ModernFix 5.28.8 enables SequenceRuleMixin and faster_capabilities.CapabilityDispatcherMixin by default,
            // so SurfaceRuleSequenceMixin and forge:CapabilityDispatcherMixin yield cleanly without @Overwrite conflicts.
            check(!eval.containsMixin("SurfaceRuleSequenceMixin"),
                    "SurfaceRuleSequenceMixin should yield cleanly to ModernFix 5.28.8 SequenceRuleMixin");
            check(!eval.containsMixin("CapabilityDispatcherMixin") && eval.containsMixin("CapabilityListenersMixin"),
                    "CapabilityDispatcherMixin should yield cleanly to ModernFix 5.28.8 faster_capabilities while CapabilityListenersMixin stays active");

            verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified full latest 1.20.1 modpack ("
                    + (useTacz118 ? "TacZ 1.1.8 + SBM 2.2.2" : "TacZ 1.2.0 + SBM 2.6.3 + SBW 0.8.9.2 + Forge 47.4.29")
                    + "): detected " + eval.detectedModsCount() + "/130 mods, "
                    + eval.activeMixinsCount() + "/" + REGISTERED_MIXINS + " Mixins active, 100% bytecode-linked.");
        }
    }

    private static void testUpgradedModpack(Path modJar, Path minecraftRoot,
                                            Path upgradedDir, String taczJarName,
                                            List<Path> extraJars) throws Exception {
        List<URL> urls = buildPackUrls(modJar, minecraftRoot, upgradedDir, taczJarName, extraJars);
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            BytecodeProbe probe = probeInstalledPack(loader);
            StannumMixinEngine.Evaluation eval = StannumMixinEngine.evaluate(probe, new Properties());
            Map<String, MixinModule.Status> st = eval.unitStatuses();

            check(st.get("tacz:TacZSoundAssetsMixin+TacZPlaybackMixin")
                    == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED, "TacZ 1.1.8+/1.2.0 audio must skip cleanly");
            check(st.get("modernfix:ResourceListingMixin")
                    == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED, "ModernFix 5.28+ must skip legacy listing cleanly");
            check(st.get("irons_spellbooks:CauldronRecipeLookupMixin")
                    == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED, "Iron's Spells 3.16+ must skip legacy cauldron cleanly");
            check(st.get("mru:SoundsSupporterTimeoutMixin")
                    == MixinModule.Status.SKIPPED_UPSTREAM_CHANGED, "MRU 1.0.41 offline stub must skip cleanly");

            String[] mustStayActive = {
                    "TacZCubeDeserializerMixin",
                    "TacZCubeGeometryMixin",
                    "TacZPartPoseMixin",
                    "TacZAnimationEndpointsMixin",
                    "TacZFirstPersonBufferMixin",
                    "TacZGunDataAccessorMixin",
                    "TacZAttachmentDataAccessorMixin",
                    "TacZGunModelRenderMixin",
                    "TacZStencilHelperMixin",
                    "TacZDisplayAccess",
                    "TacZHotbarPrewarmMixin",
                    "TacZModelReloadMixin",
                    "SurfaceRuleBiomeSupplierMixin",
                    "CitadelWorldOpenMixin",
                    "CitadelModelBoxMixin",
                    "CitadelAdvancedModelBoxMixin",
                    "CitadelTabulaModelMixin",
                    "CaveCompatibilityTimeoutMixin",
                    "WishboneBrewingMixin",
                    "XaeroDisconnectMixin",
                    "XaeroMapDimensionMixin",
                    "XaeroMapSaveLoadMixin",
                    "MaidAnimationConstantsMixin",
                    "MaidRawKeyframeMixin",
            };
            for (String required : mustStayActive) {
                check(eval.containsMixin(required),
                        "Mixin lost active support on upgraded pack (" + taczJarName + "): " + required
                                + " statuses=" + st);
            }
            if (!extraJars.isEmpty()) {
                check(eval.containsMixin("SbmV2BoneStateMixin")
                        && eval.containsMixin("SuperbWarfareGeoVehicleRendererMixin"),
                        "Upgraded TacZ 1.2.0 + SBM 2.5.1 + SBW 0.8.9.2 must activate SBM v2 and SBW Mixins");
            }

            verifyAllActiveMixinsLinkCleanly(probe, eval.activeMixins());
            System.out.println("  Verified upgraded 1.20.1 classpath (" + taczJarName
                    + (extraJars.isEmpty() ? "" : " + SBW 0.8.9.2 + SBM 2.5.1") + "): detected "
                    + eval.detectedModsCount() + "/" + eval.totalModsCount() + " mods, "
                    + eval.activeMixinsCount() + " active, " + eval.skippedUpstreamCount()
                    + " upstream-adapted skips, 100% bytecode-linked.");
        }
    }

    public static void verifyAllActiveMixinsLinkCleanly(BytecodeProbe probe, List<String> activeMixins) {
        for (String relName : activeMixins) {
            String mixinClass = "io.github.stannummc.stannum.mixin." + relName;
            ClassNode mixinNode = probe.findClass(mixinClass);
            check(mixinNode != null, "Missing compiled Mixin class: " + mixinClass);

            List<String> targets = extractMixinTargets(mixinNode);
            List<String> existingTargets = targets.stream().filter(probe::hasClass).toList();
            check(!existingTargets.isEmpty(), "Active Mixin has zero existing target classes: " + relName);

            for (String target : existingTargets) {
                if (mixinNode.fields != null) {
                    for (FieldNode f : mixinNode.fields) {
                        if (hasAnnotation(f.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")
                                || hasAnnotation(f.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")) {
                            check(probe.hasField(target, f.name, f.desc),
                                    "Broken @Shadow field in " + relName + " on " + target + ": " + f.name + " " + f.desc);
                        }
                    }
                }
                if (mixinNode.methods != null) {
                    for (MethodNode m : mixinNode.methods) {
                        if (hasAnnotation(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")
                                || hasAnnotation(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")) {
                            check(probe.hasMethod(target, m.name, m.desc),
                                    "Broken @Shadow method in " + relName + " on " + target + ": " + m.name + m.desc);
                        }
                        if (hasAnnotation(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Overwrite;")
                                || hasAnnotation(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Overwrite;")) {
                            check(probe.hasMethod(target, m.name, m.desc),
                                    "Broken @Overwrite method in " + relName + " on " + target + ": " + m.name + m.desc);
                        }
                        AnnotationNode accessor = findAnnotation(m.visibleAnnotations,
                                "Lorg/spongepowered/asm/mixin/gen/Accessor;");
                        if (accessor != null) {
                            String fieldName = (String) annotationValue(accessor, "value");
                            check(fieldName != null && probe.hasField(target, fieldName, Type.getReturnType(m.desc).getDescriptor()),
                                    "Broken @Accessor in " + relName + " on " + target + ": " + fieldName);
                        }
                        AnnotationNode invoker = findAnnotation(m.visibleAnnotations,
                                "Lorg/spongepowered/asm/mixin/gen/Invoker;");
                        if (invoker != null) {
                            String methodName = (String) annotationValue(invoker, "value");
                            check(methodName != null && probe.hasMethod(target, methodName, m.desc),
                                    "Broken @Invoker in " + relName + " on " + target + ": " + methodName + m.desc);
                        }
                        if (m.instructions != null) {
                            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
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
                                    if (probe.hasClass(ownerName)) {
                                        check(hasMethodInHierarchy(probe, ownerName, mi.name, mi.desc, new LinkedHashSet<>()),
                                                "Broken method call in active Mixin " + relName + "." + m.name
                                                        + " -> " + ownerName + "." + mi.name + mi.desc);
                                    }
                                } else if (insn instanceof FieldInsnNode fi) {
                                    if (fi.owner.startsWith("java/") || fi.owner.startsWith("jdk/")
                                            || fi.owner.startsWith("org/joml/") || fi.owner.startsWith("it/unimi/")
                                            || fi.owner.equals(mixinNode.name)) {
                                        continue;
                                    }
                                    String ownerName = fi.owner.replace('/', '.');
                                    if (probe.hasClass(ownerName)) {
                                        check(hasFieldInHierarchy(probe, ownerName, fi.name, fi.desc, new LinkedHashSet<>()),
                                                "Broken field access in active Mixin " + relName + "." + m.name
                                                        + " -> " + ownerName + "." + fi.name + ":" + fi.desc);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static boolean hasMethodInHierarchy(BytecodeProbe probe, String className, String name, String desc, Set<String> visited) {
        if (className == null || !visited.add(className)) {
            return false;
        }
        if (className.startsWith("java.") || className.startsWith("jdk.")) {
            try {
                Class<?> c = Class.forName(className, false, StannumEngineAndCompatSmokeTest.class.getClassLoader());
                for (var m : c.getMethods()) {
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
            return true; // external unbundled runtime dependency (e.g. FastUtil/LWJGL not in URLClassLoader)
        }
        if (probe.hasMethod(className, name, desc)) {
            return true;
        }
        if ("<init>".equals(name) || "<clinit>".equals(name)) {
            return false;
        }
        if (node.superName != null && hasMethodInHierarchy(probe, node.superName.replace('/', '.'), name, desc, visited)) {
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

    private static boolean hasFieldInHierarchy(BytecodeProbe probe, String className, String name, String desc, Set<String> visited) {
        if (className == null || className.startsWith("java.") || className.startsWith("jdk.") || !visited.add(className)) {
            return false;
        }
        ClassNode node = probe.findClass(className);
        if (node == null) {
            return true;
        }
        if (probe.hasField(className, name, desc)) {
            return true;
        }
        if (node.superName != null && hasFieldInHierarchy(probe, node.superName.replace('/', '.'), name, desc, visited)) {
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

    private static List<URL> buildPackUrls(Path modJar, Path minecraftRoot,
                                           Path upgradedDir, String chosenTaczJar,
                                           List<Path> extraJars) throws Exception {
        List<URL> urls = new ArrayList<>();
        urls.add(modJar.toUri().toURL());
        Path libs = minecraftRoot.resolve("libraries");
        urls.add(libs.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-client.jar").toUri().toURL());
        urls.add(libs.resolve("net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar").toUri().toURL());
        urls.add(libs.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-universal.jar").toUri().toURL());
        urls.add(libs.resolve("org/joml/joml/1.10.5/joml-1.10.5.jar").toUri().toURL());
        urls.add(libs.resolve("it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar").toUri().toURL());
        urls.add(libs.resolve("com/google/guava/guava/31.1-jre/guava-31.1-jre.jar").toUri().toURL());

        Path baseMods = TestPaths.mods(minecraftRoot);
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(baseMods, "*.jar")) {
            for (Path jar : stream) {
                String name = jar.getFileName().toString().toLowerCase();
                if (name.startsWith("stannum-")) {
                    continue;
                }
                if (upgradedDir != null && isReplacedInUpgrade(name)) {
                    continue;
                }
                urls.add(jar.toUri().toURL());
            }
        }
        if (upgradedDir != null) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(upgradedDir, "*.jar")) {
                for (Path jar : stream) {
                    String name = jar.getFileName().toString();
                    if (name.toLowerCase().startsWith("tacz-") && !name.equals(chosenTaczJar)) {
                        continue;
                    }
                    urls.add(jar.toUri().toURL());
                }
            }
        }
        for (Path extra : extraJars) {
            urls.add(extra.toUri().toURL());
        }
        return urls;
    }

    private static List<URL> buildFullLatestUrls(Path modJar, Path minecraftRoot,
                                                 Path forgeUniversalOverride,
                                                 List<Path> latestJars) throws Exception {
        List<URL> urls = new ArrayList<>();
        urls.add(modJar.toUri().toURL());
        Path libs = minecraftRoot.resolve("libraries");
        urls.add(libs.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-client.jar").toUri().toURL());
        urls.add(libs.resolve("net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar").toUri().toURL());
        if (forgeUniversalOverride != null) {
            urls.add(forgeUniversalOverride.toUri().toURL());
        } else {
            urls.add(libs.resolve("net/minecraftforge/forge/1.20.1-47.3.22/forge-1.20.1-47.3.22-universal.jar").toUri().toURL());
        }
        urls.add(libs.resolve("org/joml/joml/1.10.5/joml-1.10.5.jar").toUri().toURL());
        urls.add(libs.resolve("it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar").toUri().toURL());
        urls.add(libs.resolve("com/google/guava/guava/31.1-jre/guava-31.1-jre.jar").toUri().toURL());

        Path baseMods = TestPaths.mods(minecraftRoot);
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(baseMods, "*.jar")) {
            for (Path jar : stream) {
                String name = jar.getFileName().toString().toLowerCase();
                if (name.startsWith("stannum-")
                        || isReplacedInFullLatestUpgrade(name)) {
                    continue;
                }
                urls.add(jar.toUri().toURL());
            }
        }
        for (Path jar : latestJars) {
            check(Files.isRegularFile(jar), "Missing latest test JAR: " + jar);
            urls.add(jar.toUri().toURL());
        }
        return urls;
    }

    private static boolean isReplacedInFullLatestUpgrade(String lowerFileName) {
        return isReplacedInUpgrade(lowerFileName)
                || lowerFileName.startsWith("ysm-")
                || lowerFileName.startsWith("l_enders_cataclysm-")
                || lowerFileName.startsWith("lionfishapi-")
                || lowerFileName.startsWith("iceandfire-")
                || lowerFileName.startsWith("iafdragonfix-")
                || lowerFileName.startsWith("eclipticseasons-")
                || lowerFileName.startsWith("shouldersurfing-")
                || lowerFileName.startsWith("xaeros_minimap")
                || lowerFileName.startsWith("embeddiumplus-")
                || lowerFileName.startsWith("embeddium-0.")
                || lowerFileName.startsWith("flerovium-")
                || lowerFileName.startsWith("culllessleaves-")
                || lowerFileName.startsWith("sounds-");
    }

    private static boolean isReplacedInUpgrade(String lowerFileName) {
        return lowerFileName.startsWith("tacz-")
                || lowerFileName.startsWith("modernfix-")
                || lowerFileName.startsWith("touhoulittlemaid-")
                || lowerFileName.startsWith("alexscaves-")
                || lowerFileName.startsWith("citadel-")
                || lowerFileName.startsWith("butcher-")
                || lowerFileName.startsWith("irons_spellbooks-")
                || lowerFileName.startsWith("mru-")
                || lowerFileName.startsWith("xaerosworldmap")
                || lowerFileName.startsWith("soulsweapons")
                || lowerFileName.startsWith("soulslike")
                || lowerFileName.startsWith("mekalus-");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
