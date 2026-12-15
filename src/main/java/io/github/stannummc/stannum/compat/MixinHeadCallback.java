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

/** Matches the cancellable, reference-returning HEAD callback emitted by Mixin. */
public final class MixinHeadCallback {
    public static final String CI = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    public static final String CIR = CI + "Returnable";

    private static final List<Predicate<AbstractInsnNode>> ALLOCATION = List.of(
            node -> node instanceof TypeInsnNode type && node.getOpcode() == Opcodes.NEW && CIR.equals(type.desc),
            BytecodeInstructions.opcode(Opcodes.DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            BytecodeInstructions.opcode(Opcodes.ICONST_1),
            BytecodeInstructions.member(Opcodes.INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;Z)V"));

    private static final Predicate<AbstractInsnNode> CANCELLED =
            BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CI, "isCancelled", "()Z")
                    .or(BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CIR, "isCancelled", "()Z"));
    private static final Predicate<AbstractInsnNode> RETURN_VALUE =
            BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, CIR, "getReturnValue", "()Ljava/lang/Object;");

    record Match(AbstractInsnNode allocation, AbstractInsnNode last, LabelNode resume, MethodNode handler) {
        void replace(MethodNode target, InsnList replacement) {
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

    private MixinHeadCallback() {}

    static Match findUnique(ClassNode owner, MethodNode target, BiPredicate<MethodInsnNode, MethodNode> accepts) {
        BytecodeInstructions instructions = BytecodeInstructions.of(target);
        int args = Type.getArgumentTypes(target.desc).length;
        String callbackDesc = handlerDescriptor(target.desc);
        String returnType = Type.getReturnType(target.desc).getInternalName();
        Match result = null;
        int cursor = 0;
        while (cursor < instructions.code().length) {
            Block block = parse(instructions, owner.name, cursor, args, callbackDesc, returnType);
            if (block == null) {
                break;
            }
            MethodInsnNode invocation = block.invocation();
            MethodNode handler = findMethod(owner, invocation.name, invocation.desc);
            if (handler != null && accepts.test(invocation, handler)) {
                if (result != null || !isolated(target, instructions, block)) {
                    return null;
                }
                result = new Match(instructions.code()[cursor], instructions.code()[block.end()], block.resume(), handler);
            }
            cursor = block.end() + 1;
        }
        return result;
    }

    public static String handlerDescriptor(String targetDesc) {
        return targetDesc.substring(0, targetDesc.indexOf(')')) + "L" + CIR + ";)V";
    }

    public static boolean belongsTo(MethodNode handler, String expectedMixin, boolean matchesLegacyName) {
        String merged = BytecodeInstructions.mergedOwner(handler);
        return merged == null ? matchesLegacyName : expectedMixin.equals(merged);
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }

    private static Block parse(BytecodeInstructions instructions, String owner, int start, int args,
                               String callbackDesc, String returnType) {
        AbstractInsnNode[] code = instructions.code();
        if (code.length - start < args + 15 || !instructions.matches(start, ALLOCATION)
                || !(code[start + 5] instanceof VarInsnNode store)
                || store.getOpcode() != Opcodes.ASTORE || store.var <= args) {
            return null;
        }
        int cursor = start + 6;
        for (int slot = 0; slot <= args; slot++) {
            if (!load(code[cursor++], slot)) {
                return null;
            }
        }
        if (!load(code[cursor++], store.var) || !(code[cursor++] instanceof MethodInsnNode call)
                || (call.getOpcode() != Opcodes.INVOKEVIRTUAL && call.getOpcode() != Opcodes.INVOKESPECIAL)
                || !owner.equals(call.owner) || !callbackDesc.equals(call.desc) || !call.name.startsWith("handler$")
                || !load(code[cursor++], store.var) || !CANCELLED.test(code[cursor++])
                || !(code[cursor++] instanceof JumpInsnNode branch) || branch.getOpcode() != Opcodes.IFEQ
                || !load(code[cursor++], store.var) || !RETURN_VALUE.test(code[cursor++])) {
            return null;
        }
        if (code[cursor] instanceof TypeInsnNode cast && cast.getOpcode() == Opcodes.CHECKCAST
                && returnType.equals(cast.desc)) {
            cursor++;
        }
        if (cursor == code.length || code[cursor].getOpcode() != Opcodes.ARETURN
                || !Integer.valueOf(cursor + 1).equals(instructions.labels().get(branch.label))) {
            return null;
        }
        return new Block(start, cursor, store.var, branch.label, call);
    }

    private static boolean load(AbstractInsnNode node, int slot) {
        return node instanceof VarInsnNode variable && node.getOpcode() == Opcodes.ALOAD && variable.var == slot;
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
