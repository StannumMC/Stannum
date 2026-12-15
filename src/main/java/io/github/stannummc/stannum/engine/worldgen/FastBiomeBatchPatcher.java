package io.github.stannummc.stannum.engine.worldgen;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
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
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * Bytecode contract verifier and zero-CallbackInfo ASM patcher for {@code noise_boost}'s
 * {@code FastWorldgen.populateBiomes} and {@code FastBiomeGen.populateBiomes}.
 */
public final class FastBiomeBatchPatcher {
    public static final String PROPERTY = "stannum.fastBiomeBatchNoise";
    public static final String MIXIN = "io.github.stannummc.stannum.mixin.noiseboost.FastBiomeBatchMixin";
    public static final String FAST_WORLDGEN = "cn.star.noise_boost.noise.FastWorldgen";
    public static final String FAST_BIOME_GEN = "cn.star.noise_boost.noise.FastBiomeGen";

    private static final String FAST_WORLDGEN_INTERNAL = FAST_WORLDGEN.replace('.', '/');
    private static final String FAST_BIOME_GEN_INTERNAL = FAST_BIOME_GEN.replace('.', '/');
    private static final String HELPER = "io/github/stannummc/stannum/compat/FastBiomeBatchCompat";

    private static final String CHUNK_ACCESS_INTERNAL = "net/minecraft/world/level/chunk/ChunkAccess";
    private static final String CHUNK_ACCESS_DESC = "L" + CHUNK_ACCESS_INTERNAL + ";";
    private static final String SECTION_DESC = "Lnet/minecraft/world/level/chunk/LevelChunkSection;";
    private static final String BIOME_RESOLVER_DESC = "Lnet/minecraft/world/level/biome/BiomeResolver;";
    private static final String PARAM_LIST_DESC = "Lnet/minecraft/world/level/biome/Climate$ParameterList;";
    private static final String SAMPLER_DESC = "Lnet/minecraft/world/level/biome/Climate$Sampler;";
    private static final String HOLDER_ARRAY_DESC = "[Lnet/minecraft/core/Holder;";

    private static final String POPULATE_METHOD = "populateBiomes";
    private static final String CHUNK_RESOLVER_DESC =
            "(" + CHUNK_ACCESS_DESC + BIOME_RESOLVER_DESC + SAMPLER_DESC + ")V";
    private static final String CHUNK_PARAMS_DESC =
            "(" + CHUNK_ACCESS_DESC + PARAM_LIST_DESC + SAMPLER_DESC + ")V";
    private static final String SECTION_RESOLVER_DESC =
            "(" + SECTION_DESC + BIOME_RESOLVER_DESC + SAMPLER_DESC + "III" + HOLDER_ARRAY_DESC + "[B)V";

    private static final String HELPER_CHUNK_RESOLVER_DESC =
            "(" + CHUNK_ACCESS_DESC + BIOME_RESOLVER_DESC + SAMPLER_DESC + ")Z";
    private static final String HELPER_CHUNK_PARAMS_DESC =
            "(" + CHUNK_ACCESS_DESC + PARAM_LIST_DESC + SAMPLER_DESC + ")Z";
    private static final String HELPER_SECTION_RESOLVER_DESC =
            "(" + SECTION_DESC + BIOME_RESOLVER_DESC + SAMPLER_DESC + "III" + HOLDER_ARRAY_DESC + "[B)Z";

    private FastBiomeBatchPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return probe.hasMethod("net.minecraft.world.level.biome.Climate$Sampler", "f_207845_",
                        "()Lnet/minecraft/world/level/levelgen/DensityFunction;")
                && probe.hasMethod("net.minecraft.world.level.biome.Climate$Sampler", "f_207850_",
                        "()Lnet/minecraft/world/level/levelgen/DensityFunction;")
                && matchesFastWorldgen(probe.findClass(FAST_WORLDGEN))
                && matchesFastBiomeGen(probe.findClass(FAST_BIOME_GEN));
    }

    public static boolean matchesFastWorldgen(ClassNode node) {
        if (node == null || !FAST_WORLDGEN_INTERNAL.equals(node.name)) {
            return false;
        }
        MethodNode byResolver = findStaticMethod(node, POPULATE_METHOD, CHUNK_RESOLVER_DESC);
        MethodNode byParams = findStaticMethod(node, POPULATE_METHOD, CHUNK_PARAMS_DESC);
        return matchesWorldgenPopulate(byResolver, "tryPopulateChunkBiomes")
                && matchesWorldgenPopulate(byParams, "tryPopulateChunkBiomesWithParams");
    }

    public static boolean matchesFastBiomeGen(ClassNode node) {
        if (node == null || !FAST_BIOME_GEN_INTERNAL.equals(node.name)) {
            return false;
        }
        MethodNode byResolver = findStaticMethod(node, POPULATE_METHOD, SECTION_RESOLVER_DESC);
        if (byResolver == null || !byResolver.tryCatchBlocks.isEmpty()) {
            return false;
        }
        if (callsHelper(byResolver, "tryPopulateSectionBiomes")) {
            return true;
        }
        return callsMethod(byResolver, "net/minecraft/world/level/biome/BiomeResolver",
                        "m_203407_", "(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;")
                && callsMethod(byResolver, FAST_BIOME_GEN_INTERNAL,
                        "storeBiomes", "(" + SECTION_DESC + HOLDER_ARRAY_DESC + "[BI)V");
    }

    public static boolean patch(String targetClassName, ClassNode target) {
        if (target == null || targetClassName == null) {
            return false;
        }
        return switch (targetClassName) {
            case FAST_WORLDGEN -> patchFastWorldgen(target);
            case FAST_BIOME_GEN -> patchFastBiomeGen(target);
            default -> false;
        };
    }

    public static boolean patchFastWorldgen(ClassNode target) {
        if (!matchesFastWorldgen(target)) {
            return false;
        }
        MethodNode byResolver = findStaticMethod(target, POPULATE_METHOD, CHUNK_RESOLVER_DESC);
        MethodNode byParams = findStaticMethod(target, POPULATE_METHOD, CHUNK_PARAMS_DESC);
        boolean ok1 = installThreeArgPrefix(byResolver, "tryPopulateChunkBiomes", HELPER_CHUNK_RESOLVER_DESC);
        boolean ok2 = installThreeArgPrefix(byParams, "tryPopulateChunkBiomesWithParams", HELPER_CHUNK_PARAMS_DESC);
        return ok1 && ok2;
    }

    public static boolean patchFastBiomeGen(ClassNode target) {
        if (!matchesFastBiomeGen(target)) {
            return false;
        }
        MethodNode byResolver = findStaticMethod(target, POPULATE_METHOD, SECTION_RESOLVER_DESC);
        if (byResolver == null) {
            return false;
        }
        if (callsHelper(byResolver, "tryPopulateSectionBiomes")) {
            return true;
        }
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 2));
        prefix.add(new VarInsnNode(ILOAD, 3));
        prefix.add(new VarInsnNode(ILOAD, 4));
        prefix.add(new VarInsnNode(ILOAD, 5));
        prefix.add(new VarInsnNode(ALOAD, 6));
        prefix.add(new VarInsnNode(ALOAD, 7));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryPopulateSectionBiomes",
                HELPER_SECTION_RESOLVER_DESC, false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        byResolver.instructions.insert(prefix);
        byResolver.maxStack = Math.max(byResolver.maxStack, 8);
        return true;
    }

    private static boolean matchesWorldgenPopulate(MethodNode method, String helperMethod) {
        if (method == null || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        if (callsHelper(method, helperMethod)) {
            return true;
        }
        var body = BytecodeInstructions.of(method);
        return body.matches(0, List.of(
                variable(ALOAD, 0),
                member(INVOKEVIRTUAL, CHUNK_ACCESS_INTERNAL, "m_7697_", "()Lnet/minecraft/world/level/ChunkPos;")))
                && callsOwner(method, FAST_BIOME_GEN_INTERNAL, POPULATE_METHOD);
    }

    private static boolean installThreeArgPrefix(MethodNode method, String helperMethod, String helperDesc) {
        if (method == null) {
            return false;
        }
        if (callsHelper(method, helperMethod)) {
            return true;
        }
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 2));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, helperMethod, helperDesc, false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        method.instructions.insert(prefix);
        method.maxStack = Math.max(method.maxStack, 3);
        return true;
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

    private static boolean callsOwner(MethodNode method, String owner, String name) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call && owner.equals(call.owner) && name.equals(call.name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean callsMethod(MethodNode method, String owner, String name, String desc) {
        if (method == null || method.instructions == null) {
            return false;
        }
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call
                    && owner.equals(call.owner)
                    && name.equals(call.name)
                    && desc.equals(call.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findStaticMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) {
            return null;
        }
        for (MethodNode method : node.methods) {
            if ((method.access & ACC_STATIC) != 0 && name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
