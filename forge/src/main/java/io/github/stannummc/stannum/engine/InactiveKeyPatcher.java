package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class InactiveKeyPatcher {
    static final String OWNER = "com.mega.endinglib.mixin.advanced.data_command.KeyMappingMixin";
    private static final String KEY = "net/minecraft/client/KeyMapping";
    private static final String CIR = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    private static final String DESC = "(L" + CIR + ";)V";
    private static final String READY = "stannum$keyCallbackReady";

    private InactiveKeyPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        return original(method(p.findClass(OWNER), "inputOperationsCanDown", DESC), "cc7ee6a6a4db0ab43745dd8c")
                && original(method(p.findClass(KEY), "m_90857_", "()Z"), "7a4f24ae54c84021e37accfc");
    }

    static boolean patch(ClassNode target) {
        var m = method(target, "m_90857_", "()Z");
        if (m == null || !KEY.equals(target.name) || !m.tryCatchBlocks.isEmpty()
                || target.fields.stream().anyMatch(f -> f.name.equals(READY))) return false;
        var b = of(m);
        var c = b.code();
        int at = c.length - 19;
        if (at != 24 && at != 9 || !(c[at + 1] instanceof VarInsnNode store)
                || !(c[at + 11] instanceof MethodInsnNode call) || !call.name.endsWith("$inputOperationsCanDown")) return false;
        var callback = method(target, call.name, DESC);
        if (callback == null || !OWNER.equals(mergedOwner(callback)) || !callback.tryCatchBlocks.isEmpty()) return false;
        var handler = of(callback);
        if (handler.code().length != 20 || !handler.matches(0, List.of(variable(ALOAD, 1),
                member(INVOKEVIRTUAL, CIR, "getReturnValue", "()Ljava/lang/Object;"), type(CHECKCAST, "java/lang/Boolean"),
                member(INVOKEVIRTUAL, "java/lang/Boolean", "booleanValue", "()Z"), opcode(IFEQ)))
                || !handler.jumpsTo(4, 19) || handler.code()[19].getOpcode() != RETURN) return false;
        int local = store.var;
        if (!b.matches(at, List.of(opcode(DUP), variable(ISTORE, local), type(NEW, CIR), opcode(DUP),
                n -> n instanceof LdcInsnNode literal && "m_90857_".equals(literal.cst), opcode(ICONST_1),
                variable(ILOAD, local), member(INVOKESPECIAL, CIR, "<init>", "(Ljava/lang/String;ZZ)V"),
                variable(ASTORE, local), variable(ALOAD, 0), variable(ALOAD, local),
                member(INVOKESPECIAL, KEY, call.name, DESC), variable(ALOAD, local),
                member(INVOKEVIRTUAL, CIR, "isCancelled", "()Z"), opcode(IFEQ)))
                || !b.jumpsTo(at + 14, at + 18)
                || !b.matches(at + 15, List.of(variable(ALOAD, local),
                member(INVOKEVIRTUAL, CIR, "getReturnValueZ", "()Z"), opcode(IRETURN)))
                || c[at + 18].getOpcode() != IRETURN) return false;
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC, READY, "Z", null, null));
        // Never bypass Exposure or context evaluation. First use initializes the actual callback class.
        var guard = new InsnList();
        var original = new LabelNode();
        guard.add(new InsnNode(DUP));
        guard.add(new JumpInsnNode(IFNE, original));
        guard.add(new FieldInsnNode(GETSTATIC, KEY, READY, "Z"));
        guard.add(new JumpInsnNode(IFEQ, original));
        guard.add(new InsnNode(IRETURN));
        guard.add(original);
        m.instructions.insertBefore(c[at], guard);
        var ready = new InsnList();
        var done = new LabelNode();
        ready.add(new FieldInsnNode(GETSTATIC, KEY, READY, "Z"));
        ready.add(new JumpInsnNode(IFNE, done));
        ready.add(new InsnNode(ICONST_1));
        ready.add(new FieldInsnNode(PUTSTATIC, KEY, READY, "Z"));
        ready.add(done);
        m.instructions.insert(call, ready);
        return true;
    }
}
