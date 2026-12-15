package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** Replays a shape callback in its original order, replacing its private CIR with a direct return or locals. */
final class ShapeCallbackBody {
    private static final Predicate<AbstractInsnNode> SET_RETURN_VALUE = BytecodeInstructions.member(
            Opcodes.INVOKEVIRTUAL, MixinHeadCallback.CIR, "setReturnValue", "(Ljava/lang/Object;)V");
    private static final Predicate<AbstractInsnNode> CANCEL = BytecodeInstructions.member(
            Opcodes.INVOKEVIRTUAL, MixinHeadCallback.CIR, "cancel", "()V");

    private final int callbackSlot;
    private final Map<AbstractInsnNode, Rewrite> rewrites = new IdentityHashMap<>();
    private final Map<LabelNode, LabelNode> labels = new IdentityHashMap<>();
    private boolean tailReturn;

    private enum Rewrite { DROP, SAVE_SHAPE }

    private ShapeCallbackBody(int callbackSlot) {
        this.callbackSlot = callbackSlot;
    }

    static ShapeCallbackBody match(MethodNode handler, int callbackSlot,
                                   List<Predicate<AbstractInsnNode>> shapeExpression) {
        if ((handler.access & (Opcodes.ACC_STATIC | Opcodes.ACC_SYNCHRONIZED)) != 0
                || handler.tryCatchBlocks != null && !handler.tryCatchBlocks.isEmpty()) {
            return null;
        }
        ShapeCallbackBody result = new ShapeCallbackBody(callbackSlot);
        BytecodeInstructions instructions = BytecodeInstructions.of(handler);
        AbstractInsnNode[] code = instructions.code();
        List<Predicate<AbstractInsnNode>> assignment = new ArrayList<>(shapeExpression.size() + 4);
        assignment.add(load(callbackSlot));
        assignment.addAll(shapeExpression);
        assignment.add(SET_RETURN_VALUE);
        assignment.add(load(callbackSlot));
        assignment.add(CANCEL);
        int assignments = 0;
        for (int index = 0; index < code.length; index++) {
            AbstractInsnNode instruction = code[index];
            if (instruction instanceof VarInsnNode var && var.var == callbackSlot) {
                if (!instructions.matches(index, assignment)) {
                    return null;
                }
                result.rewrites.put(instruction, Rewrite.DROP);
                index += assignment.size() - 3;
                result.rewrites.put(code[index], Rewrite.SAVE_SHAPE);
                result.rewrites.put(code[++index], Rewrite.DROP);
                result.rewrites.put(code[++index], Rewrite.DROP);
                assignments++;
                result.tailReturn = index == code.length - 2 && code[index + 1].getOpcode() == Opcodes.RETURN;
            } else if (instruction instanceof IincInsnNode inc && inc.var == callbackSlot) {
                return null;
            }
        }
        if (assignments == 0) {
            return null;
        }
        result.tailReturn &= assignments == 1;
        instructions.labels().keySet().forEach(label -> result.labels.put(label, new LabelNode()));
        return result;
    }

    void inline(MethodNode target, MixinHeadCallback.Match callback) {
        InsnList replacement = new InsnList();
        MethodNode handler = callback.handler();
        int firstFreshLocal = target.maxLocals;
        int localOffset = firstFreshLocal - callbackSlot - 1;
        int shapeLocal = firstFreshLocal + Math.max(0, handler.maxLocals - callbackSlot - 1);
        int cancelledLocal = shapeLocal + 1;
        LabelNode finish = new LabelNode();
        if (!tailReturn) {
            replacement.add(new InsnNode(Opcodes.ACONST_NULL));
            replacement.add(new VarInsnNode(Opcodes.ASTORE, shapeLocal));
            replacement.add(new InsnNode(Opcodes.ICONST_0));
            replacement.add(new VarInsnNode(Opcodes.ISTORE, cancelledLocal));
        }
        for (AbstractInsnNode instruction : handler.instructions) {
            Rewrite rewrite = rewrites.get(instruction);
            if (rewrite == Rewrite.SAVE_SHAPE) {
                if (tailReturn) {
                    replacement.add(new InsnNode(Opcodes.ARETURN));
                } else {
                    replacement.add(new VarInsnNode(Opcodes.ASTORE, shapeLocal));
                    replacement.add(new InsnNode(Opcodes.ICONST_1));
                    replacement.add(new VarInsnNode(Opcodes.ISTORE, cancelledLocal));
                }
            } else if (instruction instanceof LabelNode label) {
                replacement.add(labels.get(label));
            } else if (rewrite == null && instruction.getOpcode() >= 0) {
                if (instruction.getOpcode() == Opcodes.RETURN) {
                    replacement.add(new JumpInsnNode(Opcodes.GOTO, tailReturn ? callback.resume() : finish));
                    continue;
                }
                AbstractInsnNode copy = instruction.clone(labels);
                if (copy instanceof VarInsnNode var && var.var > callbackSlot) {
                    var.var += localOffset;
                } else if (copy instanceof IincInsnNode inc && inc.var > callbackSlot) {
                    inc.var += localOffset;
                }
                replacement.add(copy);
            }
        }
        if (!tailReturn) {
            replacement.add(finish);
            replacement.add(new VarInsnNode(Opcodes.ILOAD, cancelledLocal));
            replacement.add(new JumpInsnNode(Opcodes.IFEQ, callback.resume()));
            replacement.add(new VarInsnNode(Opcodes.ALOAD, shapeLocal));
            replacement.add(new InsnNode(Opcodes.ARETURN));
        }
        callback.replace(target, replacement);
        target.maxLocals = tailReturn ? shapeLocal : cancelledLocal + 1;
        target.maxStack = Math.max(target.maxStack, handler.maxStack);
    }

    static Predicate<AbstractInsnNode> load(int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == Opcodes.ALOAD && var.var == slot;
    }
}
