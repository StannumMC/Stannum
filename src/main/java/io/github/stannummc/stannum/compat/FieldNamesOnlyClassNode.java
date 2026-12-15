package io.github.stannummc.stannum.compat;

import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

public final class FieldNamesOnlyClassNode extends ClassNode {
    // Keep the reader's metadata traversal while skipping the MethodNode tree.
    private static final MethodVisitor DISCARD_METHOD = new MethodVisitor(Opcodes.ASM9) {};

    public FieldNamesOnlyClassNode() {
        super(Opcodes.ASM9);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String descriptor,
                                     String signature, String[] exceptions) {
        return DISCARD_METHOD;
    }
}
