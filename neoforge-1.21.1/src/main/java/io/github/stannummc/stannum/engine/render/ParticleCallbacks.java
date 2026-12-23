package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import org.objectweb.asm.Type;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/** Replace a read-only cancellable particle HEAD callback with its equivalent boolean result. */
public final class ParticleCallbacks {
    private static final String SODIUM = "net.caffeinemc.mods.sodium.mixin.features.render.particle.SingleQuadParticleMixin";
    private static final String EMBEDDIUM = "org.embeddedt.embeddium.impl.mixin.features.render.particle.BillboardParticleMixin";
    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final List<Predicate<AbstractInsnNode>> CI_ALLOCATION = List.of(
            node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && CI_INTERNAL.equals(type.desc),
            opcode(DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            opcode(ICONST_1),
            member(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V"));

    private static final int STATE_UNREACHED = 0;
    private static final int STATE_FALSE = 1;
    private static final int STATE_TRUE = 2;
    private static final int STATE_MIXED = 3;

    private ParticleCallbacks() {}

    public static boolean matches(BytecodeProbe probe) {
        String particle = "net.minecraft.client.particle.SingleQuadParticle";
        return probe.hasMethod(particle, "render", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V")
                && (probe.hasMethod(SODIUM, "render", null) || probe.hasMethod(EMBEDDIUM, "renderRotatedQuadFast", null));
    }

    public static void patch(ClassNode owner) {
        for (var method : List.copyOf(owner.methods)) {
            if ((method.access & ACC_STATIC) != 0 || !method.desc.endsWith(")V")
                    || !(method.name.equals("render") || method.name.equals("renderRotatedQuad"))) continue;
            BytecodeInstructions body = BytecodeInstructions.of(method);
            var code = body.code();
            var args = Type.getArgumentTypes(method.desc);
            int slot = args.length + 1;
            int end = slot + 11;
            if (code.length <= end + 1 || !body.matches(0, CI_ALLOCATION)
                    || !(code[5] instanceof VarInsnNode store) || store.getOpcode() != ASTORE
                    || store.var < slot || !variable(ALOAD, 0).test(code[6])) continue;
            boolean valid = true;
            for (int i = 0; i < args.length; i++) {
                if (args[i].getSize() != 1 || !variable(args[i].getOpcode(ILOAD), i + 1).test(code[7 + i])) {
                    valid = false;
                    break;
                }
            }
            if (!valid || !variable(ALOAD, store.var).test(code[end - 5])
                    || !(code[end - 4] instanceof MethodInsnNode call)
                    || (call.getOpcode() != INVOKEVIRTUAL && call.getOpcode() != INVOKESPECIAL)
                    || !owner.name.equals(call.owner)
                    || !call.desc.equals(method.desc.substring(0, method.desc.length() - 2) + "L" + CI_INTERNAL + ";)V")
                    || !variable(ALOAD, store.var).test(code[end - 3])
                    || !member(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z").test(code[end - 2])
                    || !(code[end - 1] instanceof JumpInsnNode branch) || branch.getOpcode() != IFEQ
                    || code[end].getOpcode() != RETURN || !Integer.valueOf(end + 1).equals(body.labels().get(branch.label))
                    || !isolatedLocal(method, body, 0, end, store.var)) continue;
            var handler = findMethod(owner, call.name, call.desc);
            if (handler == null || (handler.access & (ACC_STATIC | ACC_SYNCHRONIZED | ACC_ABSTRACT | ACC_NATIVE)) != 0) continue;
            String source = BytecodeInstructions.mergedOwner(handler);
            if (!SODIUM.equals(source) && !EMBEDDIUM.equals(source)) continue;
            String name = handler.name + "$stannumNoCi";
            String desc = method.desc.substring(0, method.desc.length() - 1) + "Z";
            if (findMethod(owner, name, desc) != null) continue;
            MethodNode fast = buildZeroCiHandler(handler, name, desc, slot);
            if (fast == null) continue;
            owner.methods.add(fast);
            var replacement = new InsnList();
            for (int i = 0; i < slot; i++) replacement.add(code[6 + i].clone(null));
            replacement.add(new MethodInsnNode(INVOKESPECIAL, owner.name, name, desc, false));
            replacement.add(new JumpInsnNode(IFEQ, branch.label));
            replacement.add(new InsnNode(RETURN));
            replaceRange(method, code[0], code[end], replacement);
        }
    }

    private static MethodNode buildZeroCiHandler(MethodNode original, String newName, String fastDesc, int slot) {
        BytecodeInstructions body = BytecodeInstructions.of(original);
        AbstractInsnNode[] code = body.code();
        if (code.length == 0) {
            return null;
        }

        // Verify the CallbackInfo slot is ONLY used in a single `ALOAD slot; INVOKEVIRTUAL CallbackInfo.cancel()V`.
        int cancelIndex = -1;
        for (int i = 0; i < code.length; i++) {
            AbstractInsnNode insn = code[i];
            if (insn instanceof VarInsnNode var && var.var == slot) {
                if (var.getOpcode() != ALOAD || i + 1 >= code.length
                        || !member(INVOKEVIRTUAL, CI_INTERNAL, "cancel", "()V").test(code[i + 1])
                        || cancelIndex >= 0) {
                    return null;
                }
                cancelIndex = i;
            } else if (insn instanceof IincInsnNode inc && inc.var == slot) {
                return null;
            }
        }
        if (cancelIndex < 0) {
            return null;
        }

        // Forward CFG dataflow to classify cancelled state at every instruction.
        int n = code.length;
        int[] states = new int[n];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        states[0] = STATE_FALSE;
        queue.add(0);

        // Precompute try-catch handler entries for each instruction index.
        List<int[]> catchRanges = new ArrayList<>();
        if (original.tryCatchBlocks != null) {
            for (TryCatchBlockNode tc : original.tryCatchBlocks) {
                Integer s = body.labels().get(tc.start);
                Integer e = body.labels().get(tc.end);
                Integer h = body.labels().get(tc.handler);
                if (s == null || e == null || h == null) {
                    return null;
                }
                catchRanges.add(new int[]{s, e, h});
            }
        }

        while (!queue.isEmpty()) {
            int idx = queue.removeFirst();
            int inState = states[idx];
            int outState = (idx == cancelIndex + 1) ? STATE_TRUE : inState;
            AbstractInsnNode insn = code[idx];
            int op = insn.getOpcode();

            for (int[] tc : catchRanges) {
                if (idx >= tc[0] && idx < tc[1]) {
                    propagate(states, queue, tc[2], outState);
                }
            }

            if (op == RETURN || op == ATHROW) {
                continue;
            }
            if (insn instanceof JumpInsnNode jump) {
                Integer targetIdx = body.labels().get(jump.label);
                if (targetIdx == null) {
                    return null;
                }
                propagate(states, queue, targetIdx, outState);
                if (op != GOTO && idx + 1 < n) {
                    propagate(states, queue, idx + 1, outState);
                }
            } else if (insn instanceof TableSwitchInsnNode ts) {
                Integer dflt = body.labels().get(ts.dflt);
                if (dflt == null) return null;
                propagate(states, queue, dflt, outState);
                for (LabelNode l : ts.labels) {
                    Integer li = body.labels().get(l);
                    if (li == null) return null;
                    propagate(states, queue, li, outState);
                }
            } else if (insn instanceof LookupSwitchInsnNode ls) {
                Integer dflt = body.labels().get(ls.dflt);
                if (dflt == null) return null;
                propagate(states, queue, dflt, outState);
                for (LabelNode l : ls.labels) {
                    Integer li = body.labels().get(l);
                    if (li == null) return null;
                    propagate(states, queue, li, outState);
                }
            } else if (idx + 1 < n) {
                propagate(states, queue, idx + 1, outState);
            }
        }

        // Verify cancel site is reachable with definite FALSE state and every reachable RETURN is definite.
        if (states[cancelIndex] != STATE_FALSE) {
            return null;
        }
        for (int i = 0; i < n; i++) {
            if (code[i].getOpcode() == RETURN) {
                if (states[i] == STATE_MIXED) {
                    return null;
                }
            }
        }

        // Clone instructions into new private boolean method.
        MethodNode clone = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, newName, fastDesc, null, null);
        original.accept(clone);
        clone.access = ACC_PRIVATE | ACC_SYNTHETIC;
        clone.name = newName;
        clone.desc = fastDesc;
        clone.signature = null;
        clone.visibleAnnotations = null;
        clone.invisibleAnnotations = null;
        clone.localVariables = null;
        stripFrames(clone);

        BytecodeInstructions clonedBody = BytecodeInstructions.of(clone);
        AbstractInsnNode[] clonedCode = clonedBody.code();
        if (clonedCode.length != n) {
            return null;
        }

        // Remove `ALOAD slot; INVOKEVIRTUAL CallbackInfo.cancel()V`
        clone.instructions.remove(clonedCode[cancelIndex]);
        clone.instructions.remove(clonedCode[cancelIndex + 1]);

        // Rewrite every RETURN to ICONST_0/ICONST_1 + IRETURN
        for (int i = 0; i < n; i++) {
            if (clonedCode[i].getOpcode() == RETURN) {
                int retVal = (states[i] == STATE_TRUE) ? ICONST_1 : ICONST_0;
                clone.instructions.insertBefore(clonedCode[i], new InsnNode(retVal));
                clone.instructions.set(clonedCode[i], new InsnNode(IRETURN));
            }
        }
        clone.maxStack = Math.max(original.maxStack, 2);
        clone.maxLocals = Math.max(original.maxLocals, 5);
        return clone;
    }

    private static void propagate(int[] states, ArrayDeque<Integer> queue, int targetIdx, int incoming) {
        if (targetIdx < 0 || targetIdx >= states.length) {
            return;
        }
        int prev = states[targetIdx];
        int next = prev | incoming;
        if (next != prev) {
            states[targetIdx] = next;
            queue.addLast(targetIdx);
        }
    }

    private static boolean isolatedLocal(MethodNode target, BytecodeInstructions body,
                                         int start, int end, int local) {
        AbstractInsnNode[] code = body.code();
        Predicate<LabelNode> entersInterior = label -> {
            Integer idx = body.labels().get(label);
            return idx != null && start < idx && idx <= end;
        };
        for (int i = 0; i < code.length; i++) {
            if (start <= i && i <= end) {
                continue;
            }
            AbstractInsnNode node = code[i];
            if (node instanceof VarInsnNode var && var.var == local
                    || node instanceof IincInsnNode inc && inc.var == local
                    || node instanceof JumpInsnNode jump && entersInterior.test(jump.label)
                    || node instanceof TableSwitchInsnNode table && (entersInterior.test(table.dflt)
                    || table.labels.stream().anyMatch(entersInterior))
                    || node instanceof LookupSwitchInsnNode lookup && (entersInterior.test(lookup.dflt)
                    || lookup.labels.stream().anyMatch(entersInterior))) {
                return false;
            }
        }
        return target.tryCatchBlocks == null || target.tryCatchBlocks.stream().noneMatch(tc ->
                entersInterior.test(tc.handler)
                        || body.labels().getOrDefault(tc.start, code.length) <= end
                        && body.labels().getOrDefault(tc.end, 0) > start);
    }

    private static void stripFrames(MethodNode method) {
        for (AbstractInsnNode node = method.instructions.getFirst(); node != null; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            node = next;
        }
    }

    private static void replaceRange(MethodNode method, AbstractInsnNode first, AbstractInsnNode last,
                                     InsnList replacement) {
        method.instructions.insertBefore(first, replacement);
        for (AbstractInsnNode node = first; ; ) {
            AbstractInsnNode next = node.getNext();
            if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            if (node == last) {
                return;
            }
            node = next;
        }
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        if (owner.methods == null) {
            return null;
        }
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}
