package io.github.stannummc.stannum.engine;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Shared checks used on both the unmodified probe and the final mixin target. */
final class BytecodeMatch {
    private BytecodeMatch() {}

    @FunctionalInterface
    interface Edit {
        boolean edit(ClassNode target, boolean apply);

        default boolean matches(BytecodeProbe probe, String owner) {
            ClassNode target = probe.findClass(owner);
            return target != null && target.name.equals(owner.replace('.', '/')) && edit(target, false);
        }
    }

    static MethodNode method(ClassNode owner, String name, String desc) {
        if (owner == null) return null;
        for (var method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) return method;
        }
        return null;
    }

    static MethodInsnNode uniqueCall(MethodNode method, int opcode, String owner, String name, String desc) {
        if (method == null) return null;
        MethodInsnNode found = null;
        var matches = BytecodeInstructions.member(opcode, owner, name, desc);
        for (var insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && matches.test(call)) {
                if (found != null) return null;
                found = call;
            }
        }
        return found;
    }

    static int index(AbstractInsnNode[] code, AbstractInsnNode insn) {
        for (int i = 0; i < code.length; i++) if (code[i] == insn) return i;
        return -1;
    }

    /** Only for transformations that rely on control flow outside a short instruction sequence. */
    static boolean original(MethodNode method, String... allowed) {
        return method != null && List.of(allowed).contains(shape(method));
    }

    // Normalize constant pool indices, labels, local names and frame encodings. Preserve every
    // instruction (including bootstrap arguments), branch, catch range and the method descriptor.
    static String shape(MethodNode method) {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "Body", null, "java/lang/Object", null);
        var out = writer.visitMethod(method.access, method.name, method.desc, null, null);
        out.visitCode();
        Map<LabelNode, LabelNode> labels = new IdentityHashMap<>();
        for (var node : method.instructions) {
            if (node instanceof LabelNode label) labels.put(label, new LabelNode());
        }
        for (var handler : method.tryCatchBlocks) {
            out.visitTryCatchBlock(labels.get(handler.start).getLabel(), labels.get(handler.end).getLabel(),
                    labels.get(handler.handler).getLabel(), handler.type);
        }
        for (var node : method.instructions) {
            if (node instanceof LabelNode || node.getOpcode() >= 0) node.clone(labels).accept(out);
        }
        out.visitMaxs(0, 0);
        out.visitEnd();
        writer.visitEnd();
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(writer.toByteArray());
            return HexFormat.of().formatHex(bytes, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
