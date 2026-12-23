package io.github.stannummc.stannum.engine;

import java.util.List;
import java.util.function.Predicate;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.isInt;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class RulebreakerFieldCensusPatcher {
    static final String TARGET = "com.yongye.tacztest.util.FieldCensus";
    private static final String CLASS_NODE = "org/objectweb/asm/tree/ClassNode";
    private static final String CLASS_READER = "org/objectweb/asm/ClassReader";
    private static final String FIELD_NODE_VISITOR = "io/github/stannummc/stannum/compat/FieldNamesOnlyClassNode";
    private static final int NODE_LOCAL = 3;
    private static final int CENSUS_FLAGS = ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES;
    private static final Predicate<AbstractInsnNode> LOAD_NODE = variable(ALOAD, NODE_LOCAL);

    private static final List<Predicate<AbstractInsnNode>> FIELD_READ = List.of(
            allocation(CLASS_NODE), opcode(DUP), member(INVOKESPECIAL, CLASS_NODE, "<init>", "()V"),
            variable(ASTORE, NODE_LOCAL),
            allocation(CLASS_READER), opcode(DUP), variable(ALOAD, 2),
            member(INVOKESPECIAL, CLASS_READER, "<init>", "(Ljava/io/InputStream;)V"),
            LOAD_NODE, instruction -> isInt(instruction, CENSUS_FLAGS),
            member(INVOKEVIRTUAL, CLASS_READER, "accept", "(Lorg/objectweb/asm/ClassVisitor;I)V"),
            allocation("java/util/LinkedHashSet"), opcode(DUP),
            member(INVOKESPECIAL, "java/util/LinkedHashSet", "<init>", "()V"), variable(ASTORE, 4),
            LOAD_NODE, member(GETFIELD, CLASS_NODE, "fields", "Ljava/util/List;"),
            member(INVOKEINTERFACE, "java/util/List", "iterator", "()Ljava/util/Iterator;"));
    private static final List<Predicate<AbstractInsnNode>> CLOSE_EXCEPTION = List.of(
            LOAD_NODE, variable(ALOAD, 4),
            member(INVOKEVIRTUAL, "java/lang/Throwable", "addSuppressed", "(Ljava/lang/Throwable;)V"));
    private static final List<Predicate<AbstractInsnNode>> RETHROW = List.of(
            LOAD_NODE, opcode(ATHROW));

    private RulebreakerFieldCensusPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return findConstruction(probe.findClass(TARGET)) != null;
    }

    static boolean patch(ClassNode owner) {
        Construction construction = findConstruction(owner);
        if (construction == null) {
            return false;
        }
        construction.allocation().desc = FIELD_NODE_VISITOR;
        construction.initializer().owner = FIELD_NODE_VISITOR;
        return true;
    }

    private static Construction findConstruction(ClassNode owner) {
        if (owner == null || !owner.name.equals(TARGET.replace('.', '/'))) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (method.name.equals("readClassFileFields") && method.desc.equals("(Ljava/lang/Class;)Ljava/util/Set;")
                    && (method.access & (ACC_PRIVATE | ACC_STATIC)) == (ACC_PRIVATE | ACC_STATIC)) {
                return findConstruction(BytecodeInstructions.of(method));
            }
        }
        return null;
    }

    private static Construction findConstruction(BytecodeInstructions instructions) {
        AbstractInsnNode[] code = instructions.code();
        int start = -1;
        for (int i = 0; i <= code.length - FIELD_READ.size(); i++) {
            if (instructions.matches(i, FIELD_READ)) {
                if (start >= 0) {
                    return null;
                }
                start = i;
            }
        }
        if (start < 0) {
            return null;
        }
        // The only later reads of this slot must be the Throwable from try-with-resources.
        for (int i = start + FIELD_READ.size(); i < code.length; i++) {
            if (LOAD_NODE.test(code[i]) && !instructions.matches(i, CLOSE_EXCEPTION)
                    && !instructions.matches(i, RETHROW)) {
                return null;
            }
        }
        return new Construction((TypeInsnNode) code[start], (MethodInsnNode) code[start + 2]);
    }

    private static Predicate<AbstractInsnNode> allocation(String owner) {
        return node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && type.desc.equals(owner);
    }

    private record Construction(TypeInsnNode allocation, MethodInsnNode initializer) {}
}
