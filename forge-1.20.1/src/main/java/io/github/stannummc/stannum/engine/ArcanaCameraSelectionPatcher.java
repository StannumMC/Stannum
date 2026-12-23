package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class ArcanaCameraSelectionPatcher {
    static final String TARGET = "group.taczexpands.dist.JWPvGJ4E";
    static final String PROPERTY = "stannum.arcanaCameraSelection";

    private static final String SURFACE = "group/taczexpands/dist/sV1PkX4h";
    private static final String ARRAY_LIST = "java/util/ArrayList";
    private static final String STREAM = "java/util/stream/Stream";
    private static final String PREDICATE = "Ljava/util/function/Predicate;";
    private static final String LONG_KEY = "Ljava/util/function/ToLongFunction;";
    private static final String SELECTOR = "io/github/stannummc/stannum/compat/arcana/ArcanaCameraSelection";

    private static final List<Predicate<AbstractInsnNode>> SELECTION = List.of(
            n -> n instanceof VarInsnNode v && v.getOpcode() == ALOAD,
            member(INVOKEVIRTUAL, ARRAY_LIST, "stream", "()L" + STREAM + ";"),
            lambda("test", PREDICATE, "rAgZ3tbL", "Z"),
            member(INVOKEINTERFACE, STREAM, "filter", "(" + PREDICATE + ")L" + STREAM + ";"),
            lambda("applyAsLong", LONG_KEY, "cm8dNMUn", "J"),
            member(INVOKESTATIC, "java/util/Comparator", "comparingLong", "(" + LONG_KEY + ")Ljava/util/Comparator;"),
            member(INVOKEINTERFACE, STREAM, "min", "(Ljava/util/Comparator;)Ljava/util/Optional;"),
            opcode(ACONST_NULL),
            member(INVOKEVIRTUAL, "java/util/Optional", "orElse", "(Ljava/lang/Object;)Ljava/lang/Object;"),
            n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && SURFACE.equals(t.desc));

    private record Site(MethodNode method, AbstractInsnNode[] code, int start) {}

    private ArcanaCameraSelectionPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return site(probe.findClass(TARGET)) != null;
    }

    static boolean patch(ClassNode owner) {
        Site site = site(owner);
        if (site == null) return false;

        var instructions = site.method.instructions;
        var code = site.code;
        int i = site.start;
        instructions.remove(code[i + 1]); // ArrayList.stream
        instructions.remove(code[i + 3]); // Stream.filter
        instructions.remove(code[i + 5]); // Comparator.comparingLong
        instructions.remove(code[i + 6]); // Stream.min
        instructions.remove(code[i + 7]); // orElse's null argument
        instructions.set(code[i + 8], new MethodInsnNode(INVOKESTATIC, SELECTOR, "firstMinimum",
                "(L" + ARRAY_LIST + ";" + PREDICATE + LONG_KEY + ")Ljava/lang/Object;", false));
        site.method.maxStack = Math.max(site.method.maxStack, 3);
        return true;
    }

    private static Site site(ClassNode owner) {
        if (owner == null || !TARGET.replace('.', '/').equals(owner.name)) return null;
        Site result = null;
        for (MethodNode method : owner.methods) {
            if (!method.desc.equals("(FJ)V") || (method.access & ACC_STATIC) == 0) continue;
            var body = BytecodeInstructions.of(method);
            var code = body.code();
            for (int i = 0; i <= code.length - SELECTION.size(); i++) {
                if (!body.matches(i, SELECTION) || !usesLocalArrayList(body, i)) continue;
                if (result != null) return null;
                result = new Site(method, code, i);
            }
        }
        return result;
    }

    private static boolean usesLocalArrayList(BytecodeInstructions body, int selection) {
        var code = body.code();
        int slot = ((VarInsnNode) code[selection]).var;
        var init = List.<Predicate<AbstractInsnNode>>of(
                n -> n instanceof TypeInsnNode t && t.getOpcode() == NEW && ARRAY_LIST.equals(t.desc),
                opcode(DUP), member(INVOKESPECIAL, ARRAY_LIST, "<init>", "()V"), variable(ASTORE, slot));
        boolean initialized = false;
        for (int i = 0; i < code.length; i++) {
            if (!(code[i] instanceof VarInsnNode v) || v.getOpcode() != ASTORE || v.var != slot) continue;
            if (initialized || i >= selection || !body.matches(i - 3, init)) return false;
            initialized = true;
        }
        return initialized;
    }

    private static Predicate<AbstractInsnNode> lambda(String name, String functionalType, String target, String returnType) {
        var signature = Type.getMethodType("(Ljava/lang/Object;)" + returnType);
        var implementation = new Handle(H_INVOKEVIRTUAL, SURFACE, target, "()" + returnType, false);
        var instantiatedSignature = Type.getMethodType("(L" + SURFACE + ";)" + returnType);
        return n -> n instanceof InvokeDynamicInsnNode d && d.name.equals(name) && d.desc.equals("()" + functionalType)
                && LAMBDA_METAFACTORY.equals(d.bsm) && d.bsmArgs.length == 3
                && signature.equals(d.bsmArgs[0]) && implementation.equals(d.bsmArgs[1])
                && instantiatedSignature.equals(d.bsmArgs[2]);
    }
}
