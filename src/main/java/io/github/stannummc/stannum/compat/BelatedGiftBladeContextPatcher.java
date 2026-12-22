package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/**
 * Atomic ASM {@code postApply} patcher for {@code a_belated_gift}'s {@code BladeRenderContext}.
 *
 * <p>Prepends zero-allocation fast-path dispatches to {@link BelatedGiftBladeContextCompat} at the
 * head of {@code enter}, {@code exit}, and {@code supportsStaticLighting} while preserving the
 * untouched original bodies as clean runtime fallbacks when the kill-switch or circuit breaker trips.
 */
public final class BelatedGiftBladeContextPatcher {
    public static final String PROPERTY = BelatedGiftBladeContextCompat.PROPERTY;
    public static final String TARGET = BelatedGiftBladeContextCompat.TARGET;

    private static final String TARGET_INTERNAL = TARGET.replace('.', '/');
    private static final String COMPAT_INTERNAL =
            BelatedGiftBladeContextCompat.class.getName().replace('.', '/');
    private static final String DISPLAY_CONTEXT_INTERNAL = "net/minecraft/world/item/ItemDisplayContext";
    private static final String DISPLAY_CONTEXT_DESC = "L" + DISPLAY_CONTEXT_INTERNAL + ";";
    private static final String ENTER_DESC = "(" + DISPLAY_CONTEXT_DESC + ")V";
    private static final String EXIT_DESC = "()V";
    private static final String SUPPORTS_DESC = "()Z";

    private BelatedGiftBladeContextPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        try {
            if (probe == null) {
                return false;
            }
            if (matchesFrameStack(probe.findClass(TARGET))) {
                return true;
            }
            return probe.hasField(TARGET, "CONTEXTS", "Ljava/lang/ThreadLocal;")
                    && probe.resolveMethod(TARGET, "enter", ENTER_DESC,
                            BelatedGiftBladeContextPatcher::matchesEnter) != null
                    && probe.resolveMethod(TARGET, "exit", EXIT_DESC,
                            BelatedGiftBladeContextPatcher::matchesExit) != null
                    && probe.resolveMethod(TARGET, "supportsStaticLighting", SUPPORTS_DESC,
                            BelatedGiftBladeContextPatcher::matchesSupports) != null;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("belatedGiftFastContext", TARGET, failure);
            return false;
        }
    }

    public static boolean patch(ClassNode target) {
        try {
            if (target == null
                    || !TARGET_INTERNAL.equals(target.name)
                    || !Boolean.parseBoolean(System.getProperty(PROPERTY, "true"))
                    || target.methods == null) {
                return false;
            }
            MethodNode enter = null;
            MethodNode exit = null;
            MethodNode supports = null;
            for (MethodNode method : target.methods) {
                if ("enter".equals(method.name) && ENTER_DESC.equals(method.desc)) {
                    enter = method;
                } else if ("exit".equals(method.name) && EXIT_DESC.equals(method.desc)) {
                    exit = method;
                } else if ("supportsStaticLighting".equals(method.name) && SUPPORTS_DESC.equals(method.desc)) {
                    supports = method;
                }
            }
            // 1.1 keeps per-frame blade, lighting and suppression state in its own deque.
            // Keep the empty deque after poll() clears the last frame, never the frame itself.
            if (exit != null && matchesFrameStack(target)) {
                AbstractInsnNode[] code = BytecodeInstructions.of(exit).code();
                for (int i = 7; i < 12; i++) {
                    exit.instructions.remove(code[i]);
                }
                return true;
            }

            // Atomic validation: verify ALL three methods match unmodified upstream structure before mutating any.
            if (enter == null || exit == null || supports == null
                    || !matchesEnter(enter)
                    || !matchesExit(exit)
                    || !matchesSupports(supports)) {
                return false;
            }

            prependVoidFastPath(enter, true, "tryEnter", "(" + DISPLAY_CONTEXT_DESC + ")Z");
            prependVoidFastPath(exit, false, "tryExit", "()Z");
            prependBooleanFastPath(supports, "trySupportsStaticLighting");
            return true;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("belatedGiftFastContext",
                    target == null ? TARGET : target.name, failure);
            return false;
        }
    }

    private static void prependVoidFastPath(MethodNode method, boolean passArg0, String helperName, String helperDesc) {
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        if (passArg0) {
            prefix.add(new VarInsnNode(ALOAD, 0));
        }
        prefix.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, helperName, helperDesc, false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        method.instructions.insert(prefix);
        method.maxStack = Math.max(method.maxStack, 2);
    }

    private static void prependBooleanFastPath(MethodNode method, String helperName) {
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, helperName, "()I", false));
        prefix.add(new InsnNode(DUP));
        prefix.add(new JumpInsnNode(IFLT, fallback));
        prefix.add(new InsnNode(IRETURN));
        prefix.add(fallback);
        prefix.add(new InsnNode(POP));
        method.instructions.insert(prefix);
        method.maxStack = Math.max(method.maxStack, 2);
    }

    private static boolean matchesFrameStack(ClassNode target) {
        if (target == null || !TARGET_INTERNAL.equals(target.name)) return false;
        int flags = ACC_PRIVATE | ACC_STATIC | ACC_FINAL;
        if (target.fields.stream().noneMatch(f -> "CONTEXTS".equals(f.name)
                && "Ljava/lang/ThreadLocal;".equals(f.desc) && (f.access & flags) == flags)) return false;
        boolean init = false, exit = false, frame = false;
        for (MethodNode method : target.methods) {
            if ("<clinit>".equals(method.name)) {
                var body = BytecodeInstructions.of(method);
                init = method.tryCatchBlocks.isEmpty() && body.code().length == 4 && body.matches(0, List.of(
                        node -> node instanceof InvokeDynamicInsnNode indy
                                && BytecodeInstructions.LAMBDA_METAFACTORY.equals(indy.bsm)
                                && "get".equals(indy.name) && "()Ljava/util/function/Supplier;".equals(indy.desc)
                                && indy.bsmArgs.length == 3
                                && new Handle(H_NEWINVOKESPECIAL, "java/util/ArrayDeque", "<init>", "()V", false)
                                        .equals(indy.bsmArgs[1]),
                        member(INVOKESTATIC, "java/lang/ThreadLocal", "withInitial",
                                "(Ljava/util/function/Supplier;)Ljava/lang/ThreadLocal;"),
                        member(PUTSTATIC, TARGET_INTERNAL, "CONTEXTS", "Ljava/lang/ThreadLocal;"),
                        opcode(RETURN)));
            } else if ("exit".equals(method.name) && EXIT_DESC.equals(method.desc)) {
                exit = method.tryCatchBlocks.isEmpty() && matchesExit(method);
            } else if ("enter".equals(method.name) && ("(" + DISPLAY_CONTEXT_DESC + "Z)V").equals(method.desc)) {
                frame = (method.access & ACC_STATIC) != 0;
            }
        }
        return init && exit && frame;
    }

    private static boolean matchesEnter(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !ENTER_DESC.equals(method.desc)) {
            return false;
        }
        var body = BytecodeInstructions.of(method);
        return body.code().length == 6
                && body.matches(0, List.of(
                member(GETSTATIC, TARGET_INTERNAL, "CONTEXTS", "Ljava/lang/ThreadLocal;"),
                member(INVOKEVIRTUAL, "java/lang/ThreadLocal", "get", "()Ljava/lang/Object;"),
                checkcast("java/util/Deque"),
                local(ALOAD, 0),
                member(INVOKEINTERFACE, "java/util/Deque", "push", "(Ljava/lang/Object;)V"),
                opcode(RETURN)));
    }

    private static boolean matchesExit(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !EXIT_DESC.equals(method.desc)) {
            return false;
        }
        var body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 13 || !(code[3] instanceof VarInsnNode store) || store.getOpcode() != ASTORE) {
            return false;
        }
        int slot = store.var;
        return body.matches(0, List.of(
                member(GETSTATIC, TARGET_INTERNAL, "CONTEXTS", "Ljava/lang/ThreadLocal;"),
                member(INVOKEVIRTUAL, "java/lang/ThreadLocal", "get", "()Ljava/lang/Object;"),
                checkcast("java/util/Deque"),
                local(ASTORE, slot),
                local(ALOAD, slot),
                member(INVOKEINTERFACE, "java/util/Deque", "poll", "()Ljava/lang/Object;"),
                opcode(POP),
                local(ALOAD, slot),
                member(INVOKEINTERFACE, "java/util/Deque", "isEmpty", "()Z"),
                opcode(IFEQ)))
                && body.jumpsTo(9, 12)
                && body.matches(10, List.of(
                member(GETSTATIC, TARGET_INTERNAL, "CONTEXTS", "Ljava/lang/ThreadLocal;"),
                member(INVOKEVIRTUAL, "java/lang/ThreadLocal", "remove", "()V")))
                && body.matches(12, List.of(opcode(RETURN)));
    }

    private static boolean matchesSupports(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !SUPPORTS_DESC.equals(method.desc)) {
            return false;
        }
        var body = BytecodeInstructions.of(method);
        AbstractInsnNode[] code = body.code();
        if (code.length != 18 || !(code[5] instanceof VarInsnNode store) || store.getOpcode() != ASTORE) {
            return false;
        }
        int slot = store.var;
        return body.matches(0, List.of(
                member(GETSTATIC, TARGET_INTERNAL, "CONTEXTS", "Ljava/lang/ThreadLocal;"),
                member(INVOKEVIRTUAL, "java/lang/ThreadLocal", "get", "()Ljava/lang/Object;"),
                checkcast("java/util/Deque"),
                member(INVOKEINTERFACE, "java/util/Deque", "peek", "()Ljava/lang/Object;"),
                checkcast(DISPLAY_CONTEXT_INTERNAL),
                local(ASTORE, slot),
                local(ALOAD, slot),
                opcode(IFNULL)))
                && body.jumpsTo(7, 14)
                && body.matches(8, List.of(
                local(ALOAD, slot),
                member(GETSTATIC, DISPLAY_CONTEXT_INTERNAL, "FIXED", DISPLAY_CONTEXT_DESC),
                opcode(IF_ACMPEQ)))
                && body.jumpsTo(10, 14)
                && body.matches(11, List.of(
                local(ALOAD, slot),
                member(GETSTATIC, DISPLAY_CONTEXT_INTERNAL, "GUI", DISPLAY_CONTEXT_DESC),
                opcode(IF_ACMPNE)))
                && body.jumpsTo(13, 16)
                && body.matches(14, List.of(opcode(ICONST_1), opcode(GOTO)))
                && body.jumpsTo(15, 17)
                && body.matches(16, List.of(opcode(ICONST_0)))
                && body.matches(17, List.of(opcode(IRETURN)));
    }

    private static Predicate<AbstractInsnNode> checkcast(String internal) {
        return node -> node instanceof TypeInsnNode type && type.getOpcode() == CHECKCAST && internal.equals(type.desc);
    }

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }
}
