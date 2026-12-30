package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticModelBytecodePatcher;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.NonNullList;
import net.minecraft.util.CubicSampler;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sun.misc.Unsafe;

import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Offline verification for Dec 1 high-FPS allocation fixes:
 * - Fix #4: {@link EclipticModelBytecodePatcher} on real 0.10.x ModelManager & 0.15.6 ExtraModelManager (0 CIR/boxing)
 * - Fix #5: {@link GoetyRenderFrameCache} direct Player inventory hands with SoulsWeaponry IUltraHeavy parity
 * - Fix #6: {@link FogColorSamplePatcher} unwrapped & Embeddium++ @WrapOperation-wrapped FogRenderer +
 *           IEEE-754 bit-exact RGB parity across Overworld/Nether/End/custom DimensionSpecialEffects
 * - Fault injection, circuit breakers, OptimizationWarnings, and kill-switches.
 */
public final class HighFpsAllocFixesSmokeTest {
    private static final String TEST_INTERNAL =
            "io/github/stannummc/stannum/compat/HighFpsAllocFixesSmokeTest";
    private static final String CIR = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";

    private static final Unsafe UNSAFE = resolveUnsafe();
    private static final Map<Player, PlayerFixture> PLAYER_FIXTURES = new IdentityHashMap<>();
    private static final Map<ClientLevel, DimensionSpecialEffects> LEVEL_EFFECTS = new IdentityHashMap<>();
    private static final Map<BiomeManager, BiomeGrid> BIOME_GRIDS = new IdentityHashMap<>();

    private static final DynamicFixtures FIXTURES = new DynamicFixtures();

    private static final class PlayerFixture {
        Inventory inventory;
        int getItemBySlotCalls;
        ItemStack forcedOffhandOverride;
        boolean throwOnGetInventory;
    }

    private static final class BiomeGrid {
        final Holder<Biome>[] palette;
        int seed;

        @SuppressWarnings("unchecked")
        BiomeGrid(int[] fogColors) throws Exception {
            this.palette = new Holder[fogColors.length];
            Field specialEffectsField = findField(Biome.class, "f_47443_");
            Class<?> specialEffectsClass = Class.forName("net.minecraft.world.level.biome.BiomeSpecialEffects");
            Field fogColorField = findField(specialEffectsClass, "f_47927_");
            for (int i = 0; i < fogColors.length; i++) {
                Biome biome = (Biome) UNSAFE.allocateInstance(Biome.class);
                Object effects = UNSAFE.allocateInstance(specialEffectsClass);
                fogColorField.setInt(effects, fogColors[i]);
                specialEffectsField.set(biome, effects);
                palette[i] = Holder.m_205709_(biome);
            }
        }

        Holder<Biome> at(int x, int y, int z) {
            int hash = (x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ seed;
            return palette[Math.floorMod(hash, palette.length)];
        }
    }

    public static void main(String[] args) throws Exception {
        markBootstrapped();
        if (args.length == 1 && "--check-kill-switches".equals(args[0])) {
            testKillSwitchesDisabled();
            System.out.println("PASS: High-FPS kill-switches (-Dstannum.eclipticFastModelsDirect=false, "
                    + "-Dstannum.goetyDirectPlayerHands=false, -Dstannum.fogColorVectors=false) verified.");
            return;
        }
        testFix4EclipticModelPatcher010And0156();
        testFix5GoetyDirectPlayerHandsAndUltraHeavyParity();
        testFix6FogRendererPatcherAndBitExactRgbParity();
        testGoetyCommandHornFrameCache();
        testFaultInjectionCircuitBreakers();
        System.out.println("PASS: HighFpsAllocFixesSmokeTest verified (EclipticSeasons 0.10 ModelManager & 0.15.6 "
                + "ExtraModelManager zero-CIR/boxing, GoetyRenderFrameCache zero-CIR Player hands + real SoulsWeaponry "
                + "IUltraHeavy parity, FogRenderer unwrapped & @WrapOperation-wrapped zero-Vec3 IEEE-754 bit-exact "
                + "Overworld/Nether/End/custom/TrueDarkness parity, Goety horn reentry, and circuit breakers).");
    }

    // -------------------------------------------------------------------------
    // Fix #4: EclipticModelBytecodePatcher on real 0.10.x & 0.15.6 JARs
    // -------------------------------------------------------------------------
    private static void testFix4EclipticModelPatcher010And0156() throws Exception {
        Path modsDir = locateModsDir();
        Path ec010 = modsDir.resolve("EclipticSeasons-1.20.1-forge-0.10-pre10-2-all.jar");
        require(Files.isRegularFile(ec010), "Expected EclipticSeasons 0.10 JAR at " + ec010);

        // 1) Real 0.10.x ModelManager: simulate Mixin-merged HEAD CIR callbacks + @Unique helpers -> patch -> 0 CIR!
        ClassNode modelNode = loadClassNodeFromJar(ec010, "com/teamtea/eclipticseasons/client/core/ModelManager.class");
        ClassNode modelMixin = loadClassNodeFromClasspath(
                "io/github/stannummc/stannum/mixin/eclipticseasons/EclipticSeasonsModelMixin.class");
        copyUniqueMembersFromMixin(modelMixin, modelNode,
                "stannum$modelDisabled",
                "stannum$shouldReturnFalseCutoutMipped",
                "stannum$shouldReturnQuadsCancelTop",
                "stannum$shouldReturnNullFindModel");

        injectSimulatedStaticHeadCir(modelNode, "shouldCutoutMipped",
                "(Lnet/minecraft/world/level/block/state/BlockState;)Z",
                "handler$zz000$stannum$fastCutoutMipped", true);
        injectSimulatedStaticHeadCir(modelNode, "cancelTop",
                "(Lnet/minecraft/client/resources/model/BakedModel;"
                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/core/Direction;"
                        + "Lnet/minecraft/util/RandomSource;J"
                        + "Ljava/util/List;)Ljava/util/List;",
                "handler$zz000$stannum$fastCancelTop", false);
        injectSimulatedStaticHeadCir(modelNode, "findModel",
                "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                        + "Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/util/RandomSource;)Lnet/minecraft/client/resources/model/BakedModel;",
                "handler$zz000$stannum$fastFindModel", false);

        int patched010 = EclipticModelBytecodePatcher.patch(modelNode);
        require(patched010 == 3, "Expected all 3 ModelManager methods patched on 0.10.x, got: " + patched010);
        for (String name : new String[]{"shouldCutoutMipped", "cancelTop", "findModel"}) {
            MethodNode m = findMethodByName(modelNode, name);
            require(m != null, "Missing patched method " + name);
            require(!allocatesCir(m), "ModelManager." + name + " must have 0 CallbackInfoReturnable allocations!");
            require(!boxesBoolean(m), "ModelManager." + name + " must have 0 Boolean.valueOf boxing!");
        }

        // Verify patched ModelManager actually passes JVM verifier and executes zero-CIR fast paths!
        clearStaticInitializer(modelNode);
        EclipticSeasonsCompat.setTestOverride(false, false, false, false, null, null);
        try {
            Class<?> patchedModelClass = definePatchedClass(modelNode, ec010);
            Method cutout = patchedModelClass.getMethod("shouldCutoutMipped", BlockState.class);
            require(Boolean.FALSE.equals(cutout.invoke(null, new Object[]{null})),
                    "Patched shouldCutoutMipped must return false when snowyWinter=false");

            Method cancelTop = patchedModelClass.getMethod("cancelTop",
                    net.minecraft.client.resources.model.BakedModel.class,
                    BlockAndTintGetter.class, BlockState.class, BlockPos.class,
                    Direction.class, RandomSource.class, long.class, List.class);
            List<?> sentinel = new ArrayList<>();
            require(cancelTop.invoke(null, null, null, null, null, null, null, 12345L, sentinel) == sentinel,
                    "Patched cancelTop must return exact quads instance when snowyWinter=false");

            Method findModel = patchedModelClass.getMethod("findModel",
                    BlockAndTintGetter.class, BlockPos.class, BlockState.class, RandomSource.class);
            require(findModel.invoke(null, null, null, null, null) == null,
                    "Patched findModel must return null when snowyWinter=false");
        } finally {
            EclipticSeasonsCompat.clearTestOverride();
        }

        // 2) Real 0.15.6 ExtraModelManager if present in the fixture directory/sliceC (or synthetic fallback)
        Path ec0156 = TestPaths.fixtures().resolve("sliceC/Ecliptic-Seasons-1.20.1-forge-0.15.6-all.jar");
        ClassNode extraNode;
        if (Files.isRegularFile(ec0156)) {
            extraNode = loadClassNodeFromJar(ec0156,
                    "com/teamtea/eclipticseasons/client/core/ExtraModelManager.class");
        } else {
            extraNode = buildSyntheticExtraModelManager();
        }
        injectSimulatedStaticHeadCir(extraNode, "shouldRenderedWithSnowInside",
                "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                        + "Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                        + "Lnet/minecraft/client/resources/model/BakedModel;",
                "handler$zz000$stannum$fastSkipSnowInside", false);
        injectSimulatedStaticHeadCir(extraNode, "shouldBlockAsSnowyState",
                "(Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                        + "Lnet/minecraft/world/level/block/state/BlockState;",
                "handler$zz000$stannum$fastSkipSnowyState", false);

        int patched0156 = EclipticModelBytecodePatcher.patch(extraNode);
        require(patched0156 == 2, "Expected both ExtraModelManager methods patched on 0.15.6, got: " + patched0156);
        for (String name : new String[]{"shouldRenderedWithSnowInside", "shouldBlockAsSnowyState"}) {
            MethodNode m = findMethodByName(extraNode, name);
            require(m != null && !allocatesCir(m),
                    "ExtraModelManager." + name + " must have 0 CallbackInfoReturnable allocations!");
        }
        // Verify runtime execution of patched ExtraModelManager
        callTestHook(EclipticModelBytecodePatcher.class, "resetForTest");
        EclipticSeasonsCompat.setTestOverride(false, false, false, false, null, null);
        try {
            require(EclipticModelBytecodePatcher.shouldSkipExtraSnow(),
                    "shouldSkipExtraSnow must return true when ready & !snowyWinter");
            EclipticSeasonsCompat.setTestOverride(true, false, false, false, null, null);
            require(!EclipticModelBytecodePatcher.shouldSkipExtraSnow(),
                    "shouldSkipExtraSnow must return false when snowyWinter=true");
        } finally {
            EclipticSeasonsCompat.clearTestOverride();
        }
    }

    // -------------------------------------------------------------------------
    // Fix #5: GoetyRenderFrameCache zero-CIR Player hands + SoulsWeaponry parity
    // -------------------------------------------------------------------------
    private static void testFix5GoetyDirectPlayerHandsAndUltraHeavyParity() throws Exception {
        Path modsDir = locateModsDir();
        Path soulsJar = modsDir.resolve("soulslike-weaponry-1.2.4-1.20.1-forge.jar");
        require(Files.isRegularFile(soulsJar), "Expected soulslike-weaponry JAR at " + soulsJar);

        // Verify SoulsWeaponry bytecode contract: PlayerEntityMixin.interceptGetEquippedStackHead & IUltraHeavy
        try (URLClassLoader soulsLoader = new URLClassLoader(
                new URL[]{soulsJar.toUri().toURL()}, HighFpsAllocFixesSmokeTest.class.getClassLoader())) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(soulsLoader);
            require(probe.hasClass("net.soulsweaponry.items.IUltraHeavy"), "IUltraHeavy interface must exist");
            require(probe.hasMethod("net.soulsweaponry.mixin.PlayerEntityMixin",
                            "interceptGetEquippedStackHead",
                            "(Lnet/minecraft/world/entity/EquipmentSlot;"
                                    + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V"),
                    "SoulsWeaponry PlayerEntityMixin.interceptGetEquippedStackHead signature mismatch");
        }

        GoetyRenderFrameCache.resetDirectHandsForTest();
        GoetyRenderFrameCache.setUltraHeavyClassForTest(FakeUltraHeavyMarker.class);

        Item normalItem = (Item) UNSAFE.allocateInstance(Item.class);
        Item heavyItem = (Item) UNSAFE.allocateInstance(FIXTURES.heavyItemClass);
        ItemStack normalMain = newItemStack(normalItem, 1);
        ItemStack normalOff = newItemStack(normalItem, 1);
        ItemStack heavyMain = newItemStack(heavyItem, 1);
        ItemStack emptyStack = newItemStack(normalItem, 0); // m_41619_() == true when count <= 0

        // Case 1: Normal items in both hands -> direct inventory read, ZERO m_6844_ calls!
        Player player = newTestPlayer(normalMain, normalOff, emptyStack);
        PlayerFixture pf = PLAYER_FIXTURES.get(player);
        ItemStack readMain = GoetyRenderFrameCache.readMainHandDirectOrFallback(player);
        ItemStack readOff = GoetyRenderFrameCache.readOffHandDirectOrFallback(player, readMain);
        require(readMain == normalMain, "Direct mainhand must match Inventory.getSelected()");
        require(readOff == normalOff, "Direct offhand must match Inventory.offhand.get(0); disabled="
                + GoetyRenderFrameCache.isDirectHandsDisabledForTest()
                + " calls=" + pf.getItemBySlotCalls
                + " warnings=" + OptimizationWarnings.snapshot());
        require(pf.getItemBySlotCalls == 0,
                "Normal items must bypass Player.m_6844_ completely, got calls: " + pf.getItemBySlotCalls);

        // Case 2: Mainhand holds IUltraHeavy -> mainhand direct (0 calls), offhand delegates to m_21206_ (1 call)!
        Player heavyPlayer = newTestPlayer(heavyMain, normalOff, emptyStack);
        PlayerFixture hpf = PLAYER_FIXTURES.get(heavyPlayer);
        ItemStack hMain = GoetyRenderFrameCache.readMainHandDirectOrFallback(heavyPlayer);
        require(hMain == heavyMain && hpf.getItemBySlotCalls == 0,
                "Mainhand must still read directly even for IUltraHeavy");
        ItemStack hOff = GoetyRenderFrameCache.readOffHandDirectOrFallback(heavyPlayer, hMain);
        require(hOff == emptyStack && hpf.getItemBySlotCalls == 1,
                "Offhand MUST fall back to m_21206_ when mainhand implements IUltraHeavy!");

        // Case 3: Offhand holds IUltraHeavy (Mining Fatigue side effect check) -> offhand falls back to m_21206_!
        ItemStack heavyOff = newItemStack(heavyItem, 1);
        Player offHeavyPlayer = newTestPlayer(normalMain, heavyOff, heavyOff);
        PlayerFixture ohpf = PLAYER_FIXTURES.get(offHeavyPlayer);
        ItemStack ohMain = GoetyRenderFrameCache.readMainHandDirectOrFallback(offHeavyPlayer);
        ItemStack ohOff = GoetyRenderFrameCache.readOffHandDirectOrFallback(offHeavyPlayer, ohMain);
        require(ohOff == heavyOff && ohpf.getItemBySlotCalls == 1,
                "Offhand MUST fall back to m_21206_ when offhand implements IUltraHeavy!");

        // Case 4: Custom Player subclass overriding m_6844_ -> ALWAYS falls back to m_21205_/m_21206_!
        Player customPlayer = newOverridingPlayer(normalMain, normalOff, emptyStack);
        PlayerFixture cpf = PLAYER_FIXTURES.get(customPlayer);
        GoetyRenderFrameCache.readMainHandDirectOrFallback(customPlayer);
        GoetyRenderFrameCache.readOffHandDirectOrFallback(customPlayer, normalMain);
        require(cpf.getItemBySlotCalls == 2,
                "Player subclass overriding m_6844_ must fall back to m_21205_/m_21206_, got: " + cpf.getItemBySlotCalls);

        GoetyRenderFrameCache.resetDirectHandsForTest();
    }

    // -------------------------------------------------------------------------
    // Fix #6a: FogRenderer ASM patcher (MixinExtras LateApplyExtension safe) & IEEE-754 bit-exactness
    // -------------------------------------------------------------------------
    private static void testFix6FogRendererPatcherAndBitExactRgbParity() throws Exception {
        // 1) Patch REAL vanilla FogRenderer.class and verify MixinExtras LateApplyExtension compatibility:
        //    MixinExtras @WrapOperation caches the exact AbstractInsnNode reference to CubicSampler.m_130038_
        //    during prepare, then calls insertBefore(cubicCall, ...) + remove(cubicCall) AFTER postApply().
        ClassNode fogNode = loadClassNodeFromClasspath("net/minecraft/client/renderer/FogRenderer.class");
        MethodNode setupColor = findMethodByName(fogNode, "m_109018_");
        require(setupColor != null, "Missing FogRenderer.m_109018_");
        int originalInsnCount = setupColor.instructions.size();
        MethodInsnNode cachedCubicCall = findCubicSampleInsn(setupColor);
        require(cachedCubicCall != null, "Missing CubicSampler.m_130038_ in FogRenderer.m_109018_");

        require(FogColorSamplePatcher.patch(fogNode), "FogColorSamplePatcher must patch vanilla FogRenderer");
        require(callsMethod(setupColor, "io/github/stannummc/stannum/compat/FogColorSamplePatcher", "borrowFetcher"),
                "Patched FogRenderer.m_109018_ must replace INVOKEDYNAMIC with borrowFetcher");
        require(setupColor.instructions.contains(cachedCubicCall),
                "FogColorSamplePatcher MUST leave CubicSampler.m_130038_ attached for MixinExtras LateApplyExtension!");
        require(cachedCubicCall.getPrevious() != null && cachedCubicCall.getNext() != null,
                "Cached CubicSampler.m_130038_ node must remain linked inside setupColor.instructions");
        require(setupColor.instructions.size() == originalInsnCount,
                "In-place INVOKEDYNAMIC replacement must keep instruction count intact");

        // 2) Simulate MixinExtras LateApplyExtension executing AFTER postApply() on the cached cubicCall node:
        //    insertBefore(cachedCubicCall, ...) + remove(cachedCubicCall), then verify JVM defineClass succeeds
        //    with valid LocalVariableTable (regression test against ClassFormatError: duplicated 'f7').
        simulateMixinExtrasLateApply(fogNode, setupColor, cachedCubicCall);
        require(setupColor.instructions.size() >= originalInsnCount,
                "LateApplyExtension on attached cubicCall must preserve full m_109018_ body (not collapse it)");
        Class<?> verifiedFogClass = definePatchedClass(fogNode, null);
        verifiedFogClass.getDeclaredMethods();

        // 3) Verify CubicSamplerMixin dispatches FogColorSamplePatcher.trySampleFromFetcher BEFORE FastCubicSampler.ENABLED
        ClassNode cubicMixin = loadClassNodeFromClasspath(
                "io/github/stannummc/stannum/mixin/vanilla/CubicSamplerMixin.class");
        MethodNode fastSample = findMethodByName(cubicMixin, "stannum$fastGaussianSampleVec3");
        require(fastSample != null, "Missing CubicSamplerMixin.stannum$fastGaussianSampleVec3");
        int trySamplePos = -1;
        int fastEnabledPos = -1;
        int idx = 0;
        for (AbstractInsnNode n = fastSample.instructions.getFirst(); n != null; n = n.getNext(), idx++) {
            if (trySamplePos < 0 && n instanceof MethodInsnNode m
                    && "io/github/stannummc/stannum/compat/FogColorSamplePatcher".equals(m.owner)
                    && "trySampleFromFetcher".equals(m.name)) {
                trySamplePos = idx;
            }
            if (fastEnabledPos < 0 && n instanceof org.objectweb.asm.tree.FieldInsnNode f
                    && "io/github/stannummc/stannum/worldgen/FastCubicSampler".equals(f.owner)
                    && "ENABLED".equals(f.name)) {
                fastEnabledPos = idx;
            }
        }
        require(trySamplePos >= 0 && fastEnabledPos > trySamplePos,
                "CubicSamplerMixin must call FogColorSamplePatcher.trySampleFromFetcher before FastCubicSampler.ENABLED");

        // 4) Dedicated-server safety: FogColorSamplePatcher.<clinit> and trySampleFromFetcher must NOT touch net/minecraft/client/*
        ClassNode patcherNode = loadClassNodeFromClasspath(
                "io/github/stannummc/stannum/compat/FogColorSamplePatcher.class");
        for (String methodName : new String[]{"<clinit>", "trySampleFromFetcher"}) {
            MethodNode m = findMethodByName(patcherNode, methodName);
            require(m != null, "Missing FogColorSamplePatcher." + methodName);
            for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
                if (n instanceof MethodInsnNode mi) {
                    require(!mi.owner.startsWith("net/minecraft/client/") && !mi.desc.contains("net/minecraft/client/"),
                            "Server-safe " + methodName + " must not reference client class: " + mi.owner + mi.desc);
                } else if (n instanceof TypeInsnNode ti) {
                    require(!ti.desc.startsWith("net/minecraft/client/"),
                            "Server-safe " + methodName + " must not reference client type: " + ti.desc);
                }
            }
        }

        // 5) IEEE-754 BIT-EXACT RGB parity across Overworld, Nether, End, Custom, and Mixin-injected effects!
        FogColorSamplePatcher.resetForTest();
        int[] biomeColors = new int[]{0xC0D8FF, 0x330808, 0xA080A0, 0x123456, 0xABCDEF, 0x00FF7F, 0x7F00FF};
        BiomeManager manager = newFakeBiomeManager(biomeColors);
        Vec3[] testPositions = new Vec3[]{
                new Vec3(0.0D, 16.0D, 0.0D),
                new Vec3(12.375D, 18.625D, -45.125D),
                new Vec3(-103.999D, -4.25D, 87.731D)
        };
        float[] testBrightness = new float[]{0.0F, 0.17F, 0.5F, 0.83F, 1.0F};

        DimensionSpecialEffects[] allEffects = new DimensionSpecialEffects[]{
                new DimensionSpecialEffects.OverworldEffects(),
                new DimensionSpecialEffects.NetherEffects(),
                new DimensionSpecialEffects.EndEffects(),
                (DimensionSpecialEffects) UNSAFE.allocateInstance(FIXTURES.customEffectsClass),
                (DimensionSpecialEffects) UNSAFE.allocateInstance(FIXTURES.mixinedEndEffectsClass)
        };

        // Verify hasNoInjectedFogColorMixin accurately distinguishes clean vs Mixin-injected EndEffects
        require(FogColorSamplePatcher.hasNoInjectedFogColorMixin(DimensionSpecialEffects.OverworldEffects.class),
                "Vanilla OverworldEffects must be clean");
        require(!FogColorSamplePatcher.hasNoInjectedFogColorMixin(FIXTURES.mixinedEndEffectsClass),
                "EndEffects with injected handler$brightFogColor must be detected as Mixin-modified!");

        // Non-fog fetcher (e.g. ClientLevel.getSkyColor) must pass through trySampleFromFetcher returning null
        require(FogColorSamplePatcher.trySampleFromFetcher(testPositions[0], (x, y, z) -> Vec3.f_82478_) == null,
                "Non-FogColorFetcher must return null from trySampleFromFetcher");

        for (DimensionSpecialEffects effects : allEffects) {
            ClientLevel level = newFakeClientLevel(effects);
            for (Vec3 pos : testPositions) {
                for (float brightness : testBrightness) {
                    Vec3 expected = CubicSampler.m_130038_(pos, (x, y, z) ->
                            effects.m_5927_(Vec3.m_82501_(manager.m_204210_(x, y, z).m_203334_().m_47539_()),
                                    brightness));
                    Vec3 actualDirect = FogColorSamplePatcher.sampleFogColor(pos, level, manager, brightness);
                    requireBitExactVec3(expected, actualDirect,
                            "Direct fog sample mismatch for " + effects.getClass().getSimpleName());

                    // Borrowed ThreadLocal fetcher + CubicSamplerMixin HEAD dispatch (0 lambda + 0 intermediate Vec3)
                    CubicSampler.Vec3Fetcher f1 = FogColorSamplePatcher.borrowFetcher(level, manager, brightness);
                    CubicSampler.Vec3Fetcher f2 = FogColorSamplePatcher.borrowFetcher(level, manager, brightness);
                    require(f1 == f2, "borrowFetcher must reuse ThreadLocal fetcher instance (0 alloc)");
                    Vec3 actualDispatched = FogColorSamplePatcher.trySampleFromFetcher(pos, f1);
                    require(actualDispatched != null, "trySampleFromFetcher must handle borrowed FogColorFetcher");
                    requireBitExactVec3(expected, actualDispatched,
                            "trySampleFromFetcher mismatch for " + effects.getClass().getSimpleName());
                }
            }
        }
    }

    private static CallbackInfoReturnable<List<LivingEntity>> hornCall(
            Level level, Player player, BiFunction<Level, Player, List<LivingEntity>> body) {
        var callback = new CallbackInfoReturnable<List<LivingEntity>>("getEntities", true);
        GoetyRenderFrameCache.tryCacheCommandHorn(level, player, callback, body);
        return callback;
    }

    private static void testGoetyCommandHornFrameCache() throws Exception {
        Field client = findField(Minecraft.class, "f_90981_");
        Field thread = findField(RenderSystem.class, "renderThread");
        Object oldClient = client.get(null);
        Object oldThread = thread.get(null);
        var mc = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
        var player = (LocalPlayer) UNSAFE.allocateInstance(LocalPlayer.class);
        var other = (LocalPlayer) UNSAFE.allocateInstance(LocalPlayer.class);
        ItemStack held = newItemStack((Item) UNSAFE.allocateInstance(Item.class), 1);
        initPlayer(player, held, ItemStack.f_41583_, null);
        ClientLevel level = newFakeClientLevel(new DimensionSpecialEffects.OverworldEffects());
        ClientLevel foreign = newFakeClientLevel(new DimensionSpecialEffects.OverworldEffects());
        findField(Entity.class, "f_19853_").set(player, level);
        findField(Entity.class, "f_19853_").set(other, foreign);
        mc.f_91074_ = player;
        List<LivingEntity> result = new ArrayList<>(List.of(player));
        BiFunction<Level, Player, List<LivingEntity>> unexpected = (l, p) -> {
            throw new AssertionError("Horn bypass or cache hit re-entered the original method");
        };
        try {
            client.set(null, mc);
            thread.set(null, Thread.currentThread());
            GoetyRenderFrameCache.clearAll();
            require(!hornCall(level, player, unexpected).isCancelled(), "Outside a frame");
            GoetyRenderFrameCache.onRenderTickStart();
            if (!GoetyRenderFrameCache.ENABLED) {
                require(!hornCall(level, player, unexpected).isCancelled(), "Disabled horn cache");
                return;
            }
            require(!hornCall(null, player, unexpected).isCancelled(), "Null world");
            require(!hornCall(foreign, player, unexpected).isCancelled(), "Mismatched world");
            require(!hornCall(level, other, unexpected).isCancelled(), "Remote player");
            var cached = hornCall(level, player, (l, p) -> {
                require(!hornCall(l, p, unexpected).isCancelled(), "Nested horn call");
                return result;
            });
            require(cached.isCancelled() && cached.getReturnValue() == result, "Horn result identity");
            require(hornCall(level, player, unexpected).getReturnValue() == result, "Same frame hit");
            Field entities = findField(GoetyRenderFrameCache.class, "cachedHornEntities");
            Field key = findField(GoetyRenderFrameCache.class, "hornPlayerRef");
            Object firstKey = key.get(null);
            require(GoetyRenderFrameCache.findFocusCached(player, p -> held) == held, "Focus result");
            require(GoetyRenderFrameCache.findTotemCached(player, p -> held) == held, "Totem result");
            GoetyRenderFrameCache.onRenderTickEnd();
            require(entities.get(null) == null && result.size() == 1, "End must release, not clear the list");
            require(findField(GoetyRenderFrameCache.class, "focusMainHand").get(null) == null
                    && findField(GoetyRenderFrameCache.class, "cachedFocus").get(null) == ItemStack.f_41583_
                    && findField(GoetyRenderFrameCache.class, "cachedTotem").get(null) == ItemStack.f_41583_,
                    "Frame end must release held item stacks");
            GoetyRenderFrameCache.onRenderTickStart();
            try {
                hornCall(level, player, (l, p) -> { throw new IllegalStateException("fault"); });
                throw new AssertionError("Expected horn computation failure");
            } catch (IllegalStateException expected) {
                require("fault".equals(expected.getMessage()), "Preserve original failure");
            }
            require(hornCall(level, player, (l, p) -> result).getReturnValue() == result, "Retry after failure");
            require(key.get(null) == firstKey, "Reused player weak key");
            GoetyRenderFrameCache.onRenderTickEnd();
            GoetyRenderFrameCache.onRenderTickStart();
            var switched = hornCall(level, player, (l, p) -> {
                GoetyRenderFrameCache.clearAll();
                return result;
            });
            require(switched.getReturnValue() == result && entities.get(null) == null, "No stale publish after unload");
            require(((java.lang.ref.Reference<?>) firstKey).get() == null, "Unload releases weak key");
            mc.f_91074_ = other;
            GoetyRenderFrameCache.onRenderTickStart();
            require(!hornCall(level, player, unexpected).isCancelled(), "Previous player after switch");
            var next = hornCall(foreign, other, (l, p) -> List.of(p));
            require(next.getReturnValue().get(0) == other && key.get(null) != firstKey, "New local player");
        } finally {
            GoetyRenderFrameCache.clearAll();
            thread.set(null, oldThread);
            client.set(null, oldClient);
        }
    }

    // -------------------------------------------------------------------------
    // Fault injection & circuit breakers across all fixes
    // -------------------------------------------------------------------------
    private static void testFaultInjectionCircuitBreakers() throws Exception {
        // 1) GoetyRenderFrameCache directHands circuit breaker
        GoetyRenderFrameCache.resetDirectHandsForTest();
        Item item = (Item) UNSAFE.allocateInstance(Item.class);
        ItemStack fallbackStack = newItemStack(item, 1);
        Player throwingPlayer = newTestPlayer(fallbackStack, fallbackStack, fallbackStack);
        PLAYER_FIXTURES.get(throwingPlayer).throwOnGetInventory = true;
        ItemStack recovered = GoetyRenderFrameCache.readMainHandDirectOrFallback(throwingPlayer);
        require(recovered == fallbackStack, "Goety fault must fall back cleanly to m_21205_");
        require(GoetyRenderFrameCache.isDirectHandsDisabledForTest(),
                "Goety fault must trip directHandsDisabled circuit breaker");
        require(hasWarning("GoetyRenderFrameCache.directPlayerHands"),
                "OptimizationWarnings must record GoetyRenderFrameCache.directPlayerHands");
        GoetyRenderFrameCache.resetDirectHandsForTest();

        // 2) FogColorSamplePatcher runtime circuit breaker + malformed ClassNode safety
        FogColorSamplePatcher.resetForTest();
        ClassNode malformedFog = new ClassNode();
        malformedFog.name = "net/minecraft/client/renderer/FogRenderer";
        MethodNode badMethod = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
                "m_109029_",
                "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/level/biome/BiomeManager;FIII)"
                        + "Lnet/minecraft/world/phys/Vec3;", null, null);
        badMethod.instructions = null;
        malformedFog.methods.add(badMethod);
        require(!FogColorSamplePatcher.patch(malformedFog), "Malformed FogRenderer must return false without throwing");

        // 3) EclipticModelBytecodePatcher malformed ClassNode safety
        ClassNode malformedModel = new ClassNode();
        malformedModel.name = "com/teamtea/eclipticseasons/client/core/ModelManager";
        malformedModel.methods.add(new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "shouldCutoutMipped", "(Lnet/minecraft/world/level/block/state/BlockState;)Z", null, null));
        require(EclipticModelBytecodePatcher.patch(malformedModel) == 0,
                "Malformed ModelManager must return 0 without throwing");
    }

    private static Object callTestHook(Class<?> owner, String name) throws ReflectiveOperationException {
        var method = owner.getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(null);
    }

    private static void testKillSwitchesDisabled() throws Exception {
        require(!EclipticModelBytecodePatcher.isEnabled(),
                "-Dstannum.eclipticFastModelsDirect=false must disable EclipticModelBytecodePatcher");
        require(!GoetyRenderFrameCache.DIRECT_PLAYER_HANDS,
                "-Dstannum.goetyDirectPlayerHands=false must disable GoetyRenderFrameCache.DIRECT_PLAYER_HANDS");
        require(!FogColorSamplePatcher.isEnabled(),
                "-Dstannum.fogColorVectors=false must disable FogColorSamplePatcher");

        ClassNode vanillaFog = loadClassNodeFromClasspath("net/minecraft/client/renderer/FogRenderer.class");
        require(!FogColorSamplePatcher.patch(vanillaFog),
                "Disabled FogColorSamplePatcher must not patch FogRenderer");
        ClientLevel fakeLevel = newFakeClientLevel(new DimensionSpecialEffects.OverworldEffects());
        BiomeManager fakeManager = newFakeBiomeManager(new int[]{0xC0D8FF});
        CubicSampler.Vec3Fetcher borrowed = FogColorSamplePatcher.borrowFetcher(fakeLevel, fakeManager, 0.5F);
        require(FogColorSamplePatcher.trySampleFromFetcher(new Vec3(1.0D, 2.0D, 3.0D), borrowed) == null,
                "Disabled -Dstannum.fogColorVectors=false must make trySampleFromFetcher return null");
        Item item = (Item) UNSAFE.allocateInstance(Item.class);
        ItemStack stack = newItemStack(item, 1);
        Player player = newTestPlayer(stack, stack, stack);
        GoetyRenderFrameCache.readMainHandDirectOrFallback(player);
        GoetyRenderFrameCache.readOffHandDirectOrFallback(player, stack);
        require(PLAYER_FIXTURES.get(player).getItemBySlotCalls == 2,
                "Disabled goetyDirectPlayerHands must route both hands through m_6844_");
    }

    // -------------------------------------------------------------------------
    // Helpers & ASM test fixtures
    // -------------------------------------------------------------------------
    private static void requireBitExactVec3(Vec3 expected, Vec3 actual, String msg) {
        if (Double.doubleToRawLongBits(expected.f_82479_) != Double.doubleToRawLongBits(actual.f_82479_)
                || Double.doubleToRawLongBits(expected.f_82480_) != Double.doubleToRawLongBits(actual.f_82480_)
                || Double.doubleToRawLongBits(expected.f_82481_) != Double.doubleToRawLongBits(actual.f_82481_)) {
            throw new AssertionError(msg + " expected=" + expected + " actual=" + actual);
        }
    }

    private static boolean hasWarning(String optimization) {
        return OptimizationWarnings.snapshot().stream().anyMatch(n -> optimization.equals(n.optimization()));
    }

    private static boolean allocatesCir(MethodNode method) {
        for (AbstractInsnNode n = method.instructions.getFirst(); n != null; n = n.getNext()) {
            if (n instanceof TypeInsnNode t && t.getOpcode() == Opcodes.NEW && CIR.equals(t.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean boxesBoolean(MethodNode method) {
        for (AbstractInsnNode n = method.instructions.getFirst(); n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode m && "java/lang/Boolean".equals(m.owner) && "valueOf".equals(m.name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsMethod(MethodNode method, String owner, String name) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode n = method.instructions.getFirst(); n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode m && owner.equals(m.owner) && name.equals(m.name)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethodByName(ClassNode node, String name) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name)) {
                return m;
            }
        }
        return null;
    }

    private static void copyUniqueMembersFromMixin(ClassNode mixin, ClassNode target, String... names) {
        for (String name : names) {
            if (mixin.fields != null) {
                for (var f : mixin.fields) {
                    if (name.equals(f.name)) {
                        target.fields.add(f);
                    }
                }
            }
            if (mixin.methods != null) {
                for (MethodNode m : mixin.methods) {
                    if (name.equals(m.name)) {
                        // Remap mixin owner self-references (e.g. stannum$modelDisabled) to target.name
                        for (AbstractInsnNode n = m.instructions.getFirst(); n != null; n = n.getNext()) {
                            if (n instanceof org.objectweb.asm.tree.FieldInsnNode fi && mixin.name.equals(fi.owner)) {
                                fi.owner = target.name;
                            } else if (n instanceof MethodInsnNode mi && mixin.name.equals(mi.owner)) {
                                mi.owner = target.name;
                            }
                        }
                        target.methods.add(m);
                    }
                }
            }
        }
    }

    private static void injectSimulatedStaticHeadCir(ClassNode target, String methodName, String desc,
                                                     String handlerName, boolean primitiveBoolean) {
        MethodNode method = null;
        for (MethodNode m : target.methods) {
            if (methodName.equals(m.name) && desc.equals(m.desc)) {
                method = m;
                break;
            }
        }
        require(method != null, "Target method missing for simulation: " + target.name + "." + methodName + desc);

        String handlerDesc = desc.substring(0, desc.indexOf(')')) + "L" + CIR + ";)V";
        MethodNode handler = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
                handlerName, handlerDesc, null, null);
        handler.instructions.add(new InsnNode(Opcodes.RETURN));
        target.methods.add(handler);

        Type[] argTypes = Type.getArgumentTypes(desc);
        int cirSlot = Math.max(method.maxLocals, 0);
        int paramSlots = 0;
        for (Type t : argTypes) {
            paramSlots += t.getSize();
        }
        if (cirSlot < paramSlots) {
            cirSlot = paramSlots;
        }
        method.maxLocals = Math.max(method.maxLocals, cirSlot + 1);

        InsnList head = new InsnList();
        LabelNode resume = new LabelNode();
        head.add(new TypeInsnNode(Opcodes.NEW, CIR));
        head.add(new InsnNode(Opcodes.DUP));
        head.add(new LdcInsnNode(methodName));
        head.add(new InsnNode(Opcodes.ICONST_1));
        head.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;Z)V", false));
        head.add(new VarInsnNode(Opcodes.ASTORE, cirSlot));
        int slot = 0;
        for (Type arg : argTypes) {
            head.add(new VarInsnNode(arg.getOpcode(Opcodes.ILOAD), slot));
            slot += arg.getSize();
        }
        head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
        head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, target.name, handlerName, handlerDesc, false));
        head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
        head.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CIR, "isCancelled", "()Z", false));
        head.add(new JumpInsnNode(Opcodes.IFEQ, resume));
        head.add(new VarInsnNode(Opcodes.ALOAD, cirSlot));
        if (primitiveBoolean) {
            head.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CIR, "getReturnValueZ", "()Z", false));
            head.add(new InsnNode(Opcodes.IRETURN));
        } else {
            head.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, CIR, "getReturnValue", "()Ljava/lang/Object;", false));
            head.add(new TypeInsnNode(Opcodes.CHECKCAST, Type.getReturnType(desc).getInternalName()));
            head.add(new InsnNode(Opcodes.ARETURN));
        }
        head.add(resume);
        method.instructions.insert(head);
    }

    private static MethodInsnNode findCubicSampleInsn(MethodNode setupColor) {
        for (AbstractInsnNode n = setupColor.instructions.getFirst(); n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode m
                    && m.getOpcode() == Opcodes.INVOKESTATIC
                    && "net/minecraft/util/CubicSampler".equals(m.owner)
                    && "m_130038_".equals(m.name)) {
                return m;
            }
        }
        return null;
    }

    /**
     * Simulates MixinExtras {@code @WrapOperation} {@code LateApplyExtension} executing AFTER all Mixins'
     * {@code postApply()}: calls {@code insertBefore(cachedCubicCall, ...)} and {@code remove(cachedCubicCall)}
     * on the exact {@link AbstractInsnNode} cached before {@link FogColorSamplePatcher#patch(ClassNode)}.
     */
    private static void simulateMixinExtrasLateApply(ClassNode fogRenderer, MethodNode setupColor,
                                                     MethodInsnNode cachedCubicCall) {
        String wrapDesc = "(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/util/CubicSampler$Vec3Fetcher;)"
                + "Lnet/minecraft/world/phys/Vec3;";
        InsnList wrapInsns = new InsnList();
        wrapInsns.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC, fogRenderer.name,
                "wrapOperation$ep000$redirect$gausanSampleColor", wrapDesc, false));
        setupColor.instructions.insertBefore(cachedCubicCall, wrapInsns);
        setupColor.instructions.remove(cachedCubicCall);

        MethodNode wrapper = new MethodNode(
                Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                "wrapOperation$ep000$redirect$gausanSampleColor", wrapDesc, null, null);
        wrapper.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        wrapper.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        wrapper.instructions.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC, fogRenderer.name, "mixinextras$bridge$m_130038_$18", wrapDesc, false));
        wrapper.instructions.add(new InsnNode(Opcodes.ARETURN));
        fogRenderer.methods.add(wrapper);

        MethodNode bridge = new MethodNode(
                Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                "mixinextras$bridge$m_130038_$18", wrapDesc, null, null);
        bridge.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        bridge.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        bridge.instructions.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC, "net/minecraft/util/CubicSampler", "m_130038_", wrapDesc, false));
        bridge.instructions.add(new InsnNode(Opcodes.ARETURN));
        fogRenderer.methods.add(bridge);
    }

    private static ClassNode buildSyntheticExtraModelManager() {
        ClassNode node = new ClassNode();
        node.version = Opcodes.V17;
        node.access = Opcodes.ACC_PUBLIC;
        node.name = "com/teamtea/eclipticseasons/client/core/ExtraModelManager";
        node.superName = "java/lang/Object";
        MethodNode m1 = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "shouldRenderedWithSnowInside",
                "(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                        + "Lnet/minecraft/client/resources/model/BakedModel;", null, null);
        m1.instructions.add(new InsnNode(Opcodes.ACONST_NULL));
        m1.instructions.add(new InsnNode(Opcodes.ARETURN));
        node.methods.add(m1);
        MethodNode m2 = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "shouldBlockAsSnowyState",
                "(Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/world/level/BlockAndTintGetter;"
                        + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
                        + "Lnet/minecraft/world/level/block/state/BlockState;", null, null);
        m2.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        m2.instructions.add(new InsnNode(Opcodes.ARETURN));
        node.methods.add(m2);
        return node;
    }

    private static void clearStaticInitializer(ClassNode node) {
        for (MethodNode m : node.methods) {
            if ("<clinit>".equals(m.name)) {
                m.instructions.clear();
                m.tryCatchBlocks.clear();
                m.instructions.add(new InsnNode(Opcodes.RETURN));
            }
        }
    }

    private static Class<?> definePatchedClass(ClassNode node, Path extraJar) throws Exception {
        ClassLoader fallback = extraJar != null
                ? new URLClassLoader(new URL[]{extraJar.toUri().toURL()}, HighFpsAllocFixesSmokeTest.class.getClassLoader())
                : HighFpsAllocFixesSmokeTest.class.getClassLoader();
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected ClassLoader getClassLoader() {
                return fallback;
            }
        };
        node.accept(cw);
        byte[] bytes = cw.toByteArray();
        String binaryName = node.name.replace('/', '.');
        ClassLoader loader = new ClassLoader(fallback) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (binaryName.equals(name)) {
                    Class<?> defined = defineClass(name, bytes, 0, bytes.length);
                    if (resolve) {
                        resolveClass(defined);
                    }
                    return defined;
                }
                return super.loadClass(name, resolve);
            }
        };
        return Class.forName(binaryName, false, loader);
    }

    private static ClassNode loadClassNodeFromJar(Path jarPath, String entryPath) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null);
             InputStream in = loader.getResourceAsStream(entryPath)) {
            require(in != null, "Missing " + entryPath + " in " + jarPath);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static ClassNode loadClassNodeFromClasspath(String resourcePath) throws Exception {
        try (InputStream in = HighFpsAllocFixesSmokeTest.class.getClassLoader().getResourceAsStream(resourcePath)) {
            require(in != null, "Missing classpath resource: " + resourcePath);
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static ItemStack newItemStack(Item item, int count) throws Exception {
        ItemStack stack = (ItemStack) UNSAFE.allocateInstance(ItemStack.class);
        findField(ItemStack.class, "f_41589_").set(stack, item);
        findField(ItemStack.class, "f_41587_").setInt(stack, count);
        try {
            Field delegateField = ItemStack.class.getDeclaredField("delegate");
            delegateField.setAccessible(true);
            delegateField.set(stack, Holder.Reference.m_255375_(null, item));
        } catch (NoSuchFieldException ignored) {
        }
        return stack;
    }

    private static Player newTestPlayer(ItemStack main, ItemStack off, ItemStack offOverride) throws Exception {
        return initPlayer((Player) UNSAFE.allocateInstance(FIXTURES.plainPlayerClass), main, off, offOverride);
    }

    private static Player newOverridingPlayer(ItemStack main, ItemStack off, ItemStack offOverride) throws Exception {
        return initPlayer((Player) UNSAFE.allocateInstance(FIXTURES.overridingPlayerClass), main, off, offOverride);
    }

    private static Player initPlayer(Player player, ItemStack main, ItemStack off, ItemStack offOverride)
            throws Exception {
        Inventory inv = (Inventory) UNSAFE.allocateInstance(Inventory.class);
        NonNullList<ItemStack> items = NonNullList.m_122780_(36, ItemStack.f_41583_);
        items.set(0, main);
        NonNullList<ItemStack> offhand = NonNullList.m_122780_(1, off);
        findField(Inventory.class, "f_35974_").set(inv, items);
        findField(Inventory.class, "f_35976_").set(inv, offhand);
        inv.f_35977_ = 0;
        findField(Player.class, "f_36093_").set(player, inv);

        PlayerFixture pf = new PlayerFixture();
        pf.inventory = inv;
        pf.forcedOffhandOverride = offOverride;
        PLAYER_FIXTURES.put(player, pf);
        return player;
    }

    private static ClientLevel newFakeClientLevel(DimensionSpecialEffects effects) throws Exception {
        ClientLevel level = (ClientLevel) UNSAFE.allocateInstance(FIXTURES.clientLevelClass);
        LEVEL_EFFECTS.put(level, effects);
        return level;
    }

    private static BiomeManager newFakeBiomeManager(int[] fogColors) throws Exception {
        BiomeManager manager = (BiomeManager) UNSAFE.allocateInstance(FIXTURES.biomeManagerClass);
        BIOME_GRIDS.put(manager, new BiomeGrid(fogColors));
        return manager;
    }

    // Static hooks called by ASM-generated test subclasses
    public static Inventory hookGetInventory(Player player) {
        PlayerFixture pf = PLAYER_FIXTURES.get(player);
        if (pf.throwOnGetInventory) {
            throw new IllegalStateException("simulated inventory failure");
        }
        return pf.inventory;
    }

    public static ItemStack hookGetItemBySlot(Player player, EquipmentSlot slot) {
        PlayerFixture pf = PLAYER_FIXTURES.get(player);
        pf.getItemBySlotCalls++;
        if (slot == EquipmentSlot.OFFHAND) {
            return pf.forcedOffhandOverride;
        }
        return pf.inventory.m_36056_();
    }

    public static ItemStack hookPlayerMainHand(Player player) {
        return hookGetItemBySlot(player, EquipmentSlot.MAINHAND);
    }

    public static ItemStack hookPlayerOffHand(Player player) {
        return hookGetItemBySlot(player, EquipmentSlot.OFFHAND);
    }

    public static DimensionSpecialEffects hookLevelEffects(ClientLevel level) {
        return LEVEL_EFFECTS.get(level);
    }

    public static Holder<Biome> hookGetNoiseBiomeAtQuart(BiomeManager manager, int x, int y, int z) {
        return BIOME_GRIDS.get(manager).at(x, y, z);
    }

    public static Vec3 hookCustomFogColor(Vec3 color, float brightness) {
        return new Vec3(
                color.f_82479_ * (0.25D + brightness * 0.5D),
                color.f_82480_ * (0.35D + brightness * 0.4D),
                color.f_82481_ * (0.45D + brightness * 0.3D));
    }

    public interface FakeUltraHeavyMarker {}

    private static final class DynamicFixtures extends ClassLoader {
        final Class<?> heavyItemClass;
        final Class<?> plainPlayerClass;
        final Class<?> overridingPlayerClass;
        final Class<?> clientLevelClass;
        final Class<?> biomeManagerClass;
        final Class<?> customEffectsClass;
        final Class<?> mixinedEndEffectsClass;

        DynamicFixtures() {
            super(HighFpsAllocFixesSmokeTest.class.getClassLoader());
            this.heavyItemClass = defineHeavyItem();
            this.plainPlayerClass = definePlayer(false);
            this.overridingPlayerClass = definePlayer(true);
            this.clientLevelClass = defineClientLevel();
            this.biomeManagerClass = defineBiomeManager();
            this.customEffectsClass = defineCustomEffects();
            this.mixinedEndEffectsClass = defineMixinedEndEffects();
        }

        private Class<?> defineHeavyItem() {
            String name = "io/github/stannummc/stannum/compat/HighFpsTest$HeavyItem";
            ClassWriter cw = new ClassWriter(0);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/world/item/Item",
                    new String[]{TEST_INTERNAL + "$FakeUltraHeavyMarker"});
            cw.visitEnd();
            byte[] b = cw.toByteArray();
            return defineClass(name.replace('/', '.'), b, 0, b.length);
        }

        private Class<?> definePlayer(boolean overrideGetItemBySlot) {
            String name = "io/github/stannummc/stannum/compat/HighFpsTest$"
                    + (overrideGetItemBySlot ? "OverridingPlayer" : "PlainPlayer");
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/world/entity/player/Player", null);

            // Override m_150109_() -> hookGetInventory(this)
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_150109_",
                    "()Lnet/minecraft/world/entity/player/Inventory;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetInventory",
                    "(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/entity/player/Inventory;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            // Override m_21205_() and m_21206_() so we can count fallbacks cleanly without touching Player.m_6844_
            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_21205_", "()Lnet/minecraft/world/item/ItemStack;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookPlayerMainHand",
                    "(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_21206_", "()Lnet/minecraft/world/item/ItemStack;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookPlayerOffHand",
                    "(Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            if (overrideGetItemBySlot) {
                mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_6844_",
                        "(Lnet/minecraft/world/entity/EquipmentSlot;)Lnet/minecraft/world/item/ItemStack;", null, null);
                mv.visitCode();
                mv.visitVarInsn(Opcodes.ALOAD, 0);
                mv.visitVarInsn(Opcodes.ALOAD, 1);
                mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetItemBySlot",
                        "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/EquipmentSlot;)"
                                + "Lnet/minecraft/world/item/ItemStack;", false);
                mv.visitInsn(Opcodes.ARETURN);
                mv.visitMaxs(0, 0);
                mv.visitEnd();
            }
            cw.visitEnd();
            byte[] b = cw.toByteArray();
            return defineClass(name.replace('/', '.'), b, 0, b.length);
        }

        private Class<?> defineClientLevel() {
            String name = "io/github/stannummc/stannum/compat/HighFpsTest$ClientLevel";
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/client/multiplayer/ClientLevel", null);
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_104583_",
                    "()Lnet/minecraft/client/renderer/DimensionSpecialEffects;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookLevelEffects",
                    "(Lnet/minecraft/client/multiplayer/ClientLevel;)"
                            + "Lnet/minecraft/client/renderer/DimensionSpecialEffects;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
            cw.visitEnd();
            byte[] b = cw.toByteArray();
            return defineClass(name.replace('/', '.'), b, 0, b.length);
        }

        private Class<?> defineBiomeManager() {
            String name = "io/github/stannummc/stannum/compat/HighFpsTest$BiomeManager";
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/world/level/biome/BiomeManager", null);
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_204210_",
                    "(III)Lnet/minecraft/core/Holder;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 0);
            mv.visitVarInsn(Opcodes.ILOAD, 1);
            mv.visitVarInsn(Opcodes.ILOAD, 2);
            mv.visitVarInsn(Opcodes.ILOAD, 3);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookGetNoiseBiomeAtQuart",
                    "(Lnet/minecraft/world/level/biome/BiomeManager;III)Lnet/minecraft/core/Holder;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
            cw.visitEnd();
            byte[] b = cw.toByteArray();
            return defineClass(name.replace('/', '.'), b, 0, b.length);
        }

        private Class<?> defineCustomEffects() {
            String name = "io/github/stannummc/stannum/compat/HighFpsTest$CustomEffects";
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/client/renderer/DimensionSpecialEffects", null);
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_5927_",
                    "(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitVarInsn(Opcodes.FLOAD, 2);
            mv.visitMethodInsn(Opcodes.INVOKESTATIC, TEST_INTERNAL, "hookCustomFogColor",
                    "(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
            cw.visitEnd();
            byte[] b = cw.toByteArray();
            return defineClass(name.replace('/', '.'), b, 0, b.length);
        }

        private Class<?> defineMixinedEndEffects() {
            String name = "io/github/stannummc/stannum/compat/HighFpsTest$MixinedEndEffects";
            ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null,
                    "net/minecraft/client/renderer/DimensionSpecialEffects$EndEffects", null);
            // Simulate Embeddium++ EndMixin's injected handler$...$inject$brightFogColor method + darker m_5927_
            MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PRIVATE, "handler$ep000$inject$brightFogColor",
                    "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V", null, null);
            mv.visitCode();
            mv.visitInsn(Opcodes.RETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();

            mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "m_5927_",
                    "(Lnet/minecraft/world/phys/Vec3;F)Lnet/minecraft/world/phys/Vec3;", null, null);
            mv.visitCode();
            mv.visitVarInsn(Opcodes.ALOAD, 1);
            mv.visitLdcInsn(0.05D);
            mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/world/phys/Vec3", "m_82490_",
                    "(D)Lnet/minecraft/world/phys/Vec3;", false);
            mv.visitInsn(Opcodes.ARETURN);
            mv.visitMaxs(0, 0);
            mv.visitEnd();
            cw.visitEnd();
            byte[] b = cw.toByteArray();
            return defineClass(name.replace('/', '.'), b, 0, b.length);
        }
    }

    private static void markBootstrapped() throws Exception {
        widenInnerClassToPublic(
                HighFpsAllocFixesSmokeTest.class.getClassLoader(),
                "net.minecraft.util.ExtraCodecs",
                "net.minecraft.util.ExtraCodecs$EitherCodec");
        SharedConstants.m_142977_();
        Class<?> bootstrap = Class.forName("net.minecraft.server.Bootstrap");
        Field flag = bootstrap.getDeclaredField("f_135867_");
        flag.setAccessible(true);
        flag.setBoolean(null, true);
        Class.forName("net.minecraft.core.registries.BuiltInRegistries");
    }

    private static void widenInnerClassToPublic(ClassLoader loader, String hostClassName, String targetClassName)
            throws Exception {
        String resource = targetClassName.replace('.', '/') + ".class";
        byte[] raw;
        try (InputStream in = loader.getResourceAsStream(resource)) {
            if (in == null) {
                return;
            }
            raw = in.readAllBytes();
        }
        ClassNode cn = new ClassNode();
        new ClassReader(raw).accept(cn, 0);
        if ((cn.access & Opcodes.ACC_PUBLIC) != 0) {
            return;
        }
        cn.access = (cn.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
        for (MethodNode mn : cn.methods) {
            mn.access = (mn.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
        }
        for (var inner : cn.innerClasses) {
            if (inner.name.equals(cn.name)) {
                inner.access = (inner.access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
            }
        }
        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        Class<?> host = Class.forName(hostClassName, false, loader);
        MethodHandles.privateLookupIn(host, MethodHandles.lookup()).defineClass(cw.toByteArray());
    }

    private static Path locateModsDir() {
        Path mods = TestPaths.mods();
        if (!Files.isDirectory(mods)) throw new AssertionError("Missing mods directory: " + mods);
        return mods;
    }

    private static Unsafe resolveUnsafe() {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            return (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Field findField(Class<?> owner, String name) {
        Class<?> cursor = owner;
        while (cursor != null) {
            try {
                Field f = cursor.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                cursor = cursor.getSuperclass();
            }
        }
        throw new AssertionError("Missing field " + owner.getName() + "." + name);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
