package io.github.stannummc.stannum.mixin;

import io.github.stannummc.stannum.TestPaths;
import com.github.L_Ender.lionfishapi.client.event.EventGetFluidRenderType;
import io.github.stannummc.stannum.compat.BiomeColorCacheBytecodePatcher;
import io.github.stannummc.stannum.compat.CullLessLeavesBytecodePatcher;
import io.github.stannummc.stannum.compat.FluidRenderTypeEventBytecodePatcher;
import io.github.stannummc.stannum.compat.FluidRenderTypeEventGuard;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.UniformBiomeSliceAccess;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticColorBytecodePatcher;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import io.github.stannummc.stannum.compat.embeddium.WorldSliceLeafLineAccess;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import me.jellysquid.mods.sodium.client.world.WorldSlice;
import me.jellysquid.mods.sodium.client.world.biome.BiomeSlice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSpecialEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.ListenerList;
import net.minecraftforge.eventbus.api.BusBuilder;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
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

import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.objectweb.asm.Opcodes.*;

/**
 * Offline verification suite for 4.0-dev Chunk Render Task Executor zero-allocation optimizations:
 * <ol>
 *   <li>{@link BiomeColorCacheBytecodePatcher} ({@code BiomeColorCacheUniformMixin})</li>
 *   <li>{@link EclipticColorBytecodePatcher} ({@code EclipticSeasonsColorMixin} on 0.10.x &amp; 0.15.6)</li>
 *   <li>{@code WorldSliceLeafLineMixin} + {@link CullLessLeavesBytecodePatcher} ({@code CullLessLeavesSliceMixin})</li>
 *   <li>{@link FluidRenderTypeEventBytecodePatcher} + {@link FluidRenderTypeEventGuard} (Citadel &amp; LionfishAPI)</li>
 * </ol>
 */
public final class ChunkWorkerZeroAllocSmokeTest {
    private static final String CIR = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final UnsafeBridge UNSAFE = UnsafeBridge.resolve();

    public static void main(String[] args) throws Exception {
        widenForgeAtClass("net.minecraft.util.ExtraCodecs", "net.minecraft.util.ExtraCodecs$EitherCodec");
        net.minecraft.SharedConstants.m_142977_();
        new net.minecraft.resources.ResourceLocation("stannum_test", "chunk_zero_alloc");
        field(net.minecraft.server.Bootstrap.class, "f_135867_").setBoolean(null, true);
        Class.forName("net.minecraft.core.registries.BuiltInRegistries");

        testBiomeColorCacheZeroAllocPatchAndExecution();
        testEclipticSeasonsZeroAlloc010And0156();
        testWorldSliceLeafLineBitExactAndCullLessLeavesPatch();
        testFluidRenderTypeEventPatcherAndDynamicGuard();
        testFluidGuardMissingModIsolationAndKillSwitches();
        testErrorHandlingAndCircuitBreakers();
        System.out.println("PASS: BiomeColorCache zero-CIR/boxing, EclipticSeasons 0.10 & 0.15.6 zero-CIR/boxing, "
                + "WorldSliceLeafLine bit-exact + CullLessLeaves zero-CIR, Citadel/LionfishAPI dynamic FluidRenderType guard, "
                + "missing-mod isolation, kill-switches & circuit-breaker fault injection.");
    }

    // -------------------------------------------------------------------------
    // 1. BiomeColorCacheUniformMixin + BiomeColorCacheBytecodePatcher
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static void testBiomeColorCacheZeroAllocPatchAndExecution() throws Exception {
        ClassNode target = readClassResource("/me/jellysquid/mods/sodium/client/world/biome/BiomeColorCache.class");
        ClassNode mixin = readClassResource("/io/github/stannummc/stannum/mixin/embeddium/BiomeColorCacheUniformMixin.class");

        mergeMixinIntoTarget(target, mixin, Map.of("stannum$fastUniformColor", "handler$test$stannum$fastUniformColor"));
        MethodNode getColor = findMethod(target, "getColor", "(Lnet/minecraft/world/level/ColorResolver;III)I");
        check(getColor != null, "BiomeColorCache.getColor(ColorResolver,III)I missing");
        injectHeadPrimitiveCir(target, getColor, "handler$test$stannum$fastUniformColor");

        // Guard test: if tryFastUniformColor is missing, patcher must refuse cleanly without mutating bytecode.
        MethodNode tryFast = findMethod(target, "stannum$tryFastUniformColor", "(Lnet/minecraft/world/level/ColorResolver;)J");
        check(tryFast != null, "Expected stannum$tryFastUniformColor in merged BiomeColorCache");
        target.methods.remove(tryFast);
        check(!BiomeColorCacheBytecodePatcher.patch(target),
                "BiomeColorCacheBytecodePatcher must refuse when stannum$tryFastUniformColor is absent");
        target.methods.add(tryFast);

        check(BiomeColorCacheBytecodePatcher.patch(target),
                "BiomeColorCacheBytecodePatcher must patch BiomeColorCache.getColor");
        check(!BiomeColorCacheBytecodePatcher.patch(target),
                "BiomeColorCacheBytecodePatcher must be idempotent (2nd call returns false)");
        check(!containsNew(getColor, CIR), "Patched BiomeColorCache.getColor must not allocate CallbackInfoReturnable");
        check(!containsCall(getColor, "java/lang/Integer", "valueOf"),
                "Patched BiomeColorCache.getColor must not box Integer.valueOf");

        // Load and execute patched BiomeColorCache in a real JVM ClassLoader (exercises bytecode verifier!)
        Class<?> patchedClass = definePatchedClass(target);
        Object cache = UNSAFE.allocateInstance(patchedClass);

        Biome plainBiome = fakeBiome(BiomeSpecialEffects.GrassColorModifier.NONE);
        Biome swampBiome = fakeBiome(BiomeSpecialEffects.GrassColorModifier.SWAMP);
        Holder<Biome> plainHolder = Holder.m_205709_(plainBiome);
        Holder<Biome> swampHolder = Holder.m_205709_(swampBiome);
        Holder<Biome>[] holderRef = new Holder[]{plainHolder};
        BiomeSlice fakeSlice = createFakeUniformBiomeSlice(holderRef);

        field(patchedClass, "biomeData").set(cache, fakeSlice);
        field(patchedClass, "minX").setInt(cache, 16);
        field(patchedClass, "minZ").setInt(cache, 32);

        Method getColorMethod = patchedClass.getMethod("getColor", ColorResolver.class, int.class, int.class, int.class);
        ColorResolver origFoliage = BiomeColors.f_108790_;
        ColorResolver origGrass = BiomeColors.f_108789_;
        AtomicInteger resolverCalls = new AtomicInteger();
        int[] nextColor = {0x59AE30};
        ColorResolver countingFoliage = (b, x, z) -> {
            resolverCalls.incrementAndGet();
            return nextColor[0];
        };
        ColorResolver countingGrass = (b, x, z) -> {
            resolverCalls.incrementAndGet();
            return 0x79C05A;
        };

        setStaticField(BiomeColors.class, "f_108790_", countingFoliage);
        setStaticField(BiomeColors.class, "f_108789_", countingGrass);
        try {
            EclipticSeasonsCompat.setTestOverride(false, true, false, false, countingGrass, countingFoliage);

            // Test normal + all edge 32-bit int colors (0, -1 = 0xFFFFFFFF, Integer.MIN_VALUE) through unsigned long sentinel!
            int[] edgeColors = {0x59AE30, 0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE};
            long stamp = 10L;
            for (int expectedColor : edgeColors) {
                nextColor[0] = expectedColor;
                resolverCalls.set(0);
                field(patchedClass, "populateStamp").setLong(cache, stamp++);
                for (int i = 0; i < 8; i++) {
                    int actual = (Integer) getColorMethod.invoke(cache, countingFoliage, 16 + i, 64, 32 + i);
                    check(actual == expectedColor,
                            "Patched BiomeColorCache returned " + Integer.toHexString(actual)
                                    + " expected " + Integer.toHexString(expectedColor));
                }
                check(resolverCalls.get() == 1,
                        "Expected exactly 1 resolver invocation per populateStamp, got " + resolverCalls.get());
            }

            // Grass with GrassColorModifier.NONE hits fast path
            resolverCalls.set(0);
            int grassColor = (Integer) getColorMethod.invoke(cache, countingGrass, 20, 64, 36);
            check(grassColor == 0x79C05A && resolverCalls.get() == 1,
                    "Patched BiomeColorCache grass fast path failed");

            // Swamp grass must miss fast path and fall through to Embeddium's original body (which hits slices == null -> NPE)
            holderRef[0] = swampHolder;
            field(patchedClass, "populateStamp").setLong(cache, stamp++);
            boolean fellThrough = false;
            try {
                getColorMethod.invoke(cache, countingGrass, 20, 64, 36);
            } catch (java.lang.reflect.InvocationTargetException ite) {
                if (ite.getCause() instanceof NullPointerException) {
                    fellThrough = true;
                } else {
                    throw ite;
                }
            }
            check(fellThrough, "Swamp GrassColorModifier must miss fast path and fall through to Embeddium body");

            // Non-uniform biome slice must also fall through
            holderRef[0] = null;
            boolean nonUniformFellThrough = false;
            try {
                getColorMethod.invoke(cache, countingFoliage, 20, 64, 36);
            } catch (java.lang.reflect.InvocationTargetException ite) {
                if (ite.getCause() instanceof NullPointerException) {
                    nonUniformFellThrough = true;
                } else {
                    throw ite;
                }
            }
            check(nonUniformFellThrough, "Non-uniform BiomeSlice must fall through to Embeddium body");
        } finally {
            setStaticField(BiomeColors.class, "f_108790_", origFoliage);
            setStaticField(BiomeColors.class, "f_108789_", origGrass);
            EclipticSeasonsCompat.clearTestOverride();
        }
    }

    // -------------------------------------------------------------------------
    // 2. EclipticSeasonsColorMixin + EclipticColorBytecodePatcher (0.10.x & 0.15.6)
    // -------------------------------------------------------------------------

    private static void testEclipticSeasonsZeroAlloc010And0156() throws Exception {
        // Test 0.10.x from classpath
        verifyEclipticColorsHandlerPatch(
                readClassResource("/com/teamtea/eclipticseasons/client/color/season/BiomeColorsHandler.class"),
                false,
                null,
                "EclipticSeasons 0.10.x");

        // Test 0.15.6 real JAR if available in sliceC
        Path es0156 = Path.of(System.getProperty("stannum.sliceCDir",
                TestPaths.fixtures().resolve("sliceC").toString()))
                .resolve("Ecliptic-Seasons-1.20.1-forge-0.15.6-all.jar");
        if (Files.isRegularFile(es0156)) {
            try (URLClassLoader loader = new URLClassLoader(new URL[]{es0156.toUri().toURL()}, null)) {
                ClassNode handler015 = readClassFromLoader(loader,
                        "com/teamtea/eclipticseasons/client/color/season/BiomeColorsHandler.class");
                verifyEclipticColorsHandlerPatch(handler015, true, loader, "EclipticSeasons 0.15.6");
            }
        }
    }

    private static void verifyEclipticColorsHandlerPatch(ClassNode target, boolean hasFixColor,
                                                         ClassLoader extraEclipticLoader, String label) throws Exception {
        ClassNode mixin = readClassResource("/io/github/stannummc/stannum/mixin/eclipticseasons/EclipticSeasonsColorMixin.class");
        Map<String, String> renames = Map.of(
                "stannum$fastSpruceColor", "handler$test$stannum$fastSpruceColor",
                "stannum$fastBirchColor", "handler$test$stannum$fastBirchColor",
                "stannum$fastMangroveColor", "handler$test$stannum$fastMangroveColor",
                "stannum$fastLeavesColor", "handler$test$stannum$fastLeavesColor",
                "stannum$fastFixBirchColor", "handler$test$stannum$fastFixBirchColor",
                "stannum$fastGrassResolver", "handler$test$stannum$fastGrassResolver",
                "stannum$fastFoliageResolver", "handler$test$stannum$fastFoliageResolver"
        );
        mergeMixinIntoTarget(target, mixin, renames);

        String leafDesc = "(Lnet/minecraft/world/level/block/state/BlockState;"
                + "Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;I)I";
        String getLeavesDesc = "(I[Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                + "Lnet/minecraft/core/BlockPos;)I";
        String fixColorDesc = "([Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
                + "Lnet/minecraft/core/BlockPos;Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;I)I";
        String resolverDesc = "(Lnet/minecraft/world/level/biome/Biome;DD)I";

        injectHeadPrimitiveCir(target, findMethod(target, "getSpruceColor", leafDesc),
                "handler$test$stannum$fastSpruceColor");
        injectHeadPrimitiveCir(target, findMethod(target, "getBirchColor", leafDesc),
                "handler$test$stannum$fastBirchColor");
        injectHeadPrimitiveCir(target, findMethod(target, "getMangroveColor", leafDesc),
                "handler$test$stannum$fastMangroveColor");
        injectHeadPrimitiveCir(target, findMethod(target, "getLeavesColor", getLeavesDesc),
                "handler$test$stannum$fastLeavesColor");
        injectHeadPrimitiveCir(target, findMethod(target, "lambda$static$0", resolverDesc),
                "handler$test$stannum$fastGrassResolver");
        injectHeadPrimitiveCir(target, findMethod(target, "lambda$static$1", resolverDesc),
                "handler$test$stannum$fastFoliageResolver");
        if (hasFixColor) {
            injectHeadPrimitiveCir(target, findMethod(target, "fixColor", fixColorDesc),
                    "handler$test$stannum$fastFixBirchColor");
        }

        int expectedCount = hasFixColor ? 7 : 6;
        int patched = EclipticColorBytecodePatcher.patch(target);
        check(patched == expectedCount,
                label + ": expected " + expectedCount + " patched methods, got " + patched);
        check(EclipticColorBytecodePatcher.patch(target) == 0,
                label + ": 2nd patch pass must return 0 (idempotent)");

        String[] checkedMethods = hasFixColor
                ? new String[]{"getSpruceColor", "getBirchColor", "getMangroveColor",
                "getLeavesColor", "fixColor", "lambda$static$0", "lambda$static$1"}
                : new String[]{"getSpruceColor", "getBirchColor", "getMangroveColor",
                "getLeavesColor", "lambda$static$0", "lambda$static$1"};
        for (String name : checkedMethods) {
            MethodNode m = target.methods.stream().filter(mn -> mn.name.equals(name)).findFirst().orElseThrow();
            check(!containsNew(m, CIR), label + "." + name + " still allocates CallbackInfoReturnable");
            check(!containsCall(m, "java/lang/Integer", "valueOf"),
                    label + "." + name + " still boxes Integer.valueOf");
        }

        // Load patched class into real JVM (verifies stack maps / 2-slot double loads!) and execute fast paths.
        Class<?> patchedClass = definePatchedClass(target, extraEclipticLoader);
        Method getSpruce = patchedClass.getMethod("getSpruceColor",
                BlockState.class, net.minecraft.world.level.BlockAndTintGetter.class, BlockPos.class, int.class);
        Method getBirch = patchedClass.getMethod("getBirchColor",
                BlockState.class, net.minecraft.world.level.BlockAndTintGetter.class, BlockPos.class, int.class);
        Method getMangrove = patchedClass.getMethod("getMangroveColor",
                BlockState.class, net.minecraft.world.level.BlockAndTintGetter.class, BlockPos.class, int.class);
        Method getLeaves = patchedClass.getMethod("getLeavesColor",
                int.class, com.teamtea.eclipticseasons.api.constant.solar.color.leaves.LeaveColor[].class, BlockPos.class);
        Method grassLambda = patchedClass.getDeclaredMethod("lambda$static$0", Biome.class, double.class, double.class);
        Method foliageLambda = patchedClass.getDeclaredMethod("lambda$static$1", Biome.class, double.class, double.class);
        grassLambda.setAccessible(true);
        foliageLambda.setAccessible(true);

        Biome biome = fakeColoredBiome(0x123456, 0x654321);
        try {
            // Seasonal colors disabled: zero-alloc direct bypass must execute for all methods!
            EclipticSeasonsCompat.setTestOverride(false, true, false, true, false, false, null, null);
            check((Integer) getSpruce.invoke(null, null, null, BlockPos.f_121853_, 0) == FoliageColor.m_46106_(),
                    label + ": getSpruceColor fast return mismatch");
            check((Integer) getBirch.invoke(null, null, null, BlockPos.f_121853_, 0) == FoliageColor.m_46112_(),
                    label + ": getBirchColor fast return mismatch");
            check((Integer) getMangrove.invoke(null, null, null, BlockPos.f_121853_, 0) == FoliageColor.m_220346_(),
                    label + ": getMangroveColor fast return mismatch");
            check((Integer) getLeaves.invoke(null, 0x48B518, null, BlockPos.f_121853_) == 0x48B518,
                    label + ": getLeavesColor fast return mismatch");
            check((Integer) grassLambda.invoke(null, biome, 12.5D, -34.25D) == 0x123456,
                    label + ": lambda$static$0 grass fast return mismatch");
            check((Integer) foliageLambda.invoke(null, biome, 12.5D, -34.25D) == 0x654321,
                    label + ": lambda$static$1 foliage fast return mismatch");

            // 0.15.x extend=false while seasonalGrass=true: leaves still bypass!
            EclipticSeasonsCompat.setTestOverride(false, true, true, false, false, false, null, null);
            check((Integer) getLeaves.invoke(null, 0x33AA44, null, BlockPos.f_121853_) == 0x33AA44,
                    label + ": getLeavesColor must bypass when seasonalColorChangeExtend=false");

            // fixColor on 0.15.6: verify HSB equivalence without CallbackInfoReturnable!
            if (hasFixColor) {
                Method fixColor = patchedClass.getDeclaredMethod("fixColor",
                        com.teamtea.eclipticseasons.api.constant.solar.color.leaves.LeaveColor[].class,
                        BlockPos.class,
                        com.teamtea.eclipticseasons.api.constant.solar.SolarTerm.class,
                        int.class);
                fixColor.setAccessible(true);
                BlockPos samplePos = new BlockPos(37, 94, -51);
                var birchColors = com.teamtea.eclipticseasons.api.constant.solar.color.leaves.BirchLeavesColor.collectValues();
                var autumn = com.teamtea.eclipticseasons.api.constant.solar.SolarTerm.AUTUMNAL_EQUINOX;
                var spring = com.teamtea.eclipticseasons.api.constant.solar.SolarTerm.SPRING_EQUINOX;
                float sx = (float) ((Math.sin((float) samplePos.m_123341_() / 16.0F) + 1.0D) / 2.0D);
                float sy = (float) ((Math.sin((float) samplePos.m_123342_() / 128.0F) + 1.0D) / 2.0D);
                float sz = (float) ((Math.sin((float) samplePos.m_123343_() / 32.0F) + 1.0D) / 2.0D);
                int expectedRgb = Color.getHSBColor(0.025F + ((sx + sy + sz) / 3.0F) * 0.14F, 1.0F, 1.0F).getRGB();
                check((Integer) fixColor.invoke(null, birchColors, samplePos, autumn, 0x80A755) == expectedRgb,
                        label + ": patched fixColor autumn HSB mismatch");
                check((Integer) fixColor.invoke(null, birchColors, samplePos, spring, 0x80A755) == 0x80A755,
                        label + ": patched fixColor spring mismatch");
            }
        } finally {
            EclipticSeasonsCompat.clearTestOverride();
        }
    }

    // -------------------------------------------------------------------------
    // 3. WorldSliceLeafLineMixin + CullLessLeavesBytecodePatcher
    // -------------------------------------------------------------------------

    private static void testWorldSliceLeafLineBitExactAndCullLessLeavesPatch() throws Exception {
        // 3a. Merge WorldSliceLeafLineMixin into real Embeddium WorldSlice and verify bit-exact parity!
        ClassNode sliceNode = readClassResource("/me/jellysquid/mods/sodium/client/world/WorldSlice.class");
        ClassNode leafMixin = readClassResource("/io/github/stannummc/stannum/mixin/embeddium/WorldSliceLeafLineMixin.class");
        mergeMixinIntoTarget(sliceNode, leafMixin, Map.of());
        sliceNode.interfaces.removeIf(itf -> itf.startsWith("net/fabricmc/"));
        if (!sliceNode.interfaces.contains("io/github/stannummc/stannum/compat/embeddium/WorldSliceLeafLineAccess")) {
            sliceNode.interfaces.add("io/github/stannummc/stannum/compat/embeddium/WorldSliceLeafLineAccess");
        }
        Class<?> patchedSliceClass = definePatchedClass(sliceNode);
        Object slice = UNSAFE.allocateInstance(patchedSliceClass);

        BlockState airState = Blocks.f_50016_.m_49966_();
        BlockState leafState = fakeBlockState((Block) UNSAFE.allocateInstance(LeavesBlock.class), false);
        BlockState stoneState = fakeBlockState((Block) UNSAFE.allocateInstance(Block.class), false);

        BlockState[][] blockArrays = new BlockState[27][4096];
        Random rng = new Random(20261130L);
        for (int s = 0; s < 27; s++) {
            for (int i = 0; i < 4096; i++) {
                int r = rng.nextInt(10);
                // High leaf density (~70%) so both short and deep leaf lines hit & miss across boundaries!
                blockArrays[s][i] = r < 7 ? leafState : (r < 9 ? airState : stoneState);
            }
        }
        int originX = -32;
        int originY = 48;
        int originZ = 160;
        field(patchedSliceClass, "blockArrays").set(slice, blockArrays);
        field(patchedSliceClass, "originX").setInt(slice, originX);
        field(patchedSliceClass, "originY").setInt(slice, originY);
        field(patchedSliceClass, "originZ").setInt(slice, originZ);

        Method getBlockState = patchedSliceClass.getMethod("getBlockState", int.class, int.class, int.class);
        WorldSliceLeafLineAccess fastSlice = (WorldSliceLeafLineAccess) slice;

        int[] depths = {0, 1, 2, 3, 4, 8, 20, 50};
        // Exhaustively test interior, section boundaries (15/16/31/32), and world-slice outer boundaries (0/1/46/47)
        int[] sampleOffsets = {0, 1, 2, 14, 15, 16, 17, 30, 31, 32, 33, 45, 46, 47};
        int checkedCases = 0;
        int trueCount = 0;
        for (int lx : sampleOffsets) {
            for (int ly : new int[]{0, 1, 15, 16, 31, 32, 46, 47}) {
                for (int lz : new int[]{0, 1, 15, 16, 31, 32, 46, 47}) {
                    int wx = originX + lx;
                    int wy = originY + ly;
                    int wz = originZ + lz;
                    for (Direction dir : Direction.values()) {
                        int dx = dir.m_122429_();
                        int dy = dir.m_122430_();
                        int dz = dir.m_122431_();
                        for (int depth : depths) {
                            boolean expected = true;
                            for (int step = 1; step <= depth; step++) {
                                BlockState st = (BlockState) getBlockState.invoke(
                                        slice, wx + dx * step, wy + dy * step, wz + dz * step);
                                if (st == null || !(st.m_60734_() instanceof LeavesBlock)) {
                                    expected = false;
                                    break;
                                }
                            }
                            boolean actual = fastSlice.stannum$areLeavesAlongLine(wx, wy, wz, dx, dy, dz, depth);
                            check(actual == expected,
                                    "WorldSliceLeafLine mismatch at (" + lx + "," + ly + "," + lz
                                            + ") dir=" + dir + " depth=" + depth
                                            + ": expected=" + expected + " actual=" + actual);
                            if (actual) {
                                trueCount++;
                            }
                            checkedCases++;
                        }
                    }
                }
            }
        }
        check(checkedCases > 30_000 && trueCount > 1_000,
                "Expected broad leaf-line coverage, checked=" + checkedCases + " trueCount=" + trueCount);

        // 3b. Patch real CullLessLeaves.shouldCullSide via CullLessLeavesBytecodePatcher & verify 0 CIR!
        ClassNode cullNode = readClassResource("/dev/isxander/culllessleaves/CullLessLeaves.class");
        ClassNode cullMixin = readClassResource("/io/github/stannummc/stannum/mixin/culllessleaves/CullLessLeavesSliceMixin.class");
        mergeMixinIntoTarget(cullNode, cullMixin,
                Map.of("stannum$sampleLeafLine", "handler$test$stannum$sampleLeafLine"));
        String shouldCullDesc =
                "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z";
        MethodNode shouldCull = findMethod(cullNode, "shouldCullSide", shouldCullDesc);
        check(shouldCull != null, "CullLessLeaves.shouldCullSide missing");
        injectHeadPrimitiveCir(cullNode, shouldCull, "handler$test$stannum$sampleLeafLine");

        check(CullLessLeavesBytecodePatcher.patch(cullNode),
                "CullLessLeavesBytecodePatcher must patch CullLessLeaves.shouldCullSide");
        check(!CullLessLeavesBytecodePatcher.patch(cullNode),
                "CullLessLeavesBytecodePatcher must be idempotent");
        check(!containsNew(shouldCull, CIR),
                "Patched CullLessLeaves.shouldCullSide must not allocate CallbackInfoReturnable");

        // Load patched CullLessLeaves into JVM to verify bytecode validity (0 VerifyErrors)
        Class<?> patchedCull = definePatchedClass(cullNode);
        Method tryFast = patchedCull.getDeclaredMethod("stannum$tryFastShouldCullSide",
                BlockGetter.class, BlockPos.class, Direction.class);
        tryFast.setAccessible(true);
        // With null origin or non-WorldSlice BlockGetter, must return -1 (fallback) without throwing!
        check((Integer) tryFast.invoke(null, null, BlockPos.f_121853_, Direction.NORTH) == -1,
                "Non-WorldSlice BlockGetter must return -1 fallback");
        check((Integer) tryFast.invoke(null, slice, null, Direction.NORTH) == -1,
                "Null BlockPos must return -1 fallback");
    }

    // -------------------------------------------------------------------------
    // 4. Citadel + LionfishAPI FluidRenderTypeEventBytecodePatcher & Guard
    // -------------------------------------------------------------------------

    private static void testFluidRenderTypeEventPatcherAndDynamicGuard() throws Exception {
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(ChunkWorkerZeroAllocSmokeTest.class.getClassLoader());
        check(FluidRenderTypeEventBytecodePatcher.isCitadelCompatible(probe),
                "Citadel FluidRenderType contract must match real citadel-2.6.1 JAR");
        check(FluidRenderTypeEventBytecodePatcher.isLionfishCompatible(probe),
                "LionfishAPI FluidRenderType contract must match real lionfishapi-2.4-Fix JAR");

        // Verify AlexsMobs ClientEvents.onGetFluidRenderType bytecode check matches real alexsmobs-1.22.9 JAR!
        Class<?> holderClass = Class.forName(
                "io.github.stannummc.stannum.compat.FluidRenderTypeEventGuard$AlexsMobsLavaVisionHolder");
        Method verifiedMethod = holderClass.getDeclaredMethod("isBytecodeVerified");
        verifiedMethod.setAccessible(true);
        check((Boolean) verifiedMethod.invoke(null),
                "AlexsMobs ClientEvents.onGetFluidRenderType bytecode contract must match real alexsmobs-1.22.9 JAR");

        // Test BOTH orders: (Citadel then Lionfish) AND (Lionfish then Citadel), using Mixin 0.8.5 shared marshalVar!
        verifyFluidPatchOrder(true);
        verifyFluidPatchOrder(false);

        // Now run LIVE execution tests on patched ItemBlockRenderTypes with real EventBus + dynamic listeners!
        ClassNode itemBlockNode = readClassResource("/net/minecraft/client/renderer/ItemBlockRenderTypes.class");
        ClassNode citadelMixin = readClassResource("/com/github/alexthe666/citadel/mixin/client/ItemBlockRenderTypesMixin.class");
        ClassNode lionfishMixin = readClassResource("/com/github/L_Ender/lionfishapi/mixin/client/ItemBlockRenderTypesMixin.class");

        mergeMixinIntoTarget(itemBlockNode, citadelMixin,
                Map.of("citadel_getFluidRenderLayer", "handler$cit$citadel_getFluidRenderLayer"));
        mergeMixinIntoTarget(itemBlockNode, lionfishMixin,
                Map.of("lionfish_getFluidRenderLayer", "handler$lio$lionfish_getFluidRenderLayer"));

        MethodNode getRenderLayer = findMethod(itemBlockNode, "m_109287_",
                FluidRenderTypeEventBytecodePatcher.FLUID_RENDER_LAYER_DESC);
        check(getRenderLayer != null, "ItemBlockRenderTypes.m_109287_ missing");

        injectTailObjectCir(itemBlockNode, getRenderLayer, "handler$cit$citadel_getFluidRenderLayer", true);
        injectTailObjectCir(itemBlockNode, getRenderLayer, "handler$lio$lionfish_getFluidRenderLayer", true);

        check(FluidRenderTypeEventBytecodePatcher.patchCitadel(itemBlockNode),
                "patchCitadel must patch Citadel tail callback");
        check(FluidRenderTypeEventBytecodePatcher.patchLionfish(itemBlockNode),
                "patchLionfish must patch Lionfish tail callback");
        check(!FluidRenderTypeEventBytecodePatcher.patchCitadel(itemBlockNode),
                "patchCitadel must be idempotent");
        check(!FluidRenderTypeEventBytecodePatcher.patchLionfish(itemBlockNode),
                "patchLionfish must be idempotent");

        // Verify mutated handler body is refused cleanly
        ClassNode mutated = readClassResource("/net/minecraft/client/renderer/ItemBlockRenderTypes.class");
        ClassNode badMixin = readClassResource("/com/github/alexthe666/citadel/mixin/client/ItemBlockRenderTypesMixin.class");
        MethodNode badHandler = findMethod(badMixin, "citadel_getFluidRenderLayer",
                "(Lnet/minecraft/world/level/material/FluidState;L" + CIR + ";)V");
        badHandler.instructions.insert(new InsnNode(NOP));
        badHandler.instructions.insert(new InsnNode(ICONST_0));
        badHandler.instructions.insert(new InsnNode(POP));
        mergeMixinIntoTarget(mutated, badMixin, Map.of("citadel_getFluidRenderLayer", "handler$bad$citadel_getFluidRenderLayer"));
        injectTailObjectCir(mutated, findMethod(mutated, "m_109287_",
                FluidRenderTypeEventBytecodePatcher.FLUID_RENDER_LAYER_DESC), "handler$bad$citadel_getFluidRenderLayer", true);
        check(!FluidRenderTypeEventBytecodePatcher.patchCitadel(mutated),
                "Mutated Citadel handler body must be refused cleanly");

        // Instrument handler entry counters in a copy for execution test (proving 0 handler invocations when skipped!)
        MethodNode citHandler = findMethod(itemBlockNode, "handler$cit$citadel_getFluidRenderLayer",
                "(Lnet/minecraft/world/level/material/FluidState;L" + CIR + ";)V");
        MethodNode lioHandler = findMethod(itemBlockNode, "handler$lio$lionfish_getFluidRenderLayer",
                "(Lnet/minecraft/world/level/material/FluidState;L" + CIR + ";)V");
        prependCounterCall(citHandler, "onCitadelHandlerEntered");
        prependCounterCall(lioHandler, "onLionfishHandlerEntered");

        // Replace MinecraftForge.EVENT_BUS with a fresh started EventBus during the test, then restore!
        IEventBus originalBus = MinecraftForge.EVENT_BUS;
        IEventBus testBus = BusBuilder.builder().build();
        setStaticField(MinecraftForge.class, "EVENT_BUS", testBus);

        // Set up fake FluidState instances (water & lava) and mock Minecraft.player for AlexsMobs Lava Vision tests!
        FluidState waterState = fakeFluidState(Fluids.f_76193_);
        FluidState lavaState = fakeFluidState(Fluids.f_76195_);
        FluidState flowingLavaState = fakeFluidState(Fluids.f_76194_);
        RenderType solid = RenderType.m_110451_();
        RenderType translucent = RenderType.m_110466_();
        RenderType cutout = RenderType.m_110463_();

        // Populate ItemBlockRenderTypes patched copy (rewrite m_109287_ prefix to return solid cleanly without ForgeRegistries)
        MethodNode execGetRenderLayer = findMethod(itemBlockNode, "m_109287_",
                FluidRenderTypeEventBytecodePatcher.FLUID_RENDER_LAYER_DESC);
        replaceFluidBaseLookupWithSolid(execGetRenderLayer);

        Class<?> patchedIbrt = definePatchedClass(itemBlockNode);
        Method invokeRenderLayer = patchedIbrt.getMethod("m_109287_", FluidState.class);

        Object origMc = field(Minecraft.class, "f_90981_").get(null);
        try {
            clearGuardCache();

            // Case A: 0 listeners on both Citadel & LionfishAPI -> 0 handler invocations!
            CITADEL_CALLS.set(0);
            LIONFISH_CALLS.set(0);
            check(invokeRenderLayer.invoke(null, waterState) == solid, "Base fluid render layer must be solid");
            check(invokeRenderLayer.invoke(null, lavaState) == solid, "Base lava render layer must be solid");
            check(CITADEL_CALLS.get() == 0 && LIONFISH_CALLS.get() == 0,
                    "With 0 listeners, neither Citadel (" + CITADEL_CALLS.get()
                            + ") nor Lionfish (" + LIONFISH_CALLS.get() + ") handler may be entered!");

            // Case B: Register LionfishAPI listener dynamically -> Lionfish dispatches immediately, Citadel stays at 0!
            LionfishTestListener lionfishListener = new LionfishTestListener(cutout);
            testBus.register(lionfishListener);
            check(invokeRenderLayer.invoke(null, waterState) == cutout,
                    "Dynamic Lionfish listener must override RenderType to cutout");
            check(CITADEL_CALLS.get() == 0 && LIONFISH_CALLS.get() == 1,
                    "Expected Citadel=0, Lionfish=1 after Lionfish registration, got "
                            + CITADEL_CALLS.get() + "/" + LIONFISH_CALLS.get());

            // Case C: Unregister Lionfish listener -> immediately returns to 0-alloc fast path!
            testBus.unregister(lionfishListener);
            CITADEL_CALLS.set(0);
            LIONFISH_CALLS.set(0);
            check(invokeRenderLayer.invoke(null, waterState) == solid,
                    "After unregistering Lionfish listener, must return base solid");
            check(CITADEL_CALLS.get() == 0 && LIONFISH_CALLS.get() == 0,
                    "After unregistering, both Citadel and Lionfish must return to 0 handler calls");

            // Case D: Register REAL AlexsMobs ClientEvents.onGetFluidRenderType on Citadel's EventGetFluidRenderType!
            Class<?> clientEventsClass = Class.forName("com.github.alexthe666.alexsmobs.client.event.ClientEvents");
            Object clientEvents = UNSAFE.allocateInstance(clientEventsClass);
            Method amMethod = clientEventsClass.getMethod("onGetFluidRenderType",
                    com.github.alexthe666.citadel.client.event.EventGetFluidRenderType.class);
            // Register just that @SubscribeEvent method via a tiny Forge ListenerList + ASMEventHandler (exact Forge path!)
            registerSingleAsmHandler(testBus, clientEvents, amMethod,
                    com.github.alexthe666.citadel.client.event.EventGetFluidRenderType.class);

            MobEffect fakeLavaVision = (MobEffect) UNSAFE.allocateInstance(MobEffect.class);
            Map<MobEffect, MobEffectInstance> activeEffects = new HashMap<>();
            LocalPlayer fakePlayer = (LocalPlayer) UNSAFE.allocateInstance(LocalPlayer.class);
            field(net.minecraft.world.entity.LivingEntity.class, "f_20945_").set(fakePlayer, activeEffects);
            Minecraft fakeMc = (Minecraft) UNSAFE.allocateInstance(Minecraft.class);
            field(Minecraft.class, "f_91074_").set(fakeMc, fakePlayer);
            field(Minecraft.class, "f_90981_").set(null, fakeMc);
            setTestLavaVisionEffect(fakeLavaVision);
            clearGuardCache();

            // D1: Water with AlexsMobs registered -> 0 Citadel dispatches!
            CITADEL_CALLS.set(0);
            check(invokeRenderLayer.invoke(null, waterState) == solid && CITADEL_CALLS.get() == 0,
                    "AlexsMobs-only listener must skip water with 0 Citadel dispatches");

            // D2: Lava WITHOUT LAVA_VISION effect -> 0 Citadel dispatches!
            check(invokeRenderLayer.invoke(null, lavaState) == solid && CITADEL_CALLS.get() == 0,
                    "AlexsMobs-only listener without LAVA_VISION must skip lava with 0 Citadel dispatches");
            check(invokeRenderLayer.invoke(null, flowingLavaState) == solid && CITADEL_CALLS.get() == 0,
                    "AlexsMobs-only listener without LAVA_VISION must skip flowing lava with 0 Citadel dispatches");

            // D3: Lava WITH LAVA_VISION effect -> dispatches REAL AlexsMobs ClientEvents and overrides lava to translucent!
            Class<?> amRegistryClass = Class.forName("com.github.alexthe666.alexsmobs.effect.AMEffectRegistry");
            Object lavaVisionRegObj = amRegistryClass.getField("LAVA_VISION").get(null);
            Field regValField = field(lavaVisionRegObj.getClass(), "value");
            Object origRegVal = regValField.get(lavaVisionRegObj);
            regValField.set(lavaVisionRegObj, fakeLavaVision);
            try {
                activeEffects.put(fakeLavaVision, (MobEffectInstance) UNSAFE.allocateInstance(MobEffectInstance.class));
                CITADEL_CALLS.set(0);
                check(invokeRenderLayer.invoke(null, lavaState) == translucent && CITADEL_CALLS.get() == 1,
                        "Lava with active LAVA_VISION must dispatch AlexsMobs and return translucent");
                check(invokeRenderLayer.invoke(null, flowingLavaState) == translucent && CITADEL_CALLS.get() == 2,
                        "Flowing lava with active LAVA_VISION must dispatch AlexsMobs and return translucent");
                check(invokeRenderLayer.invoke(null, waterState) == solid && CITADEL_CALLS.get() == 2,
                        "Water even with active LAVA_VISION must still skip Citadel dispatch with 0 calls");

                // D4: Adding a 2nd custom Citadel listener must IMMEDIATELY switch to MODE_ALWAYS (water dispatches too!)
                activeEffects.clear();
                Consumer<com.github.alexthe666.citadel.client.event.EventGetFluidRenderType> customCitadelListener = ev -> {
                    ev.setRenderType(translucent);
                    ev.setResult(Event.Result.ALLOW);
                };
                testBus.addListener(EventPriority.NORMAL, false,
                        com.github.alexthe666.citadel.client.event.EventGetFluidRenderType.class,
                        customCitadelListener);
                CITADEL_CALLS.set(0);
                check(invokeRenderLayer.invoke(null, waterState) == translucent && CITADEL_CALLS.get() == 1,
                        "Adding a 2nd Citadel listener must immediately dispatch water and override to translucent");
            } finally {
                regValField.set(lavaVisionRegObj, origRegVal);
            }

            // Case E: Non-EventBus fallback must conservatively return true without crashing!
            IEventBus customBus = (IEventBus) java.lang.reflect.Proxy.newProxyInstance(
                    ChunkWorkerZeroAllocSmokeTest.class.getClassLoader(),
                    new Class<?>[]{IEventBus.class},
                    (p, m, a) -> false);
            setStaticField(MinecraftForge.class, "EVENT_BUS", customBus);
            clearGuardCache();
            check(FluidRenderTypeEventGuard.needsCitadelDispatch(waterState)
                            && FluidRenderTypeEventGuard.needsLionfishDispatch(),
                    "Non-EventBus IEventBus must conservatively fall back to dispatch=true");
        } finally {
            setStaticField(MinecraftForge.class, "EVENT_BUS", originalBus);
            field(Minecraft.class, "f_90981_").set(null, origMc);
            clearTestLavaVisionEffect();
            clearGuardCache();
        }
    }

    private static void testFluidGuardMissingModIsolationAndKillSwitches() throws Exception {
        // 1. Missing-mod isolation: block citadel, lionfishapi, and alexsmobs classes from loading
        ClassLoader parent = ChunkWorkerZeroAllocSmokeTest.class.getClassLoader();
        ClassLoader isolated = new ClassLoader(parent) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.github.alexthe666.")
                        || name.startsWith("com.github.L_Ender.")) {
                    throw new ClassNotFoundException(name);
                }
                if (name.startsWith("io.github.stannummc.stannum.compat.FluidRenderTypeEventGuard")) {
                    Class<?> existing = findLoadedClass(name);
                    if (existing == null) {
                        try (InputStream in = parent.getResourceAsStream(name.replace('.', '/') + ".class")) {
                            if (in == null) {
                                throw new ClassNotFoundException(name);
                            }
                            byte[] raw = in.readAllBytes();
                            existing = defineClass(name, raw, 0, raw.length);
                        } catch (IOException ioe) {
                            throw new ClassNotFoundException(name, ioe);
                        }
                    }
                    if (resolve) {
                        resolveClass(existing);
                    }
                    return existing;
                }
                return super.loadClass(name, resolve);
            }
        };
        Class<?> isolatedGuard = Class.forName(
                "io.github.stannummc.stannum.compat.FluidRenderTypeEventGuard", true, isolated);
        check((Boolean) isolatedGuard.getMethod("needsCitadelDispatch", FluidState.class).invoke(null, (Object) null),
                "Missing Citadel must conservatively return needsCitadelDispatch=true without ClassNotFoundError");
        check((Boolean) isolatedGuard.getMethod("needsLionfishDispatch").invoke(null),
                "Missing LionfishAPI must conservatively return needsLionfishDispatch=true without ClassNotFoundError");

        // 2. Kill-switches default true and respect -Dstannum.<flag>=false
        check(BiomeColorCacheBytecodePatcher.isEnabled(), "biomeColorCacheDirect must default true");
        check(EclipticColorBytecodePatcher.isEnabled(), "eclipticFastColorsDirect must default true");
        check(CullLessLeavesBytecodePatcher.isEnabled(), "cullLessLeavesDirect must default true");
        check(FluidRenderTypeEventBytecodePatcher.isEnabled(), "fastFluidRenderTypeEvents must default true");

        try {
            System.setProperty(BiomeColorCacheBytecodePatcher.PROPERTY, "false");
            System.setProperty(EclipticColorBytecodePatcher.PROPERTY, "false");
            System.setProperty(CullLessLeavesBytecodePatcher.PROPERTY, "false");
            check(!BiomeColorCacheBytecodePatcher.isEnabled(), "biomeColorCacheDirect=false must disable patcher");
            check(!EclipticColorBytecodePatcher.isEnabled(), "eclipticFastColorsDirect=false must disable patcher");
            check(!CullLessLeavesBytecodePatcher.isEnabled(), "cullLessLeavesDirect=false must disable patcher");
        } finally {
            System.clearProperty(BiomeColorCacheBytecodePatcher.PROPERTY);
            System.clearProperty(EclipticColorBytecodePatcher.PROPERTY);
            System.clearProperty(CullLessLeavesBytecodePatcher.PROPERTY);
        }
    }

    private static void testErrorHandlingAndCircuitBreakers() throws Exception {
        // 1. BiomeColorCacheUniformMixin: throwing UniformBiomeSliceAccess trips circuit breaker, logs notice, returns -1L
        ClassNode cacheNode = readClassResource("/me/jellysquid/mods/sodium/client/world/biome/BiomeColorCache.class");
        ClassNode cacheMixin = readClassResource("/io/github/stannummc/stannum/mixin/embeddium/BiomeColorCacheUniformMixin.class");
        mergeMixinIntoTarget(cacheNode, cacheMixin, Map.of("stannum$fastUniformColor", "handler$cb$stannum$fastUniformColor"));
        Class<?> cacheClass = definePatchedClass(cacheNode);
        Object cacheInst = UNSAFE.allocateInstance(cacheClass);
        AtomicInteger sliceThrows = new AtomicInteger();
        BiomeSlice throwingSlice = (BiomeSlice) UNSAFE.allocateInstance(ThrowingBiomeSlice.class);
        ((ThrowingBiomeSlice) throwingSlice).counter = sliceThrows;
        field(cacheClass, "biomeData").set(cacheInst, throwingSlice);
        Method tryFastColor = cacheClass.getDeclaredMethod("stannum$tryFastUniformColor", ColorResolver.class);
        tryFastColor.setAccessible(true);
        check((Long) tryFastColor.invoke(cacheInst, BiomeColors.f_108790_) == -1L,
                "Throwing BiomeSlice must fall back cleanly to -1L");
        check((Long) tryFastColor.invoke(cacheInst, BiomeColors.f_108790_) == -1L,
                "Tripped BiomeColorCache circuit breaker must return -1L immediately");
        check(sliceThrows.get() == 1,
                "Circuit breaker must stop calling throwing BiomeSlice after first fault, calls=" + sliceThrows.get());
        check(hasOptimizationNotice("BiomeColorCacheUniformMixin"),
                "BiomeColorCacheUniformMixin fault must be reported via OptimizationWarnings");

        // 2. CullLessLeavesSliceMixin: throwing WorldSliceLeafLineAccess trips circuit breaker, logs notice, falls back
        ClassNode cullNode = readClassResource("/dev/isxander/culllessleaves/CullLessLeaves.class");
        ClassNode cullMixin = readClassResource("/io/github/stannummc/stannum/mixin/culllessleaves/CullLessLeavesSliceMixin.class");
        mergeMixinIntoTarget(cullNode, cullMixin, Map.of("stannum$sampleLeafLine", "handler$cb$stannum$sampleLeafLine"));
        Class<?> cullClass = definePatchedClass(cullNode);
        field(cullClass, "stannum$cachedDepth").setInt(null, 2);
        field(cullClass, "stannum$depthTimestampNs").setLong(null, System.nanoTime());
        field(cullClass, "stannum$depthInitialized").setBoolean(null, true);
        Method sampleLeafLine = cullClass.getDeclaredMethod("handler$cb$stannum$sampleLeafLine",
                BlockGetter.class, BlockPos.class, Direction.class,
                org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable.class);
        sampleLeafLine.setAccessible(true);
        AtomicInteger leafThrows = new AtomicInteger();
        BlockGetter throwingLeafSlice = (BlockGetter) java.lang.reflect.Proxy.newProxyInstance(
                ChunkWorkerZeroAllocSmokeTest.class.getClassLoader(),
                new Class<?>[]{BlockGetter.class, WorldSliceLeafLineAccess.class},
                (proxy, m, a) -> {
                    if ("stannum$areLeavesAlongLine".equals(m.getName())) {
                        leafThrows.incrementAndGet();
                        throw new ArrayIndexOutOfBoundsException("simulated fork section layout change");
                    }
                    return null;
                });
        var cb1 = new org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean>("shouldCullSide", true);
        sampleLeafLine.invoke(null, throwingLeafSlice, new BlockPos(0, 64, 0), Direction.NORTH, cb1);
        check(!cb1.isCancelled(), "Faulting leaf-line slice must leave CIR uncancelled to fall back to upstream");
        var cb2 = new org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean>("shouldCullSide", true);
        sampleLeafLine.invoke(null, throwingLeafSlice, new BlockPos(0, 64, 0), Direction.NORTH, cb2);
        check(!cb2.isCancelled() && leafThrows.get() == 1,
                "Tripped CullLessLeaves circuit breaker must bypass faulting slice on subsequent calls");
        check(hasOptimizationNotice("CullLessLeavesSliceMixin"),
                "CullLessLeavesSliceMixin fault must be reported via OptimizationWarnings");

        // 3. FluidRenderTypeEventGuard: throwing ListenerList returns conservative true & logs notice
        IEventBus bus = BusBuilder.builder().build();
        ListenerList throwingList = new ListenerList() {
            @Override
            public net.minecraftforge.eventbus.api.IEventListener[] getListeners(int busID) {
                throw new IllegalStateException("simulated ListenerList failure");
            }
        };
        Method lionCheck = FluidRenderTypeEventGuard.class.getDeclaredMethod(
                "needsZeroListenerDispatchOnBus", IEventBus.class, ListenerList.class);
        lionCheck.setAccessible(true);
        check((Boolean) lionCheck.invoke(null, bus, throwingList),
                "Throwing ListenerList must fall back conservatively to dispatch=true");
        check(hasOptimizationNotice("FluidRenderTypeEventGuard.listeners"),
                "ListenerList fault must be reported via OptimizationWarnings");

        // 4. ASM postApply patchers: malformed ClassNodes must fail cleanly returning false/0 without throwing
        ClassNode malformedCache = new ClassNode();
        malformedCache.name = "me/jellysquid/mods/sodium/client/world/biome/BiomeColorCache";
        MethodNode badMethod = new MethodNode(ACC_PUBLIC, "getColor", "(Lnet/minecraft/world/level/ColorResolver;III)I", null, null);
        badMethod.instructions = null;
        malformedCache.methods.add(badMethod);
        malformedCache.methods.add(new MethodNode(ACC_PRIVATE, "stannum$tryFastUniformColor",
                "(Lnet/minecraft/world/level/ColorResolver;)J", null, null));
        check(!BiomeColorCacheBytecodePatcher.patch(malformedCache),
                "BiomeColorCacheBytecodePatcher must refuse malformed method safely");

        ClassNode malformedEcliptic = new ClassNode();
        malformedEcliptic.name = "com/teamtea/eclipticseasons/client/color/season/BiomeColorsHandler";
        MethodNode badLambda = new MethodNode(ACC_PRIVATE | ACC_STATIC, "lambda$static$0",
                "(Lnet/minecraft/world/level/biome/Biome;DD)I", null, null);
        badLambda.instructions = null;
        malformedEcliptic.methods.add(badLambda);
        check(EclipticColorBytecodePatcher.patch(malformedEcliptic) == 0,
                "EclipticColorBytecodePatcher must refuse malformed method safely");

        ClassNode malformedCull = new ClassNode();
        malformedCull.name = "dev/isxander/culllessleaves/CullLessLeaves";
        MethodNode badCull = new MethodNode(ACC_PUBLIC | ACC_STATIC, "shouldCullSide",
                "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", null, null);
        badCull.instructions = null;
        malformedCull.methods.add(badCull);
        malformedCull.methods.add(new MethodNode(ACC_PRIVATE | ACC_STATIC, "stannum$tryFastShouldCullSide",
                "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)I", null, null));
        check(!CullLessLeavesBytecodePatcher.patch(malformedCull),
                "CullLessLeavesBytecodePatcher must refuse malformed method safely");

        ClassNode malformedFluid = new ClassNode();
        malformedFluid.name = "net/minecraft/client/renderer/ItemBlockRenderTypes";
        MethodNode badFluid = new MethodNode(ACC_PUBLIC | ACC_STATIC, "m_109287_",
                FluidRenderTypeEventBytecodePatcher.FLUID_RENDER_LAYER_DESC, null, null);
        badFluid.instructions = null;
        malformedFluid.methods.add(badFluid);
        check(!FluidRenderTypeEventBytecodePatcher.patchCitadel(malformedFluid)
                        && !FluidRenderTypeEventBytecodePatcher.patchLionfish(malformedFluid),
                "FluidRenderTypeEventBytecodePatcher must refuse malformed method safely");
    }

    private static boolean hasOptimizationNotice(String optimization) {
        for (OptimizationWarnings.Notice notice : OptimizationWarnings.snapshot()) {
            if (optimization.equals(notice.optimization())) {
                return true;
            }
        }
        return false;
    }

    private static final class ThrowingBiomeSlice extends BiomeSlice implements UniformBiomeSliceAccess {
        AtomicInteger counter;

        @Override
        public Holder<Biome> stannum$getUniformBiome() {
            counter.incrementAndGet();
            throw new IllegalStateException("simulated BiomeSlice failure");
        }
    }

    private static void verifyFluidPatchOrder(boolean citadelFirst) throws Exception {
        ClassNode itemBlockNode = readClassResource("/net/minecraft/client/renderer/ItemBlockRenderTypes.class");
        ClassNode citadelMixin = readClassResource("/com/github/alexthe666/citadel/mixin/client/ItemBlockRenderTypesMixin.class");
        ClassNode lionfishMixin = readClassResource("/com/github/L_Ender/lionfishapi/mixin/client/ItemBlockRenderTypesMixin.class");
        mergeMixinIntoTarget(itemBlockNode, citadelMixin,
                Map.of("citadel_getFluidRenderLayer", "handler$cit$citadel_getFluidRenderLayer"));
        mergeMixinIntoTarget(itemBlockNode, lionfishMixin,
                Map.of("lionfish_getFluidRenderLayer", "handler$lio$lionfish_getFluidRenderLayer"));
        MethodNode m = findMethod(itemBlockNode, "m_109287_",
                FluidRenderTypeEventBytecodePatcher.FLUID_RENDER_LAYER_DESC);
        if (citadelFirst) {
            injectTailObjectCir(itemBlockNode, m, "handler$cit$citadel_getFluidRenderLayer", true);
            injectTailObjectCir(itemBlockNode, m, "handler$lio$lionfish_getFluidRenderLayer", false);
            check(FluidRenderTypeEventBytecodePatcher.patchCitadel(itemBlockNode), "Citadel-first patch failed");
            check(FluidRenderTypeEventBytecodePatcher.patchLionfish(itemBlockNode), "Lionfish-second patch failed");
        } else {
            injectTailObjectCir(itemBlockNode, m, "handler$lio$lionfish_getFluidRenderLayer", true);
            injectTailObjectCir(itemBlockNode, m, "handler$cit$citadel_getFluidRenderLayer", false);
            check(FluidRenderTypeEventBytecodePatcher.patchLionfish(itemBlockNode), "Lionfish-first patch failed");
            check(FluidRenderTypeEventBytecodePatcher.patchCitadel(itemBlockNode), "Citadel-second patch failed");
        }
        // Verify JVM accepts the transformed bytecode with COMPUTE_FRAMES
        definePatchedClass(itemBlockNode);
    }

    private static final AtomicInteger CITADEL_CALLS = new AtomicInteger();
    private static final AtomicInteger LIONFISH_CALLS = new AtomicInteger();

    public static void onCitadelHandlerEntered() {
        CITADEL_CALLS.incrementAndGet();
    }

    public static void onLionfishHandlerEntered() {
        LIONFISH_CALLS.incrementAndGet();
    }

    private static void prependCounterCall(MethodNode method, String counterMethod) {
        method.instructions.insert(new MethodInsnNode(
                INVOKESTATIC,
                "io/github/stannummc/stannum/mixin/ChunkWorkerZeroAllocSmokeTest",
                counterMethod,
                "()V",
                false));
    }

    private static void replaceFluidBaseLookupWithSolid(MethodNode method) {
        // Replace original ForgeRegistries lookup before the first guard/DUP with RenderType.m_110451_()
        AbstractInsnNode first = method.instructions.getFirst();
        AbstractInsnNode guardStart = null;
        for (AbstractInsnNode n = first; n != null; n = n.getNext()) {
            if (n instanceof MethodInsnNode call
                    && "io/github/stannummc/stannum/compat/FluidRenderTypeEventGuard".equals(call.owner)) {
                // Back up to preceding ALOAD 0 if present
                AbstractInsnNode prev = n.getPrevious();
                while (prev != null && prev.getOpcode() < 0) {
                    prev = prev.getPrevious();
                }
                guardStart = (prev instanceof VarInsnNode v && v.getOpcode() == ALOAD && v.var == 0) ? prev : n;
                break;
            }
        }
        check(guardStart != null, "Expected guard instruction in patched ItemBlockRenderTypes.m_109287_");
        InsnList stub = new InsnList();
        AbstractInsnNode stubFirst = new MethodInsnNode(INVOKESTATIC, "net/minecraft/client/renderer/RenderType",
                "m_110451_", "()Lnet/minecraft/client/renderer/RenderType;", false);
        stub.add(stubFirst);
        method.instructions.insertBefore(guardStart, stub);
        for (AbstractInsnNode n = first; n != null && n != stubFirst; ) {
            AbstractInsnNode next = n.getNext();
            method.instructions.remove(n);
            n = next;
        }
    }

    private static void registerSingleAsmHandler(IEventBus bus, Object target, Method method, Class<?> eventClass) throws Exception {
        Field factoryField = net.minecraftforge.eventbus.EventBus.class.getDeclaredField("factory");
        factoryField.setAccessible(true);
        Object factory = factoryField.get(bus);
        Constructor<?> asmCtor = net.minecraftforge.eventbus.ASMEventHandler.class.getDeclaredConstructor(
                Class.forName("net.minecraftforge.eventbus.IEventListenerFactory"),
                Object.class, Method.class, boolean.class);
        asmCtor.setAccessible(true);
        Object handler = asmCtor.newInstance(factory, target, method, false);
        Field busIdField = net.minecraftforge.eventbus.EventBus.class.getDeclaredField("busID");
        busIdField.setAccessible(true);
        int busId = busIdField.getInt(bus);
        Method resolveMethod = FluidRenderTypeEventGuard.class.getDeclaredMethod("resolveEventListenerList", String.class);
        resolveMethod.setAccessible(true);
        ListenerList list = (ListenerList) resolveMethod.invoke(null, eventClass.getName());
        list.register(busId, EventPriority.NORMAL, (net.minecraftforge.eventbus.api.IEventListener) handler);
    }

    private static void clearGuardCache() throws Exception {
        Method m = FluidRenderTypeEventGuard.class.getDeclaredMethod("clearCacheForTest");
        m.setAccessible(true);
        m.invoke(null);
    }

    private static void setTestLavaVisionEffect(MobEffect effect) throws Exception {
        Class<?> holder = Class.forName(
                "io.github.stannummc.stannum.compat.FluidRenderTypeEventGuard$AlexsMobsLavaVisionHolder");
        Method m = holder.getDeclaredMethod("setTestEffect", MobEffect.class);
        m.setAccessible(true);
        m.invoke(null, effect);
    }

    private static void clearTestLavaVisionEffect() throws Exception {
        Class<?> holder = Class.forName(
                "io.github.stannummc.stannum.compat.FluidRenderTypeEventGuard$AlexsMobsLavaVisionHolder");
        Method m = holder.getDeclaredMethod("clearTestEffect");
        m.setAccessible(true);
        m.invoke(null);
    }

    // -------------------------------------------------------------------------
    // ASM Mixin Simulation & Verification Helpers
    // -------------------------------------------------------------------------

    private static void mergeMixinIntoTarget(ClassNode target, ClassNode mixin, Map<String, String> methodRenames) {
        if (mixin.fields != null) {
            for (FieldNode f : mixin.fields) {
                if (hasAnnotation(f.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")
                        || hasAnnotation(f.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")) {
                    continue;
                }
                boolean exists = target.fields.stream().anyMatch(tf -> tf.name.equals(f.name) && tf.desc.equals(f.desc));
                if (!exists) {
                    target.fields.add(f);
                }
            }
        }
        if (mixin.methods != null) {
            for (MethodNode m : mixin.methods) {
                if ("<init>".equals(m.name) || "<clinit>".equals(m.name)) {
                    continue;
                }
                if (hasAnnotation(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")
                        || hasAnnotation(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Shadow;")) {
                    continue;
                }
                m.name = methodRenames.getOrDefault(m.name, m.name);
                for (AbstractInsnNode insn : m.instructions) {
                    if (insn instanceof FieldInsnNode fi && fi.owner.equals(mixin.name)) {
                        fi.owner = target.name;
                    } else if (insn instanceof MethodInsnNode mi && mi.owner.equals(mixin.name)) {
                        mi.owner = target.name;
                        mi.name = methodRenames.getOrDefault(mi.name, mi.name);
                    }
                }
                target.methods.add(m);
            }
        }
    }

    private static void injectHeadPrimitiveCir(ClassNode target, MethodNode method, String handlerName) {
        boolean isStatic = (method.access & ACC_STATIC) != 0;
        Type[] args = Type.getArgumentTypes(method.desc);
        Type ret = Type.getReturnType(method.desc);
        String handlerDesc = method.desc.substring(0, method.desc.indexOf(')')) + "L" + CIR + ";)V";
        int cirLocal = method.maxLocals++;
        LabelNode resume = new LabelNode();

        InsnList head = new InsnList();
        head.add(new TypeInsnNode(NEW, CIR));
        head.add(new InsnNode(DUP));
        head.add(new LdcInsnNode(method.name));
        head.add(new InsnNode(ICONST_1));
        head.add(new MethodInsnNode(INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;Z)V", false));
        head.add(new VarInsnNode(ASTORE, cirLocal));
        int slot = 0;
        if (!isStatic) {
            head.add(new VarInsnNode(ALOAD, 0));
            slot = 1;
        }
        for (Type arg : args) {
            head.add(new VarInsnNode(arg.getOpcode(ILOAD), slot));
            slot += arg.getSize();
        }
        head.add(new VarInsnNode(ALOAD, cirLocal));
        head.add(new MethodInsnNode(isStatic ? INVOKESTATIC : INVOKESPECIAL,
                target.name, handlerName, handlerDesc, false));
        head.add(new VarInsnNode(ALOAD, cirLocal));
        head.add(new MethodInsnNode(INVOKEVIRTUAL, CIR, "isCancelled", "()Z", false));
        head.add(new JumpInsnNode(IFEQ, resume));
        head.add(new VarInsnNode(ALOAD, cirLocal));
        String getter = ret.equals(Type.BOOLEAN_TYPE) ? "getReturnValueZ" : "getReturnValueI";
        String getterDesc = ret.equals(Type.BOOLEAN_TYPE) ? "()Z" : "()I";
        head.add(new MethodInsnNode(INVOKEVIRTUAL, CIR, getter, getterDesc, false));
        head.add(new InsnNode(IRETURN));
        head.add(resume);
        method.instructions.insert(head);
    }

    private static void injectTailObjectCir(ClassNode target, MethodNode method, String handlerName, boolean sharedMarshalVar) {
        AbstractInsnNode lastReturn = null;
        for (AbstractInsnNode n = method.instructions.getLast(); n != null; n = n.getPrevious()) {
            if (n.getOpcode() == ARETURN) {
                lastReturn = n;
                break;
            }
        }
        check(lastReturn != null, "Expected ARETURN at TAIL of " + method.name);
        int retLocal = method.maxLocals++;
        int cirLocal = sharedMarshalVar ? retLocal : method.maxLocals++;
        LabelNode resume = new LabelNode();
        String handlerDesc = "(Lnet/minecraft/world/level/material/FluidState;L" + CIR + ";)V";

        InsnList tail = new InsnList();
        tail.add(new InsnNode(DUP));
        tail.add(new VarInsnNode(ASTORE, retLocal));
        tail.add(new TypeInsnNode(NEW, CIR));
        tail.add(new InsnNode(DUP));
        tail.add(new LdcInsnNode(method.name));
        tail.add(new InsnNode(ICONST_1));
        tail.add(new VarInsnNode(ALOAD, retLocal));
        tail.add(new MethodInsnNode(INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;ZLjava/lang/Object;)V", false));
        tail.add(new VarInsnNode(ASTORE, cirLocal));
        tail.add(new VarInsnNode(ALOAD, 0));
        tail.add(new VarInsnNode(ALOAD, cirLocal));
        tail.add(new MethodInsnNode(INVOKESTATIC, target.name, handlerName, handlerDesc, false));
        tail.add(new VarInsnNode(ALOAD, cirLocal));
        tail.add(new MethodInsnNode(INVOKEVIRTUAL, CIR, "isCancelled", "()Z", false));
        tail.add(new JumpInsnNode(IFEQ, resume));
        tail.add(new VarInsnNode(ALOAD, cirLocal));
        tail.add(new MethodInsnNode(INVOKEVIRTUAL, CIR, "getReturnValue", "()Ljava/lang/Object;", false));
        tail.add(new TypeInsnNode(CHECKCAST, "net/minecraft/client/renderer/RenderType"));
        tail.add(new InsnNode(ARETURN));
        tail.add(resume);
        method.instructions.insertBefore(lastReturn, tail);
    }

    private static Class<?> definePatchedClass(ClassNode node) throws Exception {
        return definePatchedClass(node, null);
    }

    private static Class<?> definePatchedClass(ClassNode node, ClassLoader extraFallbackLoader) throws Exception {
        ClassLoader baseLoader = ChunkWorkerZeroAllocSmokeTest.class.getClassLoader();
        ClassLoader writerLoader = extraFallbackLoader == null ? baseLoader : new ClassLoader(baseLoader) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                try (InputStream in = extraFallbackLoader.getResourceAsStream(name.replace('.', '/') + ".class")) {
                    if (in == null) {
                        throw new ClassNotFoundException(name);
                    }
                    byte[] raw = in.readAllBytes();
                    return defineClass(name, raw, 0, raw.length);
                } catch (IOException ioe) {
                    throw new ClassNotFoundException(name, ioe);
                }
            }
        };
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected ClassLoader getClassLoader() {
                return writerLoader;
            }
        };
        node.accept(cw);
        byte[] bytes = cw.toByteArray();
        String className = node.name.replace('/', '.');
        ClassLoader loader = new ClassLoader(baseLoader) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (className.equals(name)) {
                    Class<?> existing = findLoadedClass(name);
                    if (existing == null) {
                        existing = defineClass(name, bytes, 0, bytes.length);
                    }
                    if (resolve) {
                        resolveClass(existing);
                    }
                    return existing;
                }
                if (extraFallbackLoader != null && name.startsWith("com.teamtea.eclipticseasons.")) {
                    try {
                        return super.loadClass(name, resolve);
                    } catch (ClassNotFoundException missingIn010) {
                        Class<?> existing = findLoadedClass(name);
                        if (existing == null) {
                            try (InputStream in = extraFallbackLoader.getResourceAsStream(name.replace('.', '/') + ".class")) {
                                if (in == null) {
                                    throw missingIn010;
                                }
                                byte[] raw = in.readAllBytes();
                                existing = defineClass(name, raw, 0, raw.length);
                            } catch (IOException ioe) {
                                throw new ClassNotFoundException(name, ioe);
                            }
                        }
                        if (resolve) {
                            resolveClass(existing);
                        }
                        return existing;
                    }
                }
                return super.loadClass(name, resolve);
            }
        };
        // Force bytecode verification immediately!
        Class<?> defined = Class.forName(className, false, loader);
        defined.getDeclaredMethods();
        return defined;
    }

    private static boolean containsNew(MethodNode method, String internalType) {
        for (AbstractInsnNode n : method.instructions) {
            if (n instanceof TypeInsnNode t && t.getOpcode() == NEW && internalType.equals(t.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsCall(MethodNode method, String owner, String name) {
        for (AbstractInsnNode n : method.instructions) {
            if (n instanceof MethodInsnNode m && owner.equals(m.owner) && name.equals(m.name)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }

    private static boolean hasAnnotation(java.util.List<org.objectweb.asm.tree.AnnotationNode> anns, String desc) {
        if (anns == null) return false;
        for (var a : anns) {
            if (desc.equals(a.desc)) return true;
        }
        return false;
    }

    private static ClassNode readClassResource(String resource) throws IOException {
        try (InputStream stream = ChunkWorkerZeroAllocSmokeTest.class.getResourceAsStream(resource)) {
            check(stream != null, "Missing class resource: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    private static ClassNode readClassFromLoader(ClassLoader loader, String resource) throws IOException {
        try (InputStream stream = loader.getResourceAsStream(resource)) {
            check(stream != null, "Missing class resource in loader: " + resource);
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    // -------------------------------------------------------------------------
    // Fixture Helpers
    // -------------------------------------------------------------------------

    private static BiomeSlice createFakeUniformBiomeSlice(Holder<Biome>[] ref) throws Exception {
        FakeBiomeSlice slice = (FakeBiomeSlice) UNSAFE.allocateInstance(FakeBiomeSlice.class);
        slice.ref = ref;
        return slice;
    }

    public static final class LionfishTestListener {
        private final RenderType override;

        public LionfishTestListener(RenderType override) {
            this.override = override;
        }

        @SubscribeEvent
        public void onFluid(EventGetFluidRenderType event) {
            event.setRenderType(override);
            event.setResult(Event.Result.ALLOW);
        }
    }

    private static final class FakeBiomeSlice extends BiomeSlice implements UniformBiomeSliceAccess {
        Holder<Biome>[] ref;

        @Override
        public Holder<Biome> stannum$getUniformBiome() {
            return ref[0];
        }
    }

    private static Biome fakeBiome(BiomeSpecialEffects.GrassColorModifier modifier) throws Exception {
        BiomeSpecialEffects effects = (BiomeSpecialEffects) UNSAFE.allocateInstance(BiomeSpecialEffects.class);
        for (Field f : BiomeSpecialEffects.class.getDeclaredFields()) {
            if (f.getType() == BiomeSpecialEffects.GrassColorModifier.class) {
                f.setAccessible(true);
                f.set(effects, modifier);
            }
        }
        Biome biome = (Biome) UNSAFE.allocateInstance(Biome.class);
        field(Biome.class, "f_47443_").set(biome, effects);
        return biome;
    }

    private static Biome fakeColoredBiome(int grassRgb, int foliageRgb) throws Exception {
        BiomeSpecialEffects effects = (BiomeSpecialEffects) UNSAFE.allocateInstance(BiomeSpecialEffects.class);
        for (Field f : BiomeSpecialEffects.class.getDeclaredFields()) {
            if (f.getType() == BiomeSpecialEffects.GrassColorModifier.class) {
                f.setAccessible(true);
                f.set(effects, BiomeSpecialEffects.GrassColorModifier.NONE);
            } else if ("f_47931_".equals(f.getName())) { // foliageColorOverride
                f.setAccessible(true);
                f.set(effects, java.util.Optional.of(foliageRgb));
            } else if ("f_47932_".equals(f.getName())) { // grassColorOverride
                f.setAccessible(true);
                f.set(effects, java.util.Optional.of(grassRgb));
            }
        }
        Biome biome = (Biome) UNSAFE.allocateInstance(Biome.class);
        field(Biome.class, "f_47443_").set(biome, effects);
        return biome;
    }

    private static BlockState fakeBlockState(Block block, boolean air) throws Exception {
        BlockState state = (BlockState) UNSAFE.allocateInstance(BlockState.class);
        Field ownerField = StateHolder.class.getDeclaredField("f_61112_");
        Field airField = BlockBehaviour.BlockStateBase.class.getDeclaredField("f_60596_");
        UNSAFE.putObject(state, UNSAFE.objectFieldOffset(ownerField), block);
        UNSAFE.putBoolean(state, UNSAFE.objectFieldOffset(airField), air);
        return state;
    }

    private static FluidState fakeFluidState(Fluid fluid) throws Exception {
        FluidState state = (FluidState) UNSAFE.allocateInstance(FluidState.class);
        Field ownerField = StateHolder.class.getDeclaredField("f_61112_");
        UNSAFE.putObject(state, UNSAFE.objectFieldOffset(ownerField), fluid);
        return state;
    }

    private static void widenForgeAtClass(String hostClassName, String targetClassName) throws Exception {
        ClassLoader loader = ChunkWorkerZeroAllocSmokeTest.class.getClassLoader();
        String res = targetClassName.replace('.', '/') + ".class";
        byte[] raw;
        try (InputStream in = loader.getResourceAsStream(res)) {
            if (in == null) return;
            raw = in.readAllBytes();
        }
        ClassNode cn = new ClassNode();
        new ClassReader(raw).accept(cn, 0);
        if ((cn.access & ACC_PUBLIC) != 0) return;
        cn.access = (cn.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
        for (MethodNode mn : cn.methods) {
            mn.access = (mn.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
        }
        for (var inner : cn.innerClasses) {
            if (inner.name.equals(cn.name)) {
                inner.access = (inner.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
            }
        }
        ClassWriter cw = new ClassWriter(0);
        cn.accept(cw);
        Class<?> host = Class.forName(hostClassName, false, loader);
        MethodHandles.privateLookupIn(host, MethodHandles.lookup()).defineClass(cw.toByteArray());
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Class<?> cur = owner;
        while (cur != null && cur != Object.class) {
            try {
                Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        throw new NoSuchFieldException(owner.getName() + "." + name);
    }

    private static void setStaticField(Class<?> owner, String name, Object value) throws Exception {
        Field f = owner.getDeclaredField(name);
        UNSAFE.putObject(UNSAFE.staticFieldBase(f), UNSAFE.staticFieldOffset(f), value);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class UnsafeBridge {
        private final Object instance;
        private final Method allocateInstance;
        private final Method objectFieldOffset;
        private final Method staticFieldBase;
        private final Method staticFieldOffset;
        private final Method putObject;
        private final Method putBoolean;

        private UnsafeBridge(Object instance, Class<?> type) throws ReflectiveOperationException {
            this.instance = instance;
            this.allocateInstance = type.getMethod("allocateInstance", Class.class);
            this.objectFieldOffset = type.getMethod("objectFieldOffset", Field.class);
            this.staticFieldBase = type.getMethod("staticFieldBase", Field.class);
            this.staticFieldOffset = type.getMethod("staticFieldOffset", Field.class);
            this.putObject = type.getMethod("putObject", Object.class, long.class, Object.class);
            this.putBoolean = type.getMethod("putBoolean", Object.class, long.class, boolean.class);
        }

        static UnsafeBridge resolve() {
            try {
                Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
                Field f = unsafeType.getDeclaredField("theUnsafe");
                f.setAccessible(true);
                return new UnsafeBridge(f.get(null), unsafeType);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }

        Object allocateInstance(Class<?> cls) throws Exception {
            return allocateInstance.invoke(instance, cls);
        }

        long objectFieldOffset(Field f) throws Exception {
            return (Long) objectFieldOffset.invoke(instance, f);
        }

        Object staticFieldBase(Field f) throws Exception {
            return staticFieldBase.invoke(instance, f);
        }

        long staticFieldOffset(Field f) throws Exception {
            return (Long) staticFieldOffset.invoke(instance, f);
        }

        void putObject(Object target, long offset, Object value) throws Exception {
            putObject.invoke(instance, target, offset, value);
        }

        void putBoolean(Object target, long offset, boolean value) throws Exception {
            putBoolean.invoke(instance, target, offset, value);
        }
    }
}
