package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class TamedAvoidGoalPatcher {
    static final String TARGET = "com.bobmowzie.mowziesmobs.server.ai.AvoidEntityIfNotTamedGoal";
    private static final String PARENT = "net/minecraft/world/entity/ai/goal/AvoidEntityGoal";
    private static final String TAMABLE = "net/minecraft/world/entity/TamableAnimal";
    private static final String METHOD = "m_8036_";
    private static final String DESC = "()Z";

    private TamedAvoidGoalPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, METHOD, DESC, TamedAvoidGoalPatcher::matchesBody) != null;
    }

    static boolean patch(ClassNode target) {
        for (MethodNode method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc) || !matchesBody(method)) continue;
            var code = BytecodeInstructions.of(method).code();
            method.instructions.remove(code[16]);
            method.instructions.remove(code[17]);
            InsnList earlyCheck = new InsnList();
            earlyCheck.add(code[16]);
            earlyCheck.add(code[17]);
            method.instructions.insertBefore(code[13], earlyCheck);
            return true;
        }
        return false;
    }

    private static boolean matchesBody(MethodNode method) {
        if (!method.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var mob = member(GETFIELD, TARGET, "f_25015_", "Lnet/minecraft/world/entity/PathfinderMob;");
        return code.length == 22
                && body.matches(0, List.of(variable(ALOAD, 0), mob, type(INSTANCEOF), opcode(IFEQ)))
                && body.matches(4, List.of(variable(ALOAD, 0), mob, type(CHECKCAST),
                        member(INVOKEVIRTUAL, TAMABLE, "m_21824_", DESC), opcode(IFEQ)))
                && body.matches(9, List.of(opcode(ICONST_1), opcode(GOTO)))
                && code[11].getOpcode() == ICONST_0
                && body.matches(12, List.of(variable(ISTORE, 1), variable(ALOAD, 0),
                        member(INVOKESPECIAL, PARENT, METHOD, DESC), opcode(IFEQ)))
                && body.matches(16, List.of(variable(ILOAD, 1), opcode(IFNE)))
                && body.matches(18, List.of(opcode(ICONST_1), opcode(GOTO)))
                && code[20].getOpcode() == ICONST_0 && code[21].getOpcode() == IRETURN
                && body.jumpsTo(3, 11) && body.jumpsTo(8, 11) && body.jumpsTo(10, 12)
                && body.jumpsTo(15, 20) && body.jumpsTo(17, 20) && body.jumpsTo(19, 21);
    }

    private static Predicate<AbstractInsnNode> type(int opcode) {
        return node -> node instanceof TypeInsnNode type
                && type.getOpcode() == opcode && TAMABLE.equals(type.desc);
    }
}
