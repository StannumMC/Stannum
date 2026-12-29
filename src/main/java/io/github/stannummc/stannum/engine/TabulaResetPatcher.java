package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class TabulaResetPatcher {
    private static final String MODELS = "com.github.alexthe666.citadel.client.model.";
    static final String ADVANCED = MODELS + "AdvancedEntityModel";
    static final String TABULA = MODELS + "TabulaModel";
    static final String BOX = MODELS + "AdvancedModelBox";
    private static final String RESET = "io/github/stannummc/stannum/compat/TabulaReset";
    private static final String METHOD = "resetToDefaultPose";
    private static final String BRIDGE = "stannum$resetParts";

    private TabulaResetPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        return Boolean.parseBoolean(System.getProperty("stannum.citadelFastTabulaLookup", "true"))
                && model(p.findClass(TABULA), false) && parent(p.findClass(ADVANCED), false)
                && box(p.findClass(BOX), false);
    }

    static boolean box(ClassNode node, boolean apply) {
        return original(method(node, METHOD, "()V"), "c79fa6f6fd5e941710b69600")
                && !node.interfaces.contains(RESET + "$Box") && (!apply || node.interfaces.add(RESET + "$Box"));
    }

    static boolean parent(ClassNode node, boolean apply) {
        var reset = method(node, METHOD, "()V");
        if (!original(reset, "8716d1af93604957f2b7ba6c", "e4e66f5103bbbae949f0b5ce")
                || node.interfaces.contains(RESET) || node.methods.stream().anyMatch(m -> m.name.equals(BRIDGE))) return false;
        if (original(reset, "8716d1af93604957f2b7ba6c")
                && !original(method(node, "lambda$resetToDefaultPose$1", "(L" + BOX.replace('.', '/') + ";)V"),
                "653eec6d772441704e2a1972")) return false;
        if (!apply) return true;
        var code = of(reset).code();
        // Keep each version's original consumer (including the private lambda in 2.6.1).
        var invoke = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, BRIDGE, "(Ljava/lang/Iterable;)V", null, null);
        invoke.visitVarInsn(ALOAD, 1);
        for (int i = 2; i < 5; i++) invoke.instructions.add(code[i].clone(null));
        invoke.visitMaxs(2, 2);
        node.methods.add(invoke);
        node.interfaces.add(RESET);
        return true;
    }

    static boolean model(ClassNode node, boolean apply) {
        if (!original(method(node, "getAllParts", "()Ljava/lang/Iterable;"), "d5d6b12ad88b46c893c68c4f")
                || !ADVANCED.equals(node.superName.replace('/', '.')) || method(node, METHOD, "()V") != null) return false;
        if (!apply) return true;
        // Override only the specialized receiver. Ordinary AdvancedEntityModels have no extra reset guard.
        var fast = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, METHOD, "()V", null, null);
        var original = new Label();
        GameplayGuards.exact(fast, 0, node.name, original);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitFieldInsn(GETFIELD, node.name, "cubes", "Ljava/util/Map;");
        fast.visitLdcInsn(Type.getObjectType(BOX.replace('.', '/')));
        fast.visitMethodInsn(INVOKESTATIC, RESET, "reset", "(Ljava/lang/Object;Ljava/util/Map;Ljava/lang/Class;)Z", true);
        fast.visitJumpInsn(IFEQ, original);
        fast.visitInsn(RETURN);
        fast.visitLabel(original);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitMethodInsn(INVOKESPECIAL, node.superName, METHOD, "()V", false);
        fast.visitInsn(RETURN);
        fast.visitMaxs(3, 1);
        node.methods.add(fast);
        return true;
    }
}
