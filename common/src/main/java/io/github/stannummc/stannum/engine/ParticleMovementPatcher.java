package io.github.stannummc.stannum.engine;

import java.util.List;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class ParticleMovementPatcher {
    static final String OWNER = "net/minecraft/client/particle/Particle";
    private static final String GROUND = "f_107218_";
    private static final String X_SPEED = "f_107215_";
    private static final String Z_SPEED = "f_107217_";

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(OWNER.replace('/', '.'), "m_6257_", "(DDD)V", m -> tail(m) >= 0) != null;
    }

    private static int tail(MethodNode m) {
        if (!m.name.equals("m_6257_") || !m.desc.equals("(DDD)V")
                || m.tryCatchBlocks != null && !m.tryCatchBlocks.isEmpty()) return -1;
        var b = BytecodeInstructions.of(m);
        int i = b.code().length - 28;
        if (i < 0 || !b.matches(i, List.of(variable(ALOAD, 0), variable(DLOAD, 9), variable(DLOAD, 3),
                opcode(DCMPL), opcode(IFEQ))) || !b.jumpsTo(i + 4, i + 11)
                || !b.matches(i + 5, List.of(variable(DLOAD, 9), opcode(DCONST_0), opcode(DCMPG), opcode(IFGE)))
                || !b.jumpsTo(i + 8, i + 11) || !b.matches(i + 9, List.of(opcode(ICONST_1), opcode(GOTO)))
                || !b.jumpsTo(i + 10, i + 12) || !b.matches(i + 11, List.of(opcode(ICONST_0)))
                || !b.matches(i + 12, List.of(member(PUTFIELD, OWNER, GROUND, "Z")))
                || !speedBranch(b, i + 13, 7, 1, X_SPEED) || !speedBranch(b, i + 20, 11, 5, Z_SPEED)
                || b.code()[i + 27].getOpcode() != RETURN) return -1;
        for (int j = 0; j < i; j++) {
            var n = b.code()[j];
            if (n instanceof TableSwitchInsnNode || n instanceof LookupSwitchInsnNode) return -1;
            if (n instanceof JumpInsnNode jump) {
                int dest = b.labels().get(jump.label);
                if (dest > i && dest < i + 27) return -1;
            }
        }
        return i;
    }

    private static boolean speedBranch(BytecodeInstructions b, int i, int requested, int moved, String field) {
        return b.matches(i, List.of(variable(DLOAD, requested), variable(DLOAD, moved), opcode(DCMPL), opcode(IFEQ)))
                && b.jumpsTo(i + 3, i + 7)
                && b.matches(i + 4, List.of(variable(ALOAD, 0), opcode(DCONST_0), member(PUTFIELD, OWNER, field, "D")));
    }

    static boolean patch(ClassNode node) {
        for (MethodNode m : node.methods) {
            int i = tail(m);
            if (i < 0) continue;
            var code = BytecodeInstructions.of(m).code();
            var out = new InsnList();
            out.add(new VarInsnNode(ALOAD, 0));
            different(out, 9, 3);
            out.add(new VarInsnNode(DLOAD, 9));
            out.add(new InsnNode(DCONST_0));
            out.add(new InsnNode(DCMPG));
            signBit(out);
            out.add(new InsnNode(IAND));
            out.add(new FieldInsnNode(PUTFIELD, OWNER, GROUND, "Z"));
            m.instructions.insertBefore(code[i], out);
            // Keep the original conditional writes to horizontal velocity.
            for (var n = code[i]; n != code[i + 13]; ) {
                var next = n.getNext();
                if (n.getOpcode() >= 0 || n instanceof FrameNode) m.instructions.remove(n);
                n = next;
            }
            m.maxStack = Math.max(m.maxStack, 6);
            return true;
        }
        return false;
    }

    private static void different(InsnList out, int requested, int moved) {
        out.add(new VarInsnNode(DLOAD, requested));
        out.add(new VarInsnNode(DLOAD, moved));
        out.add(new InsnNode(DCMPL));
        out.add(new InsnNode(DUP));
        out.add(new InsnNode(INEG));
        out.add(new InsnNode(IOR));
        signBit(out);
    }

    private static void signBit(InsnList out) {
        out.add(new IntInsnNode(BIPUSH, 31));
        out.add(new InsnNode(IUSHR));
    }
}
