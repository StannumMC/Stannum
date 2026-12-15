package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class AabbCornerPatcher {
    static final String TARGET = "com.cerbon.cerbons_api.api.multipart_entities.util.OrientedBox";
    private static final String AABB = "net/minecraft/world/phys/AABB";
    private static final String AXIS = "net/minecraft/core/Direction$Axis";
    private static final String DIRECTION = "net/minecraft/core/Direction$AxisDirection";
    private static final String METHOD = "getVertices";
    private static final String DESC = "(L" + AABB + ";)[Lnet/minecraft/world/phys/Vec3;";
    private static final String POINT = "(L" + AABB + ";L" + DIRECTION + ";L" + AXIS + ";)D";

    private AabbCornerPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, METHOD, DESC, AabbCornerPatcher::matchesCorners) != null
                && probe.resolveMethod(TARGET, "getPoint", POINT, AabbCornerPatcher::matchesPoint) != null;
    }

    static boolean patch(ClassNode target) {
        boolean originalPoint = target.methods.stream().anyMatch(method ->
                "getPoint".equals(method.name) && POINT.equals(method.desc) && matchesPoint(method));
        if (!originalPoint) return false;
        for (var method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc) || !matchesCorners(method)) continue;
            LabelNode original = new LabelNode();
            InsnList fast = new InsnList();
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new JumpInsnNode(IFNULL, original));
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            fast.add(new LdcInsnNode(Type.getObjectType(AABB)));
            fast.add(new JumpInsnNode(IF_ACMPNE, original));
            fast.add(new VarInsnNode(ALOAD, 0));
            fast.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/AabbCorners", "get", DESC, false));
            fast.add(new InsnNode(ARETURN));
            fast.add(original);
            method.instructions.insert(fast);
            return true;
        }
        return false;
    }

    private static boolean matchesCorners(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        if (code.length != 76 || !isInt(code[0], 8)) return false;
        String owner = TARGET.replace('.', '/');
        var point = member(INVOKESTATIC, owner, "getPoint", POINT);
        int axis = 0;
        List<String> axes = List.of("X", "Y", "Z");
        for (int i = 0; i < code.length; i++) {
            if (!point.test(code[i])) continue;
            if (i == 0 || axis >= axes.size() || !member(GETSTATIC, AXIS, axes.get(axis++), "L" + AXIS + ";").test(code[i-1])) return false;
        }
        return axis == axes.size() && member(INVOKESTATIC, DIRECTION, "values", "()[L" + DIRECTION + ";").test(code[5]);
    }

    private static boolean matchesPoint(MethodNode method) {
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        if (code.length != 11) return false;
        return body.matches(0, List.of(variable(ALOAD, 1), member(GETSTATIC, DIRECTION, "NEGATIVE", "L" + DIRECTION + ";"),
                opcode(IF_ACMPNE)))
                && body.matches(3, List.of(variable(ALOAD, 0), variable(ALOAD, 2),
                member(INVOKEVIRTUAL, AABB, "m_82340_", "(L" + AXIS + ";)D"), opcode(GOTO)))
                && body.matches(7, List.of(variable(ALOAD, 0), variable(ALOAD, 2),
                member(INVOKEVIRTUAL, AABB, "m_82374_", "(L" + AXIS + ";)D")))
                && code[10].getOpcode() == DRETURN && body.jumpsTo(2, 7) && body.jumpsTo(6, 10);
    }
}
