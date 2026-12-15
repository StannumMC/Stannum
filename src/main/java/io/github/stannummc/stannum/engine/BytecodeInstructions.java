package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Executable instructions and branch boundaries from one view of a method. */
public record BytecodeInstructions(AbstractInsnNode[] code, Map<LabelNode, Integer> labels, BitSet boundaries) {
    public static final Handle LAMBDA_METAFACTORY = new Handle(Opcodes.H_INVOKESTATIC,
            "java/lang/invoke/LambdaMetafactory", "metafactory",
            "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;"
                    + "Ljava/lang/invoke/MethodType;Ljava/lang/invoke/MethodHandle;Ljava/lang/invoke/MethodType;)"
                    + "Ljava/lang/invoke/CallSite;", false);

    public static BytecodeInstructions of(InsnList instructions) {
        List<AbstractInsnNode> code = new ArrayList<>(instructions.size());
        Map<LabelNode, Integer> labels = new IdentityHashMap<>();
        for (AbstractInsnNode node : instructions) {
            if (node instanceof LabelNode label) {
                labels.put(label, code.size());
            } else if (node.getOpcode() >= 0) {
                code.add(node);
            }
        }
        BitSet boundaries = new BitSet(code.size());
        for (int i = 0; i < code.size(); i++) {
            AbstractInsnNode node = code.get(i);
            if (node instanceof JumpInsnNode jump) {
                mark(boundaries, labels, jump.label);
                boundaries.set(i + 1);
            } else if (node instanceof TableSwitchInsnNode table) {
                mark(boundaries, labels, table.dflt);
                table.labels.forEach(label -> mark(boundaries, labels, label));
                boundaries.set(i + 1);
            } else if (node instanceof LookupSwitchInsnNode lookup) {
                mark(boundaries, labels, lookup.dflt);
                lookup.labels.forEach(label -> mark(boundaries, labels, label));
                boundaries.set(i + 1);
            } else if (node.getOpcode() >= Opcodes.IRETURN && node.getOpcode() <= Opcodes.RETURN
                    || node.getOpcode() == Opcodes.ATHROW) {
                boundaries.set(i + 1);
            }
        }
        return new BytecodeInstructions(code.toArray(AbstractInsnNode[]::new), labels, boundaries);
    }

    public static BytecodeInstructions of(MethodNode method) {
        BytecodeInstructions result = of(method.instructions);
        if (method.tryCatchBlocks != null) {
            for (var handler : method.tryCatchBlocks) {
                mark(result.boundaries, result.labels, handler.start);
                mark(result.boundaries, result.labels, handler.end);
                mark(result.boundaries, result.labels, handler.handler);
            }
        }
        return result;
    }

    private static void mark(BitSet boundaries, Map<LabelNode, Integer> labels, LabelNode label) {
        Integer position = labels.get(label);
        if (position != null) {
            boundaries.set(position);
        }
    }

    public boolean matches(int start, List<Predicate<AbstractInsnNode>> sequence) {
        if (start < 0 || sequence.isEmpty() || start > code.length - sequence.size()) {
            return false;
        }
        int nextBoundary = boundaries.nextSetBit(start + 1);
        if (nextBoundary >= 0 && nextBoundary < start + sequence.size()) {
            return false;
        }
        for (int i = 0; i < sequence.size(); i++) {
            if (!sequence.get(i).test(code[start + i])) {
                return false;
            }
        }
        return true;
    }

    public static Predicate<AbstractInsnNode> opcode(int opcode) {
        return node -> node.getOpcode() == opcode;
    }

    public static Predicate<AbstractInsnNode> variable(int opcode, int slot) {
        return node -> node instanceof VarInsnNode variable && variable.getOpcode() == opcode && variable.var == slot;
    }

    public boolean jumpsTo(int from, int to) {
        return code[from] instanceof JumpInsnNode jump && Integer.valueOf(to).equals(labels.get(jump.label));
    }

    public static Predicate<AbstractInsnNode> member(int opcode, String owner, String name, String descriptor) {
        String internalOwner = owner.replace('.', '/');
        return node -> {
            if (opcode >= 0 && opcode != node.getOpcode()) {
                return false;
            }
            if (node instanceof MethodInsnNode call) {
                return internalOwner.equals(call.owner) && name.equals(call.name)
                        && (descriptor == null || descriptor.equals(call.desc));
            }
            return node instanceof FieldInsnNode field && internalOwner.equals(field.owner)
                    && name.equals(field.name) && (descriptor == null || descriptor.equals(field.desc));
        };
    }

    public static String mergedOwner(MethodNode method) {
        String annotation = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
        String owner = annotationValue(method.visibleAnnotations, annotation);
        return owner != null ? owner : annotationValue(method.invisibleAnnotations, annotation);
    }

    private static String annotationValue(List<org.objectweb.asm.tree.AnnotationNode> annotations, String descriptor) {
        if (annotations == null) {
            return null;
        }
        for (var annotation : annotations) {
            if (descriptor.equals(annotation.desc) && annotation.values != null) {
                for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                    if ("mixin".equals(annotation.values.get(i)) && annotation.values.get(i + 1) instanceof String owner) {
                        return owner.replace('/', '.');
                    }
                }
            }
        }
        return null;
    }

    public static boolean isInt(AbstractInsnNode instruction, int expected) {
        int opcode = instruction.getOpcode();
        if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5) {
            return opcode - Opcodes.ICONST_0 == expected;
        }
        if (instruction instanceof IntInsnNode integer && (opcode == Opcodes.BIPUSH || opcode == Opcodes.SIPUSH)) {
            return integer.operand == expected;
        }
        return instruction instanceof LdcInsnNode ldc && ldc.cst instanceof Integer value && value == expected;
    }
}
