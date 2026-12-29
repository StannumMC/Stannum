package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.MethodNode;

import static org.objectweb.asm.Opcodes.*;

final class GameplayGuards {
    private GameplayGuards() {}

    static void exact(MethodNode code, int slot, String type, Label fallback) {
        code.visitVarInsn(ALOAD, slot);
        code.visitJumpInsn(IFNULL, fallback);
        code.visitVarInsn(ALOAD, slot);
        code.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        code.visitLdcInsn(Type.getObjectType(type));
        code.visitJumpInsn(IF_ACMPNE, fallback);
    }
}
