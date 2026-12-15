package io.github.stannummc.stannum.engine;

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
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class CollisionCursorPatcher {
    private static final String OWNER = "net/minecraft/core/Cursor3D";
    private static final String ADVANCE = "m_122304_";
    private static final String HELPER = "stannum$advanceCollisionCursor";
    private static final String WIDTH = "f_122289_";
    private static final String HEIGHT = "f_122290_";
    private static final String COUNT = "f_122292_";
    private static final String INDEX = "f_122293_";
    private static final String X = "f_122294_";
    private static final String Y = "f_122295_";
    private static final String Z = "f_122296_";

    static boolean matches(BytecodeProbe probe) {
        String name = OWNER.replace('/', '.');
        return probe.resolveMethod(name, ADVANCE, "()Z", CollisionCursorPatcher::isOriginal) != null;
    }

    static boolean patch(ClassNode target) {
        if (!OWNER.equals(target.name)) return false;
        MethodNode helper = target.methods.stream()
                .filter(m -> m.name.contains(HELPER) && m.desc.equals("()I")
                        && "io.github.stannummc.stannum.mixin.vanilla.CollisionCursorMixin".equals(mergedOwner(m)))
                .findFirst().orElse(null);
        if (helper == null) return false;
        for (MethodNode method : target.methods) {
            if (!isOriginal(method)) continue;
            var fallback = new LabelNode();
            var entry = new InsnList();
            entry.add(new VarInsnNode(ALOAD, 0));
            entry.add(new MethodInsnNode(INVOKESPECIAL, OWNER, helper.name, "()I", false));
            entry.add(new InsnNode(DUP));
            entry.add(new JumpInsnNode(IFLT, fallback));
            entry.add(new InsnNode(IRETURN));
            entry.add(fallback);
            entry.add(new FrameNode(F_NEW, 1, new Object[] { OWNER }, 1, new Object[] { INTEGER }));
            entry.add(new InsnNode(POP));
            method.instructions.insert(entry);
            return true;
        }
        return false;
    }

    private static boolean isOriginal(MethodNode method) {
        if (!method.name.equals(ADVANCE) || !method.desc.equals("()Z")
                || !method.tryCatchBlocks.isEmpty()) return false;
        var body = of(method);
        return body.code().length == 40
                && body.matches(0, List.of(variable(ALOAD, 0), read(INDEX),
                        variable(ALOAD, 0), read(COUNT), opcode(IF_ICMPNE)))
                && body.jumpsTo(4, 7)
                && body.matches(5, List.of(opcode(ICONST_0), opcode(IRETURN)))
                && body.matches(7, List.of(
                        variable(ALOAD, 0), variable(ALOAD, 0), read(INDEX), variable(ALOAD, 0), read(WIDTH),
                        opcode(IREM), write(X),
                        variable(ALOAD, 0), read(INDEX), variable(ALOAD, 0), read(WIDTH),
                        opcode(IDIV), variable(ISTORE, 1),
                        variable(ALOAD, 0), variable(ILOAD, 1), variable(ALOAD, 0), read(HEIGHT),
                        opcode(IREM), write(Y),
                        variable(ALOAD, 0), variable(ILOAD, 1), variable(ALOAD, 0), read(HEIGHT),
                        opcode(IDIV), write(Z),
                        variable(ALOAD, 0), opcode(DUP), read(INDEX), opcode(ICONST_1),
                        opcode(IADD), write(INDEX), opcode(ICONST_1), opcode(IRETURN)));
    }

    private static Predicate<AbstractInsnNode> read(String field) {
        return member(GETFIELD, OWNER, field, "I");
    }

    private static Predicate<AbstractInsnNode> write(String field) {
        return member(PUTFIELD, OWNER, field, "I");
    }
}
