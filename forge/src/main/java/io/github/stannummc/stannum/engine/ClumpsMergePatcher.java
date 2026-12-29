package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ClumpsMergePatcher {
    static final String SOURCE = "com.blamejared.clumps.mixin.MixinExperienceOrb";
    private static final String INTERFACE = "com/blamejared/clumps/helper/IClumpedOrb";
    private static final String ORB = "net/minecraft/world/entity/ExperienceOrb";
    private static final String MERGE = "(L" + ORB + ";Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    private static final String AWARD = "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;"
            + "ILorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V";
    private static final String STREAM = "java/util/stream/Stream";
    private static final String FLATTEN = "(Ljava/util/Map;)Ljava/util/stream/Stream;";
    private static final String FUNCTION = "Ljava/util/function/Function;";

    private ClumpsMergePatcher() {}

    static boolean compatible(BytecodeProbe p) {
        var source = p.findClass(SOURCE);
        return Runtime.version().feature() == 17 && original(method(source, "merge", MERGE), "188b1fb92ad8dbb7da92cc2d")
                && original(method(source, "tryMergeToExisting", AWARD), "d7f37bcd6dbc43b88acc6f0b")
                && p.hasMethod(INTERFACE, "clumps$getClumpedMap", "()Ljava/util/Map;")
                && p.hasMethod(INTERFACE, "clumps$setClumpedMap", "(Ljava/util/Map;)V")
                && p.hasMethod(ORB, "m_147100_", "(L" + ORB + ";)V")
                && p.hasMethod(ORB, "m_147096_", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)Z");
    }

    static boolean patch(ClassNode node) {
        if (node == null || !ORB.equals(node.name) || !node.interfaces.contains(INTERFACE)) return false;
        MethodNode merge = null, award = null;
        for (var m : node.methods) {
            if (!SOURCE.equals(mergedOwner(m))) continue;
            if (m.name.endsWith("$merge") && MERGE.equals(m.desc)) {
                if (merge != null) return false;
                merge = m;
            } else if (m.name.endsWith("$tryMergeToExisting") && AWARD.equals(m.desc)) {
                if (award != null) return false;
                award = m;
            }
        }
        var first = collector(node, merge);
        var second = collector(node, award);
        if (first == null || second == null) return false;
        insert(merge, first);
        insert(award, second);
        return true;
    }

    private static AbstractInsnNode[] collector(ClassNode node, MethodNode m) {
        var start = uniqueCall(m, INVOKESTATIC, STREAM, "of", "([Ljava/lang/Object;)Ljava/util/stream/Stream;");
        if (start == null || !m.tryCatchBlocks.isEmpty()) return null;
        var body = of(m);
        int i = index(body.code(), start);
        if (!body.matches(i, List.of(opcode(INVOKESTATIC), opcode(INVOKEDYNAMIC),
                member(INVOKEINTERFACE, STREAM, "flatMap", "(" + FUNCTION + ")Ljava/util/stream/Stream;"),
                opcode(INVOKEDYNAMIC), opcode(INVOKEDYNAMIC), opcode(INVOKEDYNAMIC),
                member(INVOKESTATIC, "java/util/stream/Collectors", "toMap",
                        "(" + FUNCTION + FUNCTION + "Ljava/util/function/BinaryOperator;)Ljava/util/stream/Collector;"),
                member(INVOKEINTERFACE, STREAM, "collect", "(Ljava/util/stream/Collector;)Ljava/lang/Object;"),
                GameplayMixinModules.type(CHECKCAST, "java/util/Map")))) return null;
        var code = body.code();
        var flatten = handle(code[i + 1]);
        if (flatten == null || !flatten.getOwner().equals(ORB) || !flatten.getDesc().equals(FLATTEN)
                || flatten.getTag() != H_INVOKESTATIC) return null;
        var entries = method(node, flatten.getName(), FLATTEN);
        if (entries == null || !SOURCE.equals(mergedOwner(entries))) return null;
        var f = of(entries);
        if (f.code().length != 4 || !f.matches(0, List.of(variable(ALOAD, 0),
                member(INVOKEINTERFACE, "java/util/Map", "entrySet", "()Ljava/util/Set;"),
                member(INVOKEINTERFACE, "java/util/Set", "stream", "()Ljava/util/stream/Stream;"), opcode(ARETURN)))) return null;
        if (!new Handle(H_INVOKEINTERFACE, "java/util/Map$Entry", "getKey", "()Ljava/lang/Object;", true).equals(handle(code[i + 3]))
                || !new Handle(H_INVOKEINTERFACE, "java/util/Map$Entry", "getValue", "()Ljava/lang/Object;", true).equals(handle(code[i + 4]))
                || !new Handle(H_INVOKESTATIC, "java/lang/Integer", "sum", "(II)I", false).equals(handle(code[i + 5]))) return null;
        return new AbstractInsnNode[]{start, code[i + 8]};
    }

    private static Handle handle(AbstractInsnNode insn) {
        if (!(insn instanceof InvokeDynamicInsnNode call) || !LAMBDA_METAFACTORY.equals(call.bsm)
                || call.bsmArgs.length != 3 || !(call.bsmArgs[1] instanceof Handle h)) return null;
        return h;
    }

    private static void insert(MethodNode m, AbstractInsnNode[] range) {
        var fast = new InsnList();
        var fallback = new LabelNode();
        var ready = new LabelNode();
        fast.add(new InsnNode(DUP));
        fast.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/ClumpedExperience", "merge",
                "([Ljava/lang/Object;)Ljava/util/Map;", false));
        fast.add(new InsnNode(DUP));
        fast.add(new JumpInsnNode(IFNULL, fallback));
        fast.add(new InsnNode(SWAP));
        fast.add(new InsnNode(POP));
        fast.add(new JumpInsnNode(GOTO, ready));
        fast.add(fallback);
        fast.add(new InsnNode(POP));
        m.instructions.insertBefore(range[0], fast);
        m.instructions.insertBefore(range[1], ready);
    }
}
