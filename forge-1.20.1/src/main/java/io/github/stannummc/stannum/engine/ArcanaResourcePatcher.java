package io.github.stannummc.stannum.engine;

import java.util.List;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class ArcanaResourcePatcher {
    static final String TARGET = "group.taczexpands.dist.mPiNHaoi";
    private static final String ENTRY = "group/taczexpands/dist/tpTPsSSi";
    private static final String LIST = "java/util/ArrayList";
    private static final String SORT_KEY = "Ljava/util/function/ToLongFunction;";
    private static final String SNAPSHOT = "io/github/stannummc/stannum/compat/arcana/ArcanaResourceSnapshot";

    static boolean matches(BytecodeProbe probe) { return method(probe.findClass(TARGET)) != null; }

    private static MethodNode method(ClassNode owner) {
        if (owner == null) return null;
        boolean pureKey = owner.methods.stream().anyMatch(m -> m.name.equals("C8BXcbug")
                && m.desc.equals("(L" + ENTRY + ";)J") && (m.access & ACC_STATIC) != 0
                && BytecodeInstructions.of(m).code().length == 3 && BytecodeInstructions.of(m).matches(0,
                List.of(variable(ALOAD, 0), member(GETFIELD, ENTRY, "s37dEgNh", "J"), opcode(LRETURN))));
        if (!pureKey) return null;
        for (var m : owner.methods) {
            if (!m.name.equals("elKza5HG") || !m.desc.equals("()V") || (m.access & ACC_PRIVATE) == 0
                    || !m.tryCatchBlocks.isEmpty()) continue;
            var b = BytecodeInstructions.of(m);
            var code = b.code();
            if (!b.matches(0, List.of(n -> n instanceof TypeInsnNode t && t.getOpcode() == NEW && t.desc.equals(LIST),
                    opcode(DUP), member(INVOKESPECIAL, LIST, "<init>", "()V"), variable(ASTORE, 1)))
                    || code[code.length - 1].getOpcode() != RETURN) continue;
            int snapshots = 0, iterators = 0, sorts = 0;
            boolean valid = true;
            for (int i = 4; i < code.length; i++) {
                var n = code[i];
                if (n instanceof VarInsnNode v && v.var == 1) {
                    if (v.getOpcode() != ALOAD) { valid = false; break; }
                    if (b.matches(i, List.of(variable(ALOAD, 1), variable(ALOAD, 0),
                            f -> f instanceof FieldInsnNode field && field.getOpcode() == GETFIELD
                                    && field.owner.equals(owner.name) && field.desc.equals("Ljava/util/Map;"),
                            member(INVOKEINTERFACE, "java/util/Map", "values", "()Ljava/util/Collection;"),
                            member(INVOKEVIRTUAL, LIST, "addAll", "(Ljava/util/Collection;)Z"), opcode(POP)))) snapshots++;
                    else if (b.matches(i, List.of(variable(ALOAD, 1), member(INVOKEVIRTUAL, LIST, "iterator",
                            "()Ljava/util/Iterator;")))) iterators++;
                    else if (sortAt(b, i, owner.name)) sorts++;
                    else { valid = false; break; }
                } else if (n.getOpcode() == RETURN && i != code.length - 1) { valid = false; break; }
            }
            if (valid && snapshots == 3 && iterators == 2 && sorts == 1) return m;
        }
        return null;
    }

    private static boolean sortAt(BytecodeInstructions b, int i, String owner) {
        return b.matches(i, List.of(variable(ALOAD, 1), n -> n instanceof InvokeDynamicInsnNode d
                && d.name.equals("applyAsLong") && d.desc.equals("()" + SORT_KEY)
                && d.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory") && d.bsmArgs.length == 3
                && d.bsmArgs[1] instanceof Handle h && h.getTag() == H_INVOKESTATIC && h.getOwner().equals(owner)
                && h.getName().equals("C8BXcbug") && h.getDesc().equals("(L" + ENTRY + ";)J"),
                member(INVOKESTATIC, "java/util/Comparator", "comparingLong", "(" + SORT_KEY + ")Ljava/util/Comparator;"),
                member(INVOKEVIRTUAL, LIST, "sort", "(Ljava/util/Comparator;)V")));
    }

    static boolean patch(ClassNode owner) {
        var m = method(owner);
        if (m == null) return false;
        var b = BytecodeInstructions.of(m);
        var code = b.code();
        m.instructions.set(code[0], new MethodInsnNode(INVOKESTATIC, SNAPSHOT, "acquire", "()L" + SNAPSHOT + ";", false));
        m.instructions.remove(code[1]);
        m.instructions.remove(code[2]);
        for (int i = 4; i < code.length; i++) if (sortAt(b, i, owner.name)) {
            m.instructions.insert(code[i], new TypeInsnNode(CHECKCAST, SNAPSHOT));
            m.instructions.remove(code[i + 2]);
            m.instructions.set(code[i + 3], new MethodInsnNode(INVOKEVIRTUAL, SNAPSHOT, "sortKeys", "(" + SORT_KEY + ")V", false));
            break;
        }
        var end = new InsnList();
        end.add(new VarInsnNode(ALOAD, 1));
        end.add(new TypeInsnNode(CHECKCAST, SNAPSHOT));
        end.add(new MethodInsnNode(INVOKEVIRTUAL, SNAPSHOT, "release", "()V", false));
        m.instructions.insertBefore(code[code.length - 1], end);
        return true;
    }
}
