package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Matches cancellable HEAD {@code CallbackInfoReturnable} blocks emitted by Mixin on both static and
 * instance methods returning primitive {@code int} or {@code boolean} (including 2-slot {@code long}/{@code double}
 * parameters), and replaces them cleanly without leaving any {@code CallbackInfoReturnable} allocation behind.
 */
public final class MixinPrimitiveHeadCallback {
    static final String CI = MixinHeadCallback.CI;
    static final String CIR = MixinHeadCallback.CIR;

    private static final List<Predicate<AbstractInsnNode>> ALLOCATION = List.of(
            node -> node instanceof TypeInsnNode type && node.getOpcode() == Opcodes.NEW && CIR.equals(type.desc),
            BytecodeInstructions.opcode(Opcodes.DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            BytecodeInstructions.opcode(Opcodes.ICONST_1),
            BytecodeInstructions.member(Opcodes.INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;Z)V"));

    private static final Predicate<AbstractInsnNode> CANCELLED =
            BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CI, "isCancelled", "()Z")
                    .or(BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CIR, "isCancelled", "()Z"));

    public record Match(AbstractInsnNode allocation, AbstractInsnNode last, LabelNode resume, MethodNode handler) {
        public void replace(MethodNode target, InsnList replacement) {
            target.instructions.insertBefore(allocation, replacement);
            for (AbstractInsnNode node = allocation; ; ) {
                AbstractInsnNode next = node.getNext();
                if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                    target.instructions.remove(node);
                }
                if (node == last) {
                    return;
                }
                node = next;
            }
        }
    }

    private record Block(int start, int end, int local, LabelNode resume, MethodInsnNode invocation) {}

    private MixinPrimitiveHeadCallback() {}

    public static Match findUnique(ClassNode owner, MethodNode target, BiPredicate<MethodInsnNode, MethodNode> accepts) {
        if (owner == null || target == null || target.instructions == null || target.instructions.size() == 0) {
            return null;
        }
        Type returnType = Type.getReturnType(target.desc);
        String returnAccessor;
        String returnDesc;
        if (returnType.equals(Type.INT_TYPE)) {
            returnAccessor = "getReturnValueI";
            returnDesc = "()I";
        } else if (returnType.equals(Type.BOOLEAN_TYPE)) {
            returnAccessor = "getReturnValueZ";
            returnDesc = "()Z";
        } else {
            return null;
        }

        boolean isStatic = (target.access & Opcodes.ACC_STATIC) != 0;
        Type[] argTypes = Type.getArgumentTypes(target.desc);
        String callbackDesc = MixinHeadCallback.handlerDescriptor(target.desc);
        BytecodeInstructions instructions = BytecodeInstructions.of(target);
        AbstractInsnNode[] code = instructions.code();

        Match result = null;
        for (int cursor = 0; cursor < code.length; cursor++) {
            Block block = parse(instructions, owner.name, cursor, isStatic, argTypes,
                    callbackDesc, returnAccessor, returnDesc);
            if (block == null) {
                continue;
            }
            MethodInsnNode invocation = block.invocation();
            MethodNode handler = findMethod(owner, invocation.name, invocation.desc);
            if (handler != null && accepts.test(invocation, handler)) {
                if (result != null || !isolated(target, instructions, block)) {
                    return null;
                }
                result = new Match(code[block.start()], code[block.end()], block.resume(), handler);
            }
            cursor = block.end();
        }
        return result;
    }

    public static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner == null || owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static Block parse(BytecodeInstructions instructions, String owner, int start, boolean isStatic,
                               Type[] argTypes, String callbackDesc, String returnAccessor, String returnDesc) {
        AbstractInsnNode[] code = instructions.code();
        int paramLoadCount = (isStatic ? 0 : 1) + argTypes.length;
        int minLength = 6 + paramLoadCount + 9;
        if (code.length - start < minLength || !instructions.matches(start, ALLOCATION)
                || !(code[start + 5] instanceof VarInsnNode store)
                || store.getOpcode() != Opcodes.ASTORE) {
            return null;
        }

        int paramSlots = isStatic ? 0 : 1;
        for (Type argType : argTypes) {
            paramSlots += argType.getSize();
        }
        if (store.var < paramSlots) {
            return null;
        }

        int cursor = start + 6;
        int slot = 0;
        if (!isStatic) {
            if (!varLoad(code[cursor++], Opcodes.ALOAD, 0)) {
                return null;
            }
            slot = 1;
        }
        for (Type argType : argTypes) {
            if (!varLoad(code[cursor++], argType.getOpcode(Opcodes.ILOAD), slot)) {
                return null;
            }
            slot += argType.getSize();
        }

        if (!varLoad(code[cursor++], Opcodes.ALOAD, store.var)
                || !(code[cursor++] instanceof MethodInsnNode call)
                || !matchesCallOpcode(isStatic, call.getOpcode())
                || !owner.equals(call.owner)
                || !callbackDesc.equals(call.desc)
                || !call.name.startsWith("handler$")
                || !varLoad(code[cursor++], Opcodes.ALOAD, store.var)
                || !CANCELLED.test(code[cursor++])
                || !(code[cursor++] instanceof JumpInsnNode branch)
                || branch.getOpcode() != Opcodes.IFEQ
                || !varLoad(code[cursor++], Opcodes.ALOAD, store.var)
                || !BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CIR, returnAccessor, returnDesc)
                        .test(code[cursor++])
                || code[cursor].getOpcode() != Opcodes.IRETURN
                || !Integer.valueOf(cursor + 1).equals(instructions.labels().get(branch.label))) {
            return null;
        }
        return new Block(start, cursor, store.var, branch.label, call);
    }

    private static boolean matchesCallOpcode(boolean isStatic, int opcode) {
        return isStatic
                ? opcode == Opcodes.INVOKESTATIC
                : (opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKESPECIAL);
    }

    private static boolean varLoad(AbstractInsnNode node, int expectedOpcode, int expectedSlot) {
        return node instanceof VarInsnNode variable
                && variable.getOpcode() == expectedOpcode
                && variable.var == expectedSlot;
    }

    private static boolean isolated(MethodNode target, BytecodeInstructions instructions, Block block) {
        AbstractInsnNode[] code = instructions.code();
        Predicate<LabelNode> entersInterior = label -> {
            Integer index = instructions.labels().get(label);
            return index != null && block.start() < index && index <= block.end();
        };
        for (int i = 0; i < code.length; i++) {
            if (block.start() <= i && i <= block.end()) {
                continue;
            }
            AbstractInsnNode node = code[i];
            if (node instanceof VarInsnNode variable && variable.var == block.local()
                    || node instanceof IincInsnNode increment && increment.var == block.local()
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode table && (entersInterior.test(table.dflt)
                    || table.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode lookup && (entersInterior.test(lookup.dflt)
                    || lookup.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return target.tryCatchBlocks == null || target.tryCatchBlocks.stream().noneMatch(handler ->
                entersInterior.test(handler.handler)
                        || instructions.labels().getOrDefault(handler.start, code.length) <= block.end()
                        && instructions.labels().getOrDefault(handler.end, 0) > block.start());
    }
}
