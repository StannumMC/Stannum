package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.EntitySectionRange;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class EntitySectionRangePatcher {
    private static final String OWNER = "net/minecraft/world/level/entity/EntitySectionStorage";
    private static final String SET = "it/unimi/dsi/fastutil/longs/LongSortedSet";
    private static final String TREE = "it/unimi/dsi/fastutil/longs/LongAVLTreeSet";
    private static final String ITERATOR = "Lit/unimi/dsi/fastutil/longs/LongBidirectionalIterator;";
    private static final String FIELD = "f_156853_";
    private static final String INIT = "(Ljava/lang/Class;Lit/unimi/dsi/fastutil/longs/Long2ObjectFunction;)V";
    private static final String QUERY =
            "(Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)V";

    static boolean matches(BytecodeProbe probe) {
        String target = OWNER.replace('/', '.');
        return probe.resolveMethod(target, "<init>", INIT, EntitySectionRangePatcher::initializesTree) != null
                && probe.resolveMethod(target, "m_188362_", QUERY, method -> rangeStart(method) >= 0) != null;
    }

    static boolean patch(ClassNode target) {
        if (!OWNER.equals(target.name) || target.methods.stream().noneMatch(EntitySectionRangePatcher::initializesTree)) {
            return false;
        }
        var write = member(PUTFIELD, OWNER, FIELD, "L" + SET + ";");
        int writes = 0;
        for (MethodNode method : target.methods) {
            for (var instruction : method.instructions) {
                if (write.test(instruction)) writes++;
            }
        }
        if (writes != 1) return false;
        for (MethodNode method : target.methods) {
            int i = rangeStart(method);
            if (i < 0) continue;
            var code = of(method).code();
            var exit = ((JumpInsnNode) code[i + 9]).label;
            method.instructions.set(code[i + 4], new MethodInsnNode(INVOKESTATIC,
                    EntitySectionRange.class.getName().replace('.', '/'), "iterator",
                    "(L" + SET + ";JJ)" + ITERATOR, false));
            method.instructions.remove(code[i + 5]);
            var bound = new InsnList();
            bound.add(new VarInsnNode(LLOAD, 16));
            // A packed section key carries its unsigned 22-bit X in the high bits.
            bound.add(new IntInsnNode(BIPUSH, 42));
            bound.add(new InsnNode(LUSHR));
            bound.add(new InsnNode(L2I));
            bound.add(new VarInsnNode(ILOAD, 10));
            bound.add(new LdcInsnNode(0x3fffff));
            bound.add(new InsnNode(IAND));
            bound.add(new JumpInsnNode(IF_ICMPNE, exit));
            method.instructions.insert(code[i + 12], bound);
            return true;
        }
        return false;
    }

    private static boolean initializesTree(MethodNode method) {
        return "<init>".equals(method.name) && INIT.equals(method.desc)
                && of(method).matches(7, List.of(variable(ALOAD, 0),
                n -> n instanceof TypeInsnNode type && type.getOpcode() == NEW && TREE.equals(type.desc),
                opcode(DUP), member(INVOKESPECIAL, TREE, "<init>", "()V"),
                member(PUTFIELD, OWNER, FIELD, "L" + SET + ";")));
    }

    private static int rangeStart(MethodNode method) {
        if (!"m_188362_".equals(method.name) || !QUERY.equals(method.desc) || !method.tryCatchBlocks.isEmpty()) return -1;
        var body = of(method);
        String iter = "it/unimi/dsi/fastutil/longs/LongIterator";
        var pack = member(INVOKESTATIC, "net/minecraft/core/SectionPos", "m_123209_", "(III)J");
        var bounds = List.of(variable(ILOAD, 10), opcode(ICONST_0), opcode(ICONST_0), pack, variable(LSTORE, 11),
                variable(ILOAD, 10), opcode(ICONST_M1), opcode(ICONST_M1), pack, variable(LSTORE, 13),
                variable(ALOAD, 0));
        var suffix = List.of(member(GETFIELD, OWNER, FIELD, "L" + SET + ";"),
                variable(LLOAD, 11), variable(LLOAD, 13), opcode(LCONST_1), opcode(LADD),
                member(INVOKEINTERFACE, SET, "subSet", "(JJ)L" + SET + ";"),
                member(INVOKEINTERFACE, SET, "iterator", "()" + ITERATOR),
                variable(ASTORE, 15));
        for (int i = 0; i < body.code().length; i++) {
            if (!body.matches(i, suffix) || !body.matches(i - 11, bounds)
                    || !body.matches(i + 8, List.of(variable(ALOAD, 15),
                    member(INVOKEINTERFACE, iter, "hasNext", "()Z"), opcode(IFEQ)))
                    || !body.matches(i + 11, List.of(variable(ALOAD, 15),
                    member(INVOKEINTERFACE, iter, "nextLong", "()J"), variable(LSTORE, 16)))) continue;
            var branch = (JumpInsnNode) body.code()[i + 10];
            Integer exit = body.labels().get(branch.label);
            if (exit != null && body.matches(exit, List.of(n -> n instanceof org.objectweb.asm.tree.IincInsnNode step
                    && step.var == 10 && step.incr == 1, opcode(GOTO)))) return i + 1;
        }
        return -1;
    }
}
