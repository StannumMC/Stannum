package io.github.stannummc.stannum.worldgen;

import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Identity-based {@link ResourceKey} predicate factory and post-apply bytecode rewriter for
 * {@code SurfaceRules$BiomeConditionSource} and {@code SurfaceRules$BiomeConditionSource$1BiomeCondition}.
 */
public final class SurfaceRuleBiomeConditionHelper {
    public static final String SOURCE_CLASS =
            "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource";
    public static final String CONDITION_CLASS =
            "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource$1BiomeCondition";
    public static final String EVAL_METHOD = "stannum$evalBiome";
    public static final String EVAL_DESC =
            "(Lnet/minecraft/core/Holder;Ljava/util/function/Predicate;)Z";

    private static final String HELPER_INTERNAL =
            "io/github/stannummc/stannum/worldgen/SurfaceRuleBiomeConditionHelper";

    private SurfaceRuleBiomeConditionHelper() {}

    public interface ConditionMemo {
        boolean stannum$evalBiome(Holder<Biome> holder, Predicate<ResourceKey<Biome>> predicate);
    }

    public static Predicate<ResourceKey<Biome>> createPredicate(List<ResourceKey<Biome>> biomes) {
        Objects.requireNonNull(biomes, "biomes");
        ReferenceOpenHashSet<ResourceKey<Biome>> unique = new ReferenceOpenHashSet<>(biomes.size());
        for (ResourceKey<Biome> key : biomes) {
            unique.add(Objects.requireNonNull(key, "biome key"));
        }
        int size = unique.size();
        if (size == 0) {
            return key -> {
                Objects.requireNonNull(key);
                return false;
            };
        }
        if (size == 1) {
            ResourceKey<Biome> single = unique.iterator().next();
            return key -> {
                Objects.requireNonNull(key);
                return key == single;
            };
        }
        if (size == 2) {
            var it = unique.iterator();
            ResourceKey<Biome> first = it.next();
            ResourceKey<Biome> second = it.next();
            return key -> {
                Objects.requireNonNull(key);
                return key == first || key == second;
            };
        }
        unique.trim();
        return key -> {
            Objects.requireNonNull(key);
            return unique.contains(key);
        };
    }

    public static int patchPostApply(String targetClassName, ClassNode targetClass) {
        if (targetClass == null || targetClass.methods == null) {
            return 0;
        }
        if (SOURCE_CLASS.equals(targetClassName)) {
            return patchBiomeConditionSource(targetClass);
        }
        if (CONDITION_CLASS.equals(targetClassName)) {
            return patchBiomeCondition(targetClass);
        }
        return 0;
    }

    public static int patchBiomeConditionSource(ClassNode sourceNode) {
        MethodNode init = findMethod(sourceNode, "<init>", "(Ljava/util/List;)V");
        if (init == null || init.instructions == null) {
            return 0;
        }
        for (AbstractInsnNode insn = init.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode copyCall
                    && copyCall.getOpcode() == Opcodes.INVOKESTATIC
                    && "java/util/Set".equals(copyCall.owner)
                    && "copyOf".equals(copyCall.name)
                    && "(Ljava/util/Collection;)Ljava/util/Set;".equals(copyCall.desc)) {
                AbstractInsnNode dup = nextReal(copyCall);
                AbstractInsnNode reqNonNull = nextReal(dup);
                AbstractInsnNode pop = nextReal(reqNonNull);
                AbstractInsnNode indy = nextReal(pop);
                if (dup != null && dup.getOpcode() == Opcodes.DUP
                        && reqNonNull instanceof MethodInsnNode reqCall
                        && reqCall.getOpcode() == Opcodes.INVOKESTATIC
                        && "java/util/Objects".equals(reqCall.owner)
                        && "requireNonNull".equals(reqCall.name)
                        && pop != null && pop.getOpcode() == Opcodes.POP
                        && indy instanceof InvokeDynamicInsnNode indyNode
                        && "(Ljava/util/Set;)Ljava/util/function/Predicate;".equals(indyNode.desc)) {
                    MethodInsnNode fastFactory = new MethodInsnNode(
                            Opcodes.INVOKESTATIC,
                            HELPER_INTERNAL,
                            "createPredicate",
                            "(Ljava/util/List;)Ljava/util/function/Predicate;",
                            false
                    );
                    init.instructions.set(copyCall, fastFactory);
                    init.instructions.remove(dup);
                    init.instructions.remove(reqNonNull);
                    init.instructions.remove(pop);
                    init.instructions.remove(indy);
                    return 1;
                }
            }
        }
        return 0;
    }

    public static int patchBiomeCondition(ClassNode conditionNode) {
        if (findMethod(conditionNode, EVAL_METHOD, EVAL_DESC) == null) {
            return 0;
        }
        MethodNode testMethod = findMethod(conditionNode, "m_183479_", "()Z");
        if (testMethod == null || testMethod.instructions == null || testMethod.instructions.size() == 0) {
            return 0;
        }
        MethodInsnNode holderIsCall = null;
        for (AbstractInsnNode insn = testMethod.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode call) {
                if (EVAL_METHOD.equals(call.name)) {
                    return 0;
                }
                if (call.getOpcode() == Opcodes.INVOKEINTERFACE
                        && "net/minecraft/core/Holder".equals(call.owner)
                        && "m_203425_".equals(call.name)
                        && "(Ljava/util/function/Predicate;)Z".equals(call.desc)) {
                    if (holderIsCall != null) {
                        return 0;
                    }
                    holderIsCall = call;
                }
            }
        }
        if (holderIsCall == null) {
            return 0;
        }
        InsnList pushThis = new InsnList();
        pushThis.add(new VarInsnNode(Opcodes.ALOAD, 0));
        testMethod.instructions.insert(pushThis);
        testMethod.instructions.set(holderIsCall, new MethodInsnNode(
                Opcodes.INVOKEVIRTUAL,
                conditionNode.name,
                EVAL_METHOD,
                EVAL_DESC,
                false
        ));
        testMethod.maxStack = Math.max(testMethod.maxStack, 3);
        return 1;
    }

    private static AbstractInsnNode nextReal(AbstractInsnNode node) {
        if (node == null) {
            return null;
        }
        AbstractInsnNode cur = node.getNext();
        while (cur != null && cur.getOpcode() < 0) {
            cur = cur.getNext();
        }
        return cur;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }
        return null;
    }
}
