package io.github.stannummc.stannum.engine.worldgen;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * Bytecode verifier and zero-CallbackInfo ASM patcher for batch worldgen noise evaluation
 * ({@code BlendedNoise}, {@code DensityFunctions$Noise}, {@code ShiftedNoise}, {@code ShiftA},
 * {@code ShiftB}, {@code Shift}, {@code WeirdScaledSampler}, composite propagation nodes
 * {@code Ap2}, {@code RangeChoice}, {@code Spline}, and {@code NoiseChunk} caches
 * {@code FlatCache}, {@code CacheOnce}, {@code CacheAllInCell}).
 */
public final class BatchNoisePatcher {
    public static final String PROPERTY = "stannum.batchNoise";
    public static final String MIXIN = "io.github.stannummc.stannum.mixin.vanilla.BatchNoiseMixin";
    public static final String CHUNK_ACCESS_MIXIN = "io.github.stannummc.stannum.mixin.vanilla.BatchNoiseChunkAccessMixin";
    public static final String SLICE_ACCESS_MIXIN = "io.github.stannummc.stannum.mixin.vanilla.BatchNoiseSliceProviderMixin";

    public static final String BLENDED_NOISE = "net.minecraft.world.level.levelgen.synth.BlendedNoise";
    public static final String DF_NOISE = "net.minecraft.world.level.levelgen.DensityFunctions$Noise";
    public static final String DF_SHIFTED = "net.minecraft.world.level.levelgen.DensityFunctions$ShiftedNoise";
    public static final String DF_SHIFT_A = "net.minecraft.world.level.levelgen.DensityFunctions$ShiftA";
    public static final String DF_SHIFT_B = "net.minecraft.world.level.levelgen.DensityFunctions$ShiftB";
    public static final String DF_SHIFT = "net.minecraft.world.level.levelgen.DensityFunctions$Shift";
    public static final String DF_WEIRD = "net.minecraft.world.level.levelgen.DensityFunctions$WeirdScaledSampler";
    public static final String DF_AP2 = "net.minecraft.world.level.levelgen.DensityFunctions$Ap2";
    public static final String DF_RANGE_CHOICE = "net.minecraft.world.level.levelgen.DensityFunctions$RangeChoice";
    public static final String DF_SPLINE = "net.minecraft.world.level.levelgen.DensityFunctions$Spline";
    public static final String FLAT_CACHE = "net.minecraft.world.level.levelgen.NoiseChunk$FlatCache";
    public static final String CACHE_2D = "net.minecraft.world.level.levelgen.NoiseChunk$Cache2D";
    public static final String CACHE_ONCE = "net.minecraft.world.level.levelgen.NoiseChunk$CacheOnce";
    public static final String CACHE_ALL_IN_CELL = "net.minecraft.world.level.levelgen.NoiseChunk$CacheAllInCell";
    public static final String NOISE_CHUNK = "net.minecraft.world.level.levelgen.NoiseChunk";
    public static final String NOISE_CHUNK_SLICE = "net.minecraft.world.level.levelgen.NoiseChunk$1";

    private static final String HELPER = "io/github/stannummc/stannum/compat/BatchNoiseCompat";
    private static final String MEMO_2D_INTERNAL = "io/github/stannummc/stannum/compat/BatchNoiseCompat$Memo2D";
    private static final String MEMO_2D_DESC = "L" + MEMO_2D_INTERNAL + ";";
    private static final String MEMO_FIELD_NAME = "stannum$missMemo";
    private static final String NOISE_CHUNK_DESC = "Lnet/minecraft/world/level/levelgen/NoiseChunk;";
    private static final String DF_INTERNAL = "net/minecraft/world/level/levelgen/DensityFunction";
    private static final String DF_DESC = "L" + DF_INTERNAL + ";";
    private static final String FUNCTION_CONTEXT_INTERNAL = "net/minecraft/world/level/levelgen/DensityFunction$FunctionContext";
    private static final String FUNCTION_CONTEXT_DESC = "L" + FUNCTION_CONTEXT_INTERNAL + ";";
    private static final String CHUNK_POS_INTERNAL = "net/minecraft/world/level/ChunkPos";
    private static final String FLAT_CACHE_INTERNAL = "net/minecraft/world/level/levelgen/NoiseChunk$FlatCache";
    private static final String CACHE_2D_INTERNAL = "net/minecraft/world/level/levelgen/NoiseChunk$Cache2D";
    private static final String HOLDER_DESC = "Lnet/minecraft/world/level/levelgen/DensityFunction$NoiseHolder;";
    private static final String PROVIDER_DESC = "Lnet/minecraft/world/level/levelgen/DensityFunction$ContextProvider;";
    private static final String AP2_TYPE_DESC =
            "Lnet/minecraft/world/level/levelgen/DensityFunctions$TwoArgumentSimpleFunction$Type;";
    private static final String SPLINE_DESC = "Lnet/minecraft/world/level/levelgen/DensityFunctions$Spline;";
    private static final String CUBIC_SPLINE_DESC = "Lnet/minecraft/util/CubicSpline;";
    private static final String COMPUTE_METHOD = "m_207386_";
    private static final String COMPUTE_DESC = "(" + FUNCTION_CONTEXT_DESC + ")D";
    private static final String FILL_METHOD = "m_207362_";
    private static final String FILL_DESC = "([D" + PROVIDER_DESC + ")V";
    private static final String FLAT_INIT_DESC = "(" + NOISE_CHUNK_DESC + DF_DESC + "Z)V";
    private static final String RARITY_DESC =
            "Lnet/minecraft/world/level/levelgen/DensityFunctions$WeirdScaledSampler$RarityValueMapper;";
    private static final String TRANSFORMER_ITF =
            "net/minecraft/world/level/levelgen/DensityFunctions$TransformerWithContext";

    private BatchNoisePatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasField(NOISE_CHUNK, "f_188719_", "I")
                && probe.hasField(NOISE_CHUNK, "f_188720_", "I")
                && probe.hasField(NOISE_CHUNK, "f_188723_", "I")
                && probe.hasField(NOISE_CHUNK, "f_188724_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209169_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209170_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209171_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209150_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209151_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209152_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209153_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209154_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209155_", "I")
                && probe.hasField(NOISE_CHUNK, "f_209156_", "J")
                && probe.hasField(NOISE_CHUNK, "f_209157_", "J")
                && probe.hasField(NOISE_CHUNK, "f_209158_", "I")
                && probe.hasField(NOISE_CHUNK_SLICE, "f_209249_", NOISE_CHUNK_DESC)
                && probe.hasField("net.minecraft.world.level.levelgen.synth.NormalNoise", "f_75373_", "D")
                && probe.hasField("net.minecraft.world.level.levelgen.synth.NormalNoise", "f_75374_",
                        "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                && probe.hasField("net.minecraft.world.level.levelgen.synth.NormalNoise", "f_75375_",
                        "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                && probe.hasField("net.minecraft.world.level.levelgen.synth.PerlinNoise", "f_75390_",
                        "[Lnet/minecraft/world/level/levelgen/synth/ImprovedNoise;")
                && probe.hasField("net.minecraft.world.level.levelgen.synth.PerlinNoise", "f_75391_",
                        "Lit/unimi/dsi/fastutil/doubles/DoubleList;")
                && probe.hasField("net.minecraft.world.level.levelgen.synth.PerlinNoise", "f_75392_", "D")
                && probe.hasField("net.minecraft.world.level.levelgen.synth.PerlinNoise", "f_75393_", "D")
                && probe.hasField(BLENDED_NOISE, "f_164288_", "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                && probe.hasField(BLENDED_NOISE, "f_164289_", "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                && probe.hasField(BLENDED_NOISE, "f_164290_", "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                && probe.hasField(DF_NOISE, "f_208787_", HOLDER_DESC)
                && probe.hasField(DF_NOISE, "f_208788_", "D")
                && probe.hasField(DF_NOISE, "f_208789_", "D")
                && probe.hasField(DF_SHIFTED, "f_208924_", DF_DESC)
                && probe.hasField(DF_SHIFTED, "f_208925_", DF_DESC)
                && probe.hasField(DF_SHIFTED, "f_208926_", DF_DESC)
                && probe.hasField(DF_SHIFTED, "f_208927_", "D")
                && probe.hasField(DF_SHIFTED, "f_208928_", "D")
                && probe.hasField(DF_SHIFTED, "f_208930_", HOLDER_DESC)
                && probe.hasField(DF_SHIFT_A, "f_208877_", HOLDER_DESC)
                && probe.hasField(DF_SHIFT_B, "f_208897_", HOLDER_DESC)
                && probe.hasField(DF_SHIFT, "f_208857_", HOLDER_DESC)
                && probe.hasField(DF_WEIRD, "f_208425_", DF_DESC)
                && probe.hasField(DF_WEIRD, "f_208427_", HOLDER_DESC)
                && probe.hasField(DF_WEIRD, "f_208428_", RARITY_DESC)
                && probe.hasField(DF_AP2, "f_208397_", AP2_TYPE_DESC)
                && probe.hasField(DF_AP2, "f_208398_", DF_DESC)
                && probe.hasField(DF_AP2, "f_208399_", DF_DESC)
                && probe.hasField(DF_RANGE_CHOICE, "f_208823_", DF_DESC)
                && probe.hasField(DF_RANGE_CHOICE, "f_208824_", "D")
                && probe.hasField(DF_RANGE_CHOICE, "f_208825_", "D")
                && probe.hasField(DF_RANGE_CHOICE, "f_208826_", DF_DESC)
                && probe.hasField(DF_RANGE_CHOICE, "f_208827_", DF_DESC)
                && probe.hasField(DF_SPLINE, "f_211702_", CUBIC_SPLINE_DESC)
                && probe.hasField(CACHE_ONCE, "f_209309_", NOISE_CHUNK_DESC)
                && probe.hasField(CACHE_ONCE, "f_209310_", DF_DESC)
                && probe.hasField(CACHE_ONCE, "f_209312_", "J")
                && probe.hasField(CACHE_ONCE, "f_209314_", "[D")
                && probe.hasField(CACHE_ALL_IN_CELL, "f_209296_", NOISE_CHUNK_DESC)
                && probe.hasField(CACHE_ALL_IN_CELL, "f_209297_", DF_DESC)
                && matchesFlatCache(probe.findClass(FLAT_CACHE))
                && matchesCache2D(probe.findClass(CACHE_2D));
    }

    public static boolean matchesFlatCache(ClassNode flatCache) {
        if (flatCache == null
                || !hasField(flatCache, "f_209325_", NOISE_CHUNK_DESC)
                || !hasField(flatCache, "f_209326_", DF_DESC)
                || !hasField(flatCache, "f_209327_", "[[D")) {
            return false;
        }
        MethodNode init = findMethod(flatCache, "<init>", FLAT_INIT_DESC);
        return findFlatCacheLoopEntry(init) != null && matchesFlatCacheCompute(flatCache);
    }

    public static boolean matchesFlatCacheCompute(ClassNode flatCache) {
        if (flatCache == null || !hasField(flatCache, "f_209326_", DF_DESC)) {
            return false;
        }
        MethodNode compute = findMethod(flatCache, COMPUTE_METHOD, COMPUTE_DESC);
        if (compute == null) {
            return false;
        }
        return callsHelper(compute, "initMissMemo") || findFlatCacheComputeMiss(compute) != null;
    }

    public static boolean matchesCache2D(ClassNode cache2D) {
        if (cache2D == null
                || !hasField(cache2D, "f_209284_", DF_DESC)
                || !hasField(cache2D, "f_209285_", "J")
                || !hasField(cache2D, "f_209286_", "D")) {
            return false;
        }
        MethodNode compute = findMethod(cache2D, COMPUTE_METHOD, COMPUTE_DESC);
        if (compute == null) {
            return false;
        }
        return callsHelper(compute, "initMissMemoWithSeed") || findCache2DComputeMiss(compute) != null;
    }

    public static boolean patch(String targetClassName, ClassNode target) {
        if (target == null || targetClassName == null) {
            return false;
        }
        return switch (targetClassName) {
            case BLENDED_NOISE -> patchBlendedNoise(target);
            case DF_NOISE -> patchDensityNoise(target);
            case DF_SHIFTED -> patchShiftedNoise(target);
            case DF_SHIFT_A -> patchShiftNoise(target, "f_208877_", "tryFillShiftA");
            case DF_SHIFT_B -> patchShiftNoise(target, "f_208897_", "tryFillShiftB");
            case DF_SHIFT -> patchShiftNoise(target, "f_208857_", "tryFillShift");
            case DF_WEIRD -> patchWeirdScaled(target);
            case DF_AP2 -> patchAp2(target);
            case DF_RANGE_CHOICE -> patchRangeChoice(target);
            case DF_SPLINE -> patchSpline(target);
            case FLAT_CACHE -> patchFlatCache(target);
            case CACHE_2D -> patchCache2D(target);
            case CACHE_ONCE -> patchCacheOnce(target);
            case CACHE_ALL_IN_CELL -> patchCacheAllInCell(target);
            default -> false;
        };
    }

    public static boolean patchBlendedNoise(ClassNode target) {
        if (!hasField(target, "f_164288_", "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                || !hasField(target, "f_164289_", "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")
                || !hasField(target, "f_164290_", "Lnet/minecraft/world/level/levelgen/synth/PerlinNoise;")) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillBlended",
                "(Lnet/minecraft/world/level/levelgen/synth/BlendedNoise;[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 3, false);
    }

    public static boolean patchDensityNoise(ClassNode target) {
        if (!hasField(target, "f_208787_", HOLDER_DESC)
                || !hasField(target, "f_208788_", "D")
                || !hasField(target, "f_208789_", "D")) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208787_", HOLDER_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208788_", "D"));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208789_", "D"));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillNoise",
                "(" + HOLDER_DESC + "DD[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 7, false);
    }

    public static boolean patchShiftedNoise(ClassNode target) {
        if (!hasField(target, "f_208924_", DF_DESC)
                || !hasField(target, "f_208925_", DF_DESC)
                || !hasField(target, "f_208926_", DF_DESC)
                || !hasField(target, "f_208927_", "D")
                || !hasField(target, "f_208928_", "D")
                || !hasField(target, "f_208930_", HOLDER_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208924_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208925_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208926_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208927_", "D"));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208928_", "D"));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208930_", HOLDER_DESC));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillShiftedNoise",
                "(" + DF_DESC + DF_DESC + DF_DESC + "DD" + HOLDER_DESC + "[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 10, false);
    }

    public static boolean patchShiftNoise(ClassNode target, String holderField, String helperMethod) {
        if (!hasField(target, holderField, HOLDER_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, holderField, HOLDER_DESC));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, helperMethod,
                "(" + HOLDER_DESC + "[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 3, false);
    }

    public static boolean patchWeirdScaled(ClassNode target) {
        if (!hasField(target, "f_208425_", DF_DESC)
                || !hasField(target, "f_208427_", HOLDER_DESC)
                || !hasField(target, "f_208428_", RARITY_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208425_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208427_", HOLDER_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208428_", RARITY_DESC));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillWeirdScaled",
                "(" + DF_DESC + HOLDER_DESC + "Ljava/lang/Object;[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 5, true);
    }

    public static boolean patchAp2(ClassNode target) {
        if (!hasField(target, "f_208397_", AP2_TYPE_DESC)
                || !hasField(target, "f_208398_", DF_DESC)
                || !hasField(target, "f_208399_", DF_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208397_", AP2_TYPE_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208398_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208399_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillAp2",
                "(Ljava/lang/Object;" + DF_DESC + DF_DESC + "[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 5, false);
    }

    public static boolean patchRangeChoice(ClassNode target) {
        if (!hasField(target, "f_208823_", DF_DESC)
                || !hasField(target, "f_208824_", "D")
                || !hasField(target, "f_208825_", "D")
                || !hasField(target, "f_208826_", DF_DESC)
                || !hasField(target, "f_208827_", DF_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208823_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208824_", "D"));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208825_", "D"));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208826_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_208827_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillRangeChoice",
                "(" + DF_DESC + "DD" + DF_DESC + DF_DESC + "[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 9, false);
    }

    public static boolean patchSpline(ClassNode target) {
        if (!hasField(target, "f_211702_", CUBIC_SPLINE_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillSpline",
                "(" + SPLINE_DESC + "[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 3, false);
    }

    public static boolean patchCacheOnce(ClassNode target) {
        if (!hasField(target, "f_209309_", NOISE_CHUNK_DESC)
                || !hasField(target, "f_209310_", DF_DESC)
                || !hasField(target, "f_209312_", "J")
                || !hasField(target, "f_209314_", "[D")) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_209309_", NOISE_CHUNK_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_209310_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_209312_", "J"));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_209314_", "[D"));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillCacheOnce",
                "(" + NOISE_CHUNK_DESC + DF_DESC + "J[D[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 7, false);
    }

    public static boolean patchCacheAllInCell(ClassNode target) {
        if (!hasField(target, "f_209296_", NOISE_CHUNK_DESC)
                || !hasField(target, "f_209297_", DF_DESC)) {
            return false;
        }
        InsnList call = new InsnList();
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_209296_", NOISE_CHUNK_DESC));
        call.add(new VarInsnNode(ALOAD, 0));
        call.add(new FieldInsnNode(GETFIELD, target.name, "f_209297_", DF_DESC));
        call.add(new VarInsnNode(ALOAD, 1));
        call.add(new VarInsnNode(ALOAD, 2));
        call.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillCacheAllInCell",
                "(" + NOISE_CHUNK_DESC + DF_DESC + "[D" + PROVIDER_DESC + ")Z", false));
        return installFillArrayPrefix(target, call, 4, false);
    }

    public static boolean patchFlatCache(ClassNode target) {
        if (!hasField(target, "f_209325_", NOISE_CHUNK_DESC)
                || !hasField(target, "f_209326_", DF_DESC)
                || !hasField(target, "f_209327_", "[[D")) {
            return false;
        }
        MethodNode init = findMethod(target, "<init>", FLAT_INIT_DESC);
        boolean initOk;
        if (callsHelper(init, "tryFillFlatCache")) {
            initOk = true;
        } else {
            FlatCacheHook hook = findFlatCacheLoopEntry(init);
            if (init == null || hook == null) {
                return false;
            }
            // Jump to the same label as `if (!shouldFill)` so any other mod's @At("RETURN") injection still runs!
            InsnList fastPath = new InsnList();
            fastPath.add(new VarInsnNode(ALOAD, 1));
            fastPath.add(new VarInsnNode(ALOAD, 2));
            fastPath.add(new VarInsnNode(ALOAD, 0));
            fastPath.add(new FieldInsnNode(GETFIELD, target.name, "f_209327_", "[[D"));
            fastPath.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillFlatCache",
                    "(" + NOISE_CHUNK_DESC + DF_DESC + "[[D)Z", false));
            fastPath.add(new JumpInsnNode(IFNE, hook.afterLoopLabel));
            init.instructions.insertBefore(hook.loopInitInsn, fastPath);
            init.maxStack = Math.max(init.maxStack, 4);
            initOk = true;
        }

        InsnList fillCall = new InsnList();
        fillCall.add(new VarInsnNode(ALOAD, 0));
        fillCall.add(new FieldInsnNode(GETFIELD, target.name, "f_209325_", NOISE_CHUNK_DESC));
        fillCall.add(new VarInsnNode(ALOAD, 0));
        fillCall.add(new FieldInsnNode(GETFIELD, target.name, "f_209326_", DF_DESC));
        fillCall.add(new VarInsnNode(ALOAD, 0));
        fillCall.add(new FieldInsnNode(GETFIELD, target.name, "f_209327_", "[[D"));
        fillCall.add(new VarInsnNode(ALOAD, 1));
        fillCall.add(new VarInsnNode(ALOAD, 2));
        fillCall.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryFillFlatCacheArray",
                "(" + NOISE_CHUNK_DESC + DF_DESC + "[[D[D" + PROVIDER_DESC + ")Z", false));
        boolean fillOk = installFillArrayPrefix(target, fillCall, 5, false);
        boolean missMemoOk = patchFlatCacheCompute(target);
        return initOk && fillOk && missMemoOk;
    }

    public static boolean patchFlatCacheCompute(ClassNode target) {
        if (target == null || !hasField(target, "f_209326_", DF_DESC)) {
            return false;
        }
        MethodNode compute = findMethod(target, COMPUTE_METHOD, COMPUTE_DESC);
        if (compute == null) {
            return false;
        }
        if (callsHelper(compute, "initMissMemo")) {
            return true;
        }
        FlatCacheComputeMissHook hook = findFlatCacheComputeMiss(compute);
        if (hook == null) {
            return false;
        }
        ensureMemoField(target);

        LabelNode haveMemo = new LabelNode();
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, MEMO_FIELD_NAME, MEMO_2D_DESC));
        replacement.add(new InsnNode(DUP));
        replacement.add(new JumpInsnNode(IFNONNULL, haveMemo));
        replacement.add(new InsnNode(POP));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209326_", DF_DESC));
        replacement.add(new MethodInsnNode(INVOKESTATIC, HELPER, "initMissMemo",
                "(" + DF_DESC + ")" + MEMO_2D_DESC, false));
        replacement.add(new InsnNode(DUP));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new InsnNode(SWAP));
        replacement.add(new FieldInsnNode(PUTFIELD, target.name, MEMO_FIELD_NAME, MEMO_2D_DESC));
        replacement.add(haveMemo);
        replacement.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{MEMO_2D_INTERNAL}));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209326_", DF_DESC));
        replacement.add(new VarInsnNode(ALOAD, 1));
        replacement.add(new MethodInsnNode(INVOKEVIRTUAL, MEMO_2D_INTERNAL, "getOrCompute",
                "(" + DF_DESC + FUNCTION_CONTEXT_DESC + ")D", false));

        compute.instructions.insertBefore(hook.aload0, replacement);
        compute.instructions.remove(hook.aload0);
        compute.instructions.remove(hook.getFiller);
        compute.instructions.remove(hook.aload1);
        compute.instructions.remove(hook.invokeCompute);
        compute.maxStack = Math.max(compute.maxStack, 3);
        return true;
    }

    public static boolean patchCache2D(ClassNode target) {
        if (!matchesCache2D(target)) {
            return false;
        }
        MethodNode compute = findMethod(target, COMPUTE_METHOD, COMPUTE_DESC);
        if (compute == null) {
            return false;
        }
        if (callsHelper(compute, "initMissMemoWithSeed")) {
            return true;
        }
        Cache2DMissHook hook = findCache2DComputeMiss(compute);
        if (hook == null) {
            return false;
        }
        ensureMemoField(target);

        LabelNode initMemo = new LabelNode();
        LabelNode haveMemo = new LabelNode();
        LabelNode storeVal = new LabelNode();
        InsnList replacement = new InsnList();
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, MEMO_FIELD_NAME, MEMO_2D_DESC));
        replacement.add(new InsnNode(DUP));
        replacement.add(new JumpInsnNode(IFNONNULL, haveMemo));
        replacement.add(new InsnNode(POP));
        // Only allocate Memo2D once the 1-slot L1 cache is actually evicted (f_209285_ != INVALID_CHUNK_POS).
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209285_", "J"));
        replacement.add(new FieldInsnNode(GETSTATIC, CHUNK_POS_INTERNAL, "f_45577_", "J"));
        replacement.add(new InsnNode(LCMP));
        replacement.add(new JumpInsnNode(IFNE, initMemo));
        // Very first miss (prev == INVALID): zero-allocation vanilla path.
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new VarInsnNode(LLOAD, hook.posSlot));
        replacement.add(new FieldInsnNode(PUTFIELD, target.name, "f_209285_", "J"));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209284_", DF_DESC));
        replacement.add(new VarInsnNode(ALOAD, 1));
        replacement.add(new MethodInsnNode(INVOKEINTERFACE, DF_INTERNAL, COMPUTE_METHOD, COMPUTE_DESC, true));
        replacement.add(new JumpInsnNode(GOTO, storeVal));
        replacement.add(initMemo);
        replacement.add(new FrameNode(F_SAME, 0, null, 0, null));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209284_", DF_DESC));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209285_", "J"));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209286_", "D"));
        replacement.add(new MethodInsnNode(INVOKESTATIC, HELPER, "initMissMemoWithSeed",
                "(" + DF_DESC + "JD)" + MEMO_2D_DESC, false));
        replacement.add(new InsnNode(DUP));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new InsnNode(SWAP));
        replacement.add(new FieldInsnNode(PUTFIELD, target.name, MEMO_FIELD_NAME, MEMO_2D_DESC));
        replacement.add(haveMemo);
        replacement.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{MEMO_2D_INTERNAL}));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new VarInsnNode(LLOAD, hook.posSlot));
        replacement.add(new FieldInsnNode(PUTFIELD, target.name, "f_209285_", "J"));
        replacement.add(new VarInsnNode(ALOAD, 0));
        replacement.add(new FieldInsnNode(GETFIELD, target.name, "f_209284_", DF_DESC));
        replacement.add(new VarInsnNode(ALOAD, 1));
        replacement.add(new VarInsnNode(ILOAD, hook.xSlot));
        replacement.add(new VarInsnNode(ILOAD, hook.zSlot));
        replacement.add(new VarInsnNode(LLOAD, hook.posSlot));
        replacement.add(new MethodInsnNode(INVOKEVIRTUAL, MEMO_2D_INTERNAL, "getOrComputePos",
                "(" + DF_DESC + FUNCTION_CONTEXT_DESC + "IIJ)D", false));
        replacement.add(storeVal);
        replacement.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{DOUBLE}));

        compute.instructions.insertBefore(hook.missStart, replacement);
        for (AbstractInsnNode toRemove : hook.removedInsns) {
            compute.instructions.remove(toRemove);
        }
        compute.maxStack = Math.max(compute.maxStack, 7);
        return true;
    }

    private static void ensureMemoField(ClassNode target) {
        if (!hasField(target, MEMO_FIELD_NAME, MEMO_2D_DESC)) {
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, MEMO_FIELD_NAME, MEMO_2D_DESC, null, null));
        }
    }

    /**
     * Installs a zero-CallbackInfo prefix into {@code m_207362_([DContextProvider)V}. If the target class
     * relies on the interface default method (e.g. {@code BlendedNoise}, {@code ShiftA/B/Shift},
     * {@code WeirdScaledSampler}), creates the concrete override method whose fallback invokes the exact
     * original default body.
     */
    private static boolean installFillArrayPrefix(ClassNode target, InsnList predicateCall, int requiredStack,
                                                  boolean delegateTransformerDefault) {
        MethodNode existing = findMethod(target, FILL_METHOD, FILL_DESC);
        if (callsAnyHelper(existing)) {
            return true;
        }
        LabelNode fallback = new LabelNode();
        predicateCall.add(new JumpInsnNode(IFEQ, fallback));
        predicateCall.add(new InsnNode(RETURN));
        predicateCall.add(fallback);
        predicateCall.add(new FrameNode(F_SAME, 0, null, 0, null));

        if (existing != null) {
            existing.instructions.insert(predicateCall);
            existing.maxStack = Math.max(existing.maxStack, requiredStack);
            return true;
        }

        MethodNode created = new MethodNode(ACC_PUBLIC, FILL_METHOD, FILL_DESC, null, null);
        created.instructions.add(predicateCall);
        if (delegateTransformerDefault) {
            // Invoke TransformerWithContext.super.m_207362_(array, provider)
            created.instructions.add(new VarInsnNode(ALOAD, 0));
            created.instructions.add(new VarInsnNode(ALOAD, 1));
            created.instructions.add(new VarInsnNode(ALOAD, 2));
            created.instructions.add(new MethodInsnNode(INVOKESPECIAL, TRANSFORMER_ITF, FILL_METHOD, FILL_DESC, true));
        } else {
            // Exact SimpleFunction / ShiftNoise default: provider.m_207207_(array, this)
            created.instructions.add(new VarInsnNode(ALOAD, 2));
            created.instructions.add(new VarInsnNode(ALOAD, 1));
            created.instructions.add(new VarInsnNode(ALOAD, 0));
            created.instructions.add(new MethodInsnNode(INVOKEINTERFACE,
                    "net/minecraft/world/level/levelgen/DensityFunction$ContextProvider",
                    "m_207207_", "([D" + DF_DESC + ")V", true));
        }
        created.instructions.add(new InsnNode(RETURN));
        created.maxStack = Math.max(requiredStack, 3);
        created.maxLocals = 3;
        target.methods.add(created);
        return true;
    }

    private record FlatCacheHook(AbstractInsnNode loopInitInsn, LabelNode afterLoopLabel) {}

    private record FlatCacheComputeMissHook(
            AbstractInsnNode aload0,
            AbstractInsnNode getFiller,
            AbstractInsnNode aload1,
            AbstractInsnNode invokeCompute) {}

    private record Cache2DMissHook(
            int xSlot,
            int zSlot,
            int posSlot,
            AbstractInsnNode missStart,
            List<AbstractInsnNode> removedInsns) {}

    private static FlatCacheComputeMissHook findFlatCacheComputeMiss(MethodNode compute) {
        if (compute == null || !compute.tryCatchBlocks.isEmpty()) {
            return null;
        }
        var body = BytecodeInstructions.of(compute);
        var code = body.code();
        for (int i = 0; i + 4 < code.length; i++) {
            if (body.matches(i, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, FLAT_CACHE_INTERNAL, "f_209326_", DF_DESC),
                    variable(ALOAD, 1),
                    member(INVOKEINTERFACE, DF_INTERNAL, COMPUTE_METHOD, COMPUTE_DESC)))
                    // Both branches can share the return instruction. Only the miss path is replaced.
                    && code[i + 4].getOpcode() == DRETURN) {
                return new FlatCacheComputeMissHook(code[i], code[i + 1], code[i + 2], code[i + 3]);
            }
        }
        return null;
    }

    private static Cache2DMissHook findCache2DComputeMiss(MethodNode compute) {
        if (compute == null || !compute.tryCatchBlocks.isEmpty()) {
            return null;
        }
        var body = BytecodeInstructions.of(compute);
        var code = body.code();
        int xSlot = -1;
        int zSlot = -1;
        int posSlot = -1;
        LabelNode missLabel = null;
        for (int i = 0; i + 14 < code.length; i++) {
            if (body.matches(i, List.of(
                    variable(ALOAD, 1),
                    member(INVOKEINTERFACE, FUNCTION_CONTEXT_INTERNAL, "m_207115_", "()I"),
                    opcode(ISTORE),
                    variable(ALOAD, 1),
                    member(INVOKEINTERFACE, FUNCTION_CONTEXT_INTERNAL, "m_207113_", "()I"),
                    opcode(ISTORE),
                    opcode(ILOAD),
                    opcode(ILOAD),
                    member(INVOKESTATIC, CHUNK_POS_INTERNAL, "m_45589_", "(II)J"),
                    opcode(LSTORE),
                    variable(ALOAD, 0),
                    member(GETFIELD, CACHE_2D_INTERNAL, "f_209285_", "J"),
                    opcode(LLOAD),
                    opcode(LCMP),
                    opcode(IFNE)))) {
                int sx = ((VarInsnNode) code[i + 2]).var;
                int sz = ((VarInsnNode) code[i + 5]).var;
                int lx = ((VarInsnNode) code[i + 6]).var;
                int lz = ((VarInsnNode) code[i + 7]).var;
                int sp = ((VarInsnNode) code[i + 9]).var;
                int lp = ((VarInsnNode) code[i + 12]).var;
                if (sx == lx && sz == lz && sp == lp) {
                    xSlot = sx;
                    zSlot = sz;
                    posSlot = sp;
                    missLabel = ((JumpInsnNode) code[i + 14]).label;
                    break;
                }
            }
        }
        if (missLabel == null) {
            return null;
        }
        // Locate first real instruction after missLabel.
        AbstractInsnNode afterLabel = missLabel.getNext();
        while (afterLabel != null && afterLabel.getOpcode() < 0) {
            afterLabel = afterLabel.getNext();
        }
        if (afterLabel == null) {
            return null;
        }
        for (int i = 0; i + 12 < code.length; i++) {
            if (code[i] == afterLabel && body.matches(i, List.of(
                    variable(ALOAD, 0),
                    variable(LLOAD, posSlot),
                    member(PUTFIELD, CACHE_2D_INTERNAL, "f_209285_", "J"),
                    variable(ALOAD, 0),
                    member(GETFIELD, CACHE_2D_INTERNAL, "f_209284_", DF_DESC),
                    variable(ALOAD, 1),
                    member(INVOKEINTERFACE, DF_INTERNAL, COMPUTE_METHOD, COMPUTE_DESC),
                    opcode(DSTORE),
                    variable(ALOAD, 0),
                    opcode(DLOAD),
                    member(PUTFIELD, CACHE_2D_INTERNAL, "f_209286_", "D"),
                    opcode(DLOAD),
                    opcode(DRETURN)))) {
                int valSlot = ((VarInsnNode) code[i + 7]).var;
                if (((VarInsnNode) code[i + 9]).var == valSlot
                        && ((VarInsnNode) code[i + 11]).var == valSlot) {
                    return new Cache2DMissHook(xSlot, zSlot, posSlot, code[i],
                            List.of(code[i], code[i + 1], code[i + 2], code[i + 3], code[i + 4], code[i + 5], code[i + 6]));
                }
            }
        }
        return null;
    }

    private static FlatCacheHook findFlatCacheLoopEntry(MethodNode init) {
        if (init == null || !init.tryCatchBlocks.isEmpty()) {
            return null;
        }
        var body = BytecodeInstructions.of(init);
        var code = body.code();
        for (int i = 0; i + 4 < code.length; i++) {
            if (body.matches(i, List.of(
                            member(PUTFIELD, "net/minecraft/world/level/levelgen/NoiseChunk$FlatCache", "f_209327_", "[[D"),
                            variable(ILOAD, 3),
                            opcode(IFEQ)))
                    && body.matches(i + 3, List.of(
                            opcode(ICONST_0),
                            opcode(ISTORE)))) {
                JumpInsnNode ifeq = (JumpInsnNode) code[i + 2];
                return new FlatCacheHook(code[i + 3], ifeq.label);
            }
        }
        return null;
    }

    private static boolean callsHelper(MethodNode method, String name) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && HELPER.equals(call.owner) && name.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsAnyHelper(MethodNode method) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && HELPER.equals(call.owner)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node == null || node.fields == null) {
            return false;
        }
        for (var field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
