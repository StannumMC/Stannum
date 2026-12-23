package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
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
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher for Target 3c ({@code GlStateManager$BooleanState} {@code CallbackInfo}
 * allocation — 2.5%–2.8% of all Render allocations):
 *
 * <p>Inlines Mekalus/Iris {@code MixinBooleanState.iris$setUnknownState(boolean, CallbackInfo)} directly
 * at the head of {@code GlStateManager$BooleanState.m_84590_(boolean)}, eliminating the per-GL-state-toggle
 * {@code new CallbackInfo("m_84590_", true)} allocation while preserving 100% of unknown-state tracking
 * and {@code GL11.glEnable}/{@code glDisable} behavior.
 *
 * <p>Kill-switch: {@code -Dstannum.booleanStateZeroCi=false}.
 */
public final class BooleanStateCirPatcher {
    public static final String PROPERTY = "stannum.booleanStateZeroCi";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    public static final String BOOLEAN_STATE = "com.mojang.blaze3d.platform.GlStateManager$BooleanState";
    public static final String MIXIN_BOOLEAN_STATE = "net.irisshaders.iris.mixin.MixinBooleanState";

    private static final String BOOLEAN_STATE_INTERNAL = BOOLEAN_STATE.replace('.', '/');
    private static final String CI_INTERNAL = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String HANDLER_DESC = "(ZL" + CI_INTERNAL + ";)V";

    private static final List<Predicate<AbstractInsnNode>> CI_ALLOC = List.of(
            node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && CI_INTERNAL.equals(type.desc),
            opcode(DUP),
            node -> node instanceof LdcInsnNode ldc && ldc.cst instanceof String,
            opcode(ICONST_1),
            member(INVOKESPECIAL, CI_INTERNAL, "<init>", "(Ljava/lang/String;Z)V"));

    private BooleanStateCirPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.hasField(BOOLEAN_STATE, "f_84585_", "I")
                && probe.hasField(BOOLEAN_STATE, "f_84586_", "Z")
                && probe.hasMethod(BOOLEAN_STATE, "m_84590_", "(Z)V")
                && probe.hasField(MIXIN_BOOLEAN_STATE, "stateUnknown", "Z")
                && probe.resolveMethod(MIXIN_BOOLEAN_STATE, "iris$setUnknownState", HANDLER_DESC,
                m -> extractUnknownStateField(m, MIXIN_BOOLEAN_STATE.replace('.', '/')) != null) != null;
    }

    /**
     * Rewrites {@code GlStateManager$BooleanState.m_84590_(boolean)} to inline Iris/Mekalus
     * {@code iris$setUnknownState} with zero {@code CallbackInfo} allocation.
     */
    public static boolean patch(ClassNode target) {
        try {
            if (target == null || !BOOLEAN_STATE_INTERNAL.equals(target.name) || !ENABLED) {
                return false;
            }
            MethodNode setEnabled = findMethod(target, "m_84590_", "(Z)V");
            if (setEnabled == null) {
                return false;
            }
            BytecodeInstructions body = BytecodeInstructions.of(setEnabled);
            AbstractInsnNode[] code = body.code();

            int cursor = 0;
            while (cursor <= code.length - 14) {
                if (!body.matches(cursor, CI_ALLOC)
                        || !(code[cursor + 5] instanceof VarInsnNode store)
                        || store.getOpcode() != ASTORE || store.var < 2) {
                    break;
                }
                int ciSlot = store.var;
                if (!variable(ALOAD, 0).test(code[cursor + 6])
                        || !variable(ILOAD, 1).test(code[cursor + 7])
                        || !variable(ALOAD, ciSlot).test(code[cursor + 8])
                        || !(code[cursor + 9] instanceof MethodInsnNode call)
                        || (call.getOpcode() != INVOKEVIRTUAL && call.getOpcode() != INVOKESPECIAL)
                        || !BOOLEAN_STATE_INTERNAL.equals(call.owner)
                        || !HANDLER_DESC.equals(call.desc)
                        || !variable(ALOAD, ciSlot).test(code[cursor + 10])
                        || !member(INVOKEVIRTUAL, CI_INTERNAL, "isCancelled", "()Z").test(code[cursor + 11])
                        || !(code[cursor + 12] instanceof JumpInsnNode branch) || branch.getOpcode() != IFEQ
                        || code[cursor + 13].getOpcode() != RETURN
                        || !Integer.valueOf(cursor + 14).equals(body.labels().get(branch.label))) {
                    break;
                }

                MethodNode handler = findMethod(target, call.name, call.desc);
                if (handler != null && isIrisBooleanStateHandler(call, handler)) {
                    String unknownField = extractUnknownStateField(handler, BOOLEAN_STATE_INTERNAL);
                    if (unknownField == null || !hasField(target, unknownField, "Z")
                            || !isolated(setEnabled, body, cursor, cursor + 13, ciSlot)) {
                        return false;
                    }
                    InsnList inlined = new InsnList();
                    LabelNode disableBranch = new LabelNode();
                    // if (this.<unknownField>) {
                    //     this.f_84586_ = enable;
                    //     this.<unknownField> = false;
                    //     if (enable) GL11.glEnable(this.f_84585_);
                    //     else GL11.glDisable(this.f_84585_);
                    //     return;
                    // }
                    inlined.add(new VarInsnNode(ALOAD, 0));
                    inlined.add(new FieldInsnNode(GETFIELD, BOOLEAN_STATE_INTERNAL, unknownField, "Z"));
                    inlined.add(new JumpInsnNode(IFEQ, branch.label));
                    inlined.add(new VarInsnNode(ALOAD, 0));
                    inlined.add(new VarInsnNode(ILOAD, 1));
                    inlined.add(new FieldInsnNode(PUTFIELD, BOOLEAN_STATE_INTERNAL, "f_84586_", "Z"));
                    inlined.add(new VarInsnNode(ALOAD, 0));
                    inlined.add(new InsnNode(ICONST_0));
                    inlined.add(new FieldInsnNode(PUTFIELD, BOOLEAN_STATE_INTERNAL, unknownField, "Z"));
                    inlined.add(new VarInsnNode(ILOAD, 1));
                    inlined.add(new JumpInsnNode(IFEQ, disableBranch));
                    inlined.add(new VarInsnNode(ALOAD, 0));
                    inlined.add(new FieldInsnNode(GETFIELD, BOOLEAN_STATE_INTERNAL, "f_84585_", "I"));
                    inlined.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glEnable", "(I)V", false));
                    inlined.add(new InsnNode(RETURN));
                    inlined.add(disableBranch);
                    inlined.add(new VarInsnNode(ALOAD, 0));
                    inlined.add(new FieldInsnNode(GETFIELD, BOOLEAN_STATE_INTERNAL, "f_84585_", "I"));
                    inlined.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glDisable", "(I)V", false));
                    inlined.add(new InsnNode(RETURN));

                    replaceRange(setEnabled, code[cursor], code[cursor + 13], inlined);
                    stripFrames(setEnabled);
                    if (setEnabled.localVariables != null) {
                        setEnabled.localVariables.clear();
                    }
                    setEnabled.maxStack = Math.max(setEnabled.maxStack, 2);
                    return true;
                }
                cursor += 14;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("BooleanStateCirPatcher", "GlStateManager$BooleanState.m_84590_", failure);
            return false;
        }
    }

    private static boolean isIrisBooleanStateHandler(MethodInsnNode call, MethodNode handler) {
        String merged = BytecodeInstructions.mergedOwner(handler);
        return merged == null
                ? call.name.endsWith("$iris$setUnknownState")
                : MIXIN_BOOLEAN_STATE.equals(merged);
    }

    /**
     * Verifies the exact 18-instruction body of {@code MixinBooleanState.iris$setUnknownState}
     * and returns the actual (possibly Mixin-renamed) {@code stateUnknown} boolean field name.
     */
    private static String extractUnknownStateField(MethodNode method, String expectedOwner) {
        if ((method.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0 || !HANDLER_DESC.equals(method.desc)) {
            return null;
        }
        if (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return null;
        }
        BytecodeInstructions body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 21) {
            return null;
        }
        if (!variable(ALOAD, 0).test(code[0])
                || !(code[1] instanceof FieldInsnNode readUnknown)
                || readUnknown.getOpcode() != GETFIELD
                || !expectedOwner.equals(readUnknown.owner)
                || !"Z".equals(readUnknown.desc)) {
            return null;
        }
        String unknownField = readUnknown.name;
        boolean matches = code[2].getOpcode() == IFEQ && body.jumpsTo(2, 20)
                && body.matches(3, List.of(
                variable(ALOAD, 2),
                member(INVOKEVIRTUAL, CI_INTERNAL, "cancel", "()V"),
                variable(ALOAD, 0),
                variable(ILOAD, 1),
                member(PUTFIELD, expectedOwner, "f_84586_", "Z"),
                variable(ALOAD, 0),
                opcode(ICONST_0),
                member(PUTFIELD, expectedOwner, unknownField, "Z"),
                variable(ILOAD, 1),
                opcode(IFEQ)))
                && body.jumpsTo(12, 17)
                && body.matches(13, List.of(
                variable(ALOAD, 0),
                member(GETFIELD, expectedOwner, "f_84585_", "I"),
                member(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glEnable", "(I)V"),
                opcode(GOTO)))
                && body.jumpsTo(16, 20)
                && body.matches(17, List.of(
                variable(ALOAD, 0),
                member(GETFIELD, expectedOwner, "f_84585_", "I"),
                member(INVOKESTATIC, "org/lwjgl/opengl/GL11", "glDisable", "(I)V")))
                && code[20].getOpcode() == RETURN;
        return matches ? unknownField : null;
    }

    private static boolean isolated(MethodNode target, BytecodeInstructions body, int start, int end, int local) {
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

    private static boolean hasField(ClassNode owner, String name, String desc) {
        if (owner.fields == null) {
            return false;
        }
        for (FieldNode f : owner.fields) {
            if (name.equals(f.name) && desc.equals(f.desc)) {
                return true;
            }
        }
        return false;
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
