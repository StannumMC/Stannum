package io.github.stannummc.stannum.compat.superbwarfare;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.function.Predicate;

/** Verifies that the optional shell and native ticket hooks were both woven into their tick methods. */
public final class SbwCannonHooks {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/MixinEngine");
    private static final String PROJECTILE_PACKAGE = "com/atsuishio/superbwarfare/entity/projectile/";
    private static final String SHELL = PROJECTILE_PACKAGE + "CannonShellEntity";
    private static final String FAST = PROJECTILE_PACKAGE + "FastThrowableProjectile";
    private static final String SHELL_TYPE = "L" + SHELL + "$Type;";
    private static final String TICK = "m_8119_";
    private static final String MIXIN_PACKAGE = "io.github.stannummc.stannum.mixin.superbwarfare.";
    static final String SHELL_MIXIN = MIXIN_PACKAGE + "SuperbWarfareCannonShellChunkMixin";
    static final String TICKET_MIXIN = MIXIN_PACKAGE + "SuperbWarfareCannonTicketMixin";
    static final String SHELL_HANDLER = "stannum$waitForCannonPath";
    static final String TICKET_HANDLER = "stannum$skipNativeCannonLoading";
    static final String SHELL_HANDLER_DESC = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    static final String TICKET_HANDLER_DESC = "(L" + FAST + ";)Z";

    private static final Predicate<AbstractInsnNode> SUPER_TICK =
            BytecodeInstructions.member(Opcodes.INVOKESPECIAL, FAST, TICK, "()V");
    private static final Predicate<AbstractInsnNode> NATIVE_TICKET =
            BytecodeInstructions.member(Opcodes.INVOKEVIRTUAL, FAST, "forceLoadChunk", "()Z");

    private static final int SHELL_HOOK = 1;
    private static final int TICKET_HOOK = 2;
    private static volatile int confirmed;

    private SbwCannonHooks() {}

    public static boolean isCompatible(BytecodeProbe probe) {
        ClassNode shell = probe.findClass(SHELL);
        return shell != null && FAST.equals(shell.superName)
                && probe.hasField(SHELL, "type", SHELL_TYPE)
                && probe.hasField(SHELL + "$Type", "AP", SHELL_TYPE)
                && probe.hasField(SHELL + "$Type", "HE", SHELL_TYPE)
                && probe.hasMethod(FAST, "forceLoadChunk", "()Z")
                && uniqueIndex(tickCode(shell), SUPER_TICK) >= 0
                && uniqueIndex(tickCode(probe.findClass(FAST)), NATIVE_TICKET) >= 0;
    }

    public static boolean ready() {
        return confirmed == (SHELL_HOOK | TICKET_HOOK);
    }

    public static synchronized void confirm(String mixinClassName, ClassNode targetClass) {
        int hook;
        boolean present;
        if (SHELL_MIXIN.equals(mixinClassName)) {
            hook = SHELL_HOOK;
            present = shellHookPresent(targetClass);
        } else if (TICKET_MIXIN.equals(mixinClassName)) {
            hook = TICKET_HOOK;
            present = ticketHookPresent(targetClass);
        } else {
            return;
        }
        confirmed = present ? confirmed | hook : confirmed & ~hook;
        LOGGER.debug("SBW cannon hook {} present in {}: {}; both hooks ready: {}", mixinClassName,
                targetClass.name, present, ready());
    }

    private static boolean shellHookPresent(ClassNode owner) {
        if (!SHELL.equals(owner.name) || !FAST.equals(owner.superName)) {
            return false;
        }
        AbstractInsnNode[] code = tickCode(owner);
        int hook = handlerCall(owner, code, SHELL_MIXIN, SHELL_HANDLER, SHELL_HANDLER_DESC);
        int parentTick = uniqueIndex(code, SUPER_TICK);
        return hook >= 0 && parentTick > hook;
    }

    private static boolean ticketHookPresent(ClassNode owner) {
        if (!FAST.equals(owner.name)) {
            return false;
        }
        AbstractInsnNode[] code = tickCode(owner);
        return handlerCall(owner, code, TICKET_MIXIN, TICKET_HANDLER, TICKET_HANDLER_DESC) >= 0
                && uniqueIndex(code, NATIVE_TICKET) == -1;
    }

    private static int handlerCall(ClassNode owner, AbstractInsnNode[] code,
                                   String mixin, String handler, String descriptor) {
        MethodNode selected = null;
        for (MethodNode method : owner.methods) {
            if (!descriptor.equals(method.desc)
                    || !(method.name.equals(handler) || method.name.endsWith("$" + handler))) {
                continue;
            }
            if (mixin.equals(BytecodeInstructions.mergedOwner(method))) {
                if (selected != null) {
                    return -1;
                }
                selected = method;
            }
        }
        if (selected == null) {
            return -1;
        }
        String actualName = selected.name;
        return uniqueIndex(code, node -> node instanceof MethodInsnNode call
                && (call.getOpcode() == Opcodes.INVOKEVIRTUAL || call.getOpcode() == Opcodes.INVOKESPECIAL)
                && owner.name.equals(call.owner) && actualName.equals(call.name) && descriptor.equals(call.desc));
    }

    private static AbstractInsnNode[] tickCode(ClassNode node) {
        if (node != null) {
            for (MethodNode method : node.methods) {
                if (TICK.equals(method.name) && "()V".equals(method.desc)) {
                    return BytecodeInstructions.of(method).code();
                }
            }
        }
        return new AbstractInsnNode[0];
    }

    /** Returns -1 for absence and -2 for an ambiguous call site. */
    private static int uniqueIndex(AbstractInsnNode[] code, Predicate<AbstractInsnNode> predicate) {
        int result = -1;
        for (int i = 0; i < code.length; i++) {
            if (predicate.test(code[i])) {
                if (result != -1) {
                    return -2;
                }
                result = i;
            }
        }
        return result;
    }
}
