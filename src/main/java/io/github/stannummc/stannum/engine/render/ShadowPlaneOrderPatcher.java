package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

public final class ShadowPlaneOrderPatcher {
    private static final String OWNER = "net/irisshaders/iris/shadows/frustum/advanced/AdvancedShadowCullingFrustum";
    private static final String VECTOR = "org/joml/Vector4f";
    private static final String DESC = "(FFFFFF)I";

    public static boolean matches(BytecodeProbe probe) {
        String target = OWNER.replace('/', '.');
        return probe.hasField(target, "planeCount", "I")
                && probe.hasField(target, "planes", "[L" + VECTOR + ";")
                && probe.resolveMethod(target, "checkCornerVisibility", DESC, ShadowPlaneOrderPatcher::isOriginal) != null;
    }

    public static boolean patch(ClassNode target) {
        if (!OWNER.equals(target.name)) return false;
        MethodNode helper = target.methods.stream().filter(method -> method.name.contains("stannum$checkShadowPlanes")
                && DESC.equals(method.desc)
                && "io.github.stannummc.stannum.mixin.oculus.ShadowPlaneOrderMixin".equals(mergedOwner(method)))
                .findFirst().orElse(null);
        if (helper == null) return false;
        for (MethodNode method : target.methods) {
            if (!isOriginal(method)) continue;
            var out = method.instructions;
            out.clear();
            if (method.localVariables != null) method.localVariables.clear();
            method.visibleLocalVariableAnnotations = null;
            method.invisibleLocalVariableAnnotations = null;
            out.add(new VarInsnNode(ALOAD, 0));
            for (int i = 1; i <= 6; i++) out.add(new VarInsnNode(FLOAD, i));
            out.add(new MethodInsnNode(INVOKESPECIAL, OWNER, helper.name, DESC, false));
            out.add(new InsnNode(IRETURN));
            method.maxStack = 7;
            return true;
        }
        return false;
    }

    private static boolean isOriginal(MethodNode method) {
        if (!"checkCornerVisibility".equals(method.name) || !DESC.equals(method.desc)
                || !method.tryCatchBlocks.isEmpty()) return false;
        var body = of(method);
        var fma = member(INVOKESTATIC, "org/joml/Math", "fma", "(FFF)F");
        return body.code().length == 64
                && body.matches(0, List.of(opcode(ICONST_0), variable(ISTORE, 10)))
                && body.matches(2, List.of(variable(ILOAD, 10), variable(ALOAD, 0),
                        member(GETFIELD, OWNER, "planeCount", "I"), opcode(IF_ICMPGE)))
                && body.jumpsTo(5, 62)
                && body.matches(6, List.of(variable(ALOAD, 0), member(GETFIELD, OWNER, "planes", "[L" + VECTOR + ";"),
                        variable(ILOAD, 10), opcode(AALOAD), variable(ASTORE, 11)))
                && choosesCorner(body, 11, "x", 1, 4, 7)
                && choosesCorner(body, 21, "y", 2, 5, 8)
                && choosesCorner(body, 31, "z", 3, 6, 9)
                && body.matches(41, List.of(variable(ALOAD, 11), member(INVOKEVIRTUAL, VECTOR, "x", "()F"),
                        variable(FLOAD, 7), variable(ALOAD, 11), member(INVOKEVIRTUAL, VECTOR, "y", "()F"),
                        variable(FLOAD, 8), variable(ALOAD, 11), member(INVOKEVIRTUAL, VECTOR, "z", "()F"),
                        variable(FLOAD, 9), opcode(FMUL), fma, fma, variable(ALOAD, 11),
                        member(INVOKEVIRTUAL, VECTOR, "w", "()F"), opcode(FNEG), opcode(FCMPG), opcode(IFGE)))
                && body.jumpsTo(57, 60)
                && body.matches(58, List.of(opcode(ICONST_0), opcode(IRETURN)))
                && body.matches(60, List.of(n -> n instanceof IincInsnNode i && i.var == 10 && i.incr == 1,
                        opcode(GOTO)))
                && body.jumpsTo(61, 2)
                && body.matches(62, List.of(opcode(ICONST_2), opcode(IRETURN)));
    }

    private static boolean choosesCorner(BytecodeInstructions body, int i, String channel, int min, int max, int out) {
        return body.matches(i, List.of(variable(ALOAD, 11), member(INVOKEVIRTUAL, VECTOR, channel, "()F"),
                        opcode(FCONST_0), opcode(FCMPG), opcode(IFGE)))
                && body.jumpsTo(i + 4, i + 8)
                && body.matches(i + 5, List.of(variable(FLOAD, min), variable(FSTORE, out), opcode(GOTO)))
                && body.jumpsTo(i + 7, i + 10)
                && body.matches(i + 8, List.of(variable(FLOAD, max), variable(FSTORE, out)));
    }
}
