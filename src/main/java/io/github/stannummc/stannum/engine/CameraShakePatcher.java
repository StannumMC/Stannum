package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Iron's Spells 3.16.4 / 3.16.5. Keep filtering, distance comparator, tie order and all camera writes. */
final class CameraShakePatcher {
    static final String TARGET = "io.redspace.ironsspellbooks.api.util.CameraShakeManager";
    private static final String CAMERA = "net/minecraft/client/player/LocalPlayer";
    private static final String DATA = "io/redspace/ironsspellbooks/api/util/CameraShakeData";
    private static final String VEC = "net/minecraft/world/phys/Vec3";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";

    private CameraShakePatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!edit(p.findClass(TARGET), false)) return false;
        var position = "()L" + VEC + ";";
        var data = p.findClass(DATA);
        return data != null && data.fields.stream().anyMatch(f -> f.name.equals("origin")
                && f.desc.equals("L" + VEC + ";") && (f.access & ACC_FINAL) != 0)
                && original(method(p.findClass(ENTITY), "m_20182_", position), "412afa775a31caa9b3ea261a")
                && original(method(p.findClass(VEC), "m_82557_", "(L" + VEC + ";)D"), "718acab511f9129b9fc6a8eb");
    }

    static boolean edit(ClassNode node, boolean apply) {
        var m = method(node, "handleCameraShake", "(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V");
        String args = "(L" + ENTITY + ";L" + DATA + ";)";
        if (!original(m, "be5c934754689ebb93bd80ba")
                || !original(method(node, "lambda$handleCameraShake$2", args + "Z"), "c079a1bb99f7ac869cc41830")
                || !original(method(node, "lambda$handleCameraShake$3", args + "D"), "e24f3a098ee37fd26895662e")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        Label original = new Label(), loop = new Label(), ready = new Label(), done = new Label();
        int list = m.maxLocals++, index = m.maxLocals++, source = m.maxLocals++, origin = m.maxLocals++;
        exact(fast, 1, CAMERA, original);
        fast.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/ClientLookup", "stableCamera", "()Z", false);
        fast.visitJumpInsn(IFEQ, original);
        fast.instructions.add(code[8].clone(null));
        fast.visitVarInsn(ASTORE, list);
        exact(fast, list, "java/util/ArrayList", original);
        fast.visitVarInsn(ALOAD, list);
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/util/ArrayList", "size", "()I", false);
        fast.visitInsn(ICONST_3);
        fast.visitJumpInsn(IF_ICMPLT, original);
        fast.visitInsn(ICONST_0);
        fast.visitVarInsn(ISTORE, index);
        fast.visitLabel(loop);
        fast.visitVarInsn(ILOAD, index);
        fast.visitVarInsn(ALOAD, list);
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/util/ArrayList", "size", "()I", false);
        fast.visitJumpInsn(IF_ICMPGE, ready);
        fast.visitVarInsn(ALOAD, list);
        fast.visitVarInsn(ILOAD, index);
        fast.visitMethodInsn(INVOKEVIRTUAL, "java/util/ArrayList", "get", "(I)Ljava/lang/Object;", false);
        fast.visitVarInsn(ASTORE, source);
        exact(fast, source, DATA, original);
        fast.visitVarInsn(ALOAD, source);
        fast.visitTypeInsn(CHECKCAST, DATA);
        fast.visitFieldInsn(GETFIELD, DATA, "origin", "L" + VEC + ";");
        fast.visitVarInsn(ASTORE, origin);
        exact(fast, origin, VEC, original);
        fast.visitIincInsn(index, 1);
        fast.visitJumpInsn(GOTO, loop);
        fast.visitLabel(ready);
        fast.visitVarInsn(ALOAD, list);
        for (int i = 9; i <= 15; i++) fast.instructions.add(code[i].clone(null));
        fast.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/ClientLookup", "nearest",
                "(Ljava/util/stream/Stream;Ljava/util/Comparator;)Ljava/util/List;", false);
        fast.visitJumpInsn(GOTO, done);
        fast.visitLabel(original);
        for (int i = 8; i <= 17; i++) fast.instructions.add(code[i].clone(null));
        fast.visitLabel(done);
        m.instructions.insertBefore(code[8], fast.instructions);
        for (int i = 8; i <= 17; i++) m.instructions.remove(code[i]);
        return true;
    }
}
