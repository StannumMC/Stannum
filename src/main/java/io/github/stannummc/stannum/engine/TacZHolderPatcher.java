package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.method;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static org.objectweb.asm.Opcodes.*;

final class TacZHolderPatcher {
    static final String DATA = "com.tacz.guns.entity.sync.core.SyncedEntityData";
    private static final String CORE = "com/tacz/guns/entity/sync/core/";
    private static final String LAZY = "net/minecraftforge/common/util/LazyOptional";
    private static final String CAP = "Lnet/minecraftforge/common/capabilities/Capability;";
    private static final String BRIDGE = "io/github/stannummc/stannum/compat/ResolvedCapability";
    private static final String DIRECT = "stannum$resolveOrNull";
    private static final String VALUE = "()Ljava/lang/Object;";
    private static final String OPTIONAL = "()Ljava/util/Optional;";

    private TacZHolderPatcher() {}

    static boolean compatible(BytecodeProbe probe) {
        return holder(probe.findClass(DATA)) != null
                && probe.hasField(CORE + "DataHolderCapabilityProvider", "CAPABILITY", CAP)
                && forge(probe.findClass(LAZY));
    }

    private static MethodNode holder(ClassNode node) {
        MethodNode m = method(node, "getDataHolder",
                "(Lnet/minecraft/world/entity/Entity;)L" + CORE + "DataHolder;");
        if (m == null || !node.name.equals(CORE + "SyncedEntityData") || (m.access & ACC_STATIC) != 0) return null;
        var body = of(m);
        return body.code().length == 9 && body.matches(0, List.of(
                variable(ALOAD, 1), member(GETSTATIC, CORE + "DataHolderCapabilityProvider", "CAPABILITY", CAP),
                opcode(ACONST_NULL), member(INVOKEVIRTUAL, "net/minecraft/world/entity/Entity", "getCapability",
                        "(" + CAP + "Lnet/minecraft/core/Direction;)L" + LAZY + ";"),
                member(INVOKEVIRTUAL, LAZY, "resolve", OPTIONAL), opcode(ACONST_NULL),
                member(INVOKEVIRTUAL, "java/util/Optional", "orElse", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                type(CHECKCAST, CORE + "DataHolder"), opcode(ARETURN))) ? m : null;
    }

    private static boolean forge(ClassNode node) {
        MethodNode resolve = method(node, "resolve", OPTIONAL);
        MethodNode unsafe = method(node, "getValueUnsafe", VALUE);
        if (resolve == null || unsafe == null || !LAZY.equals(node.name)
                || (unsafe.access & ACC_PRIVATE) == 0 || (resolve.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0
                || !resolve.tryCatchBlocks.isEmpty() || !unsafe.tryCatchBlocks.isEmpty()
                || method(node, DIRECT, VALUE) != null || node.interfaces.contains(BRIDGE)) return false;
        var r = of(resolve);
        var u = of(unsafe);
        return r.code().length == 9
                && r.matches(0, List.of(variable(ALOAD, 0), member(INVOKEVIRTUAL, LAZY, "isPresent", "()Z"), opcode(IFEQ)))
                && r.jumpsTo(2, 7)
                && r.matches(3, List.of(variable(ALOAD, 0), member(INVOKEVIRTUAL, LAZY, "getValueUnsafe", VALUE),
                        member(INVOKESTATIC, "java/util/Optional", "of", "(Ljava/lang/Object;)Ljava/util/Optional;"),
                        opcode(GOTO))) && r.jumpsTo(6, 8)
                && member(INVOKESTATIC, "java/util/Optional", "empty", OPTIONAL).test(r.code()[7])
                && r.code()[8].getOpcode() == ARETURN
                && u.code().length == 12
                && u.matches(0, List.of(variable(ALOAD, 0), member(INVOKEVIRTUAL, LAZY, "getValue", VALUE),
                        variable(ASTORE, 1), variable(ALOAD, 1), opcode(IFNONNULL))) && u.jumpsTo(4, 10)
                && u.matches(5, List.of(type(NEW, "java/lang/IllegalStateException"), opcode(DUP), opcode(LDC),
                        member(INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V"),
                        opcode(ATHROW)))
                && u.matches(10, List.of(variable(ALOAD, 1), opcode(ARETURN)));
    }

    // Preserve getValueUnsafe itself, including its null exception and the second validity read inside getValue.
    static boolean bridge(ClassNode node) {
        if (!forge(node)) return false;
        MethodNode direct = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, DIRECT, VALUE, null, null);
        var empty = new org.objectweb.asm.Label();
        direct.visitVarInsn(ALOAD, 0);
        direct.visitMethodInsn(INVOKEVIRTUAL, LAZY, "isPresent", "()Z", false);
        direct.visitJumpInsn(IFEQ, empty);
        direct.visitVarInsn(ALOAD, 0);
        direct.visitMethodInsn(INVOKEVIRTUAL, LAZY, "getValueUnsafe", VALUE, false);
        direct.visitInsn(ARETURN);
        direct.visitLabel(empty);
        direct.visitFrame(F_SAME, 0, null, 0, null);
        direct.visitInsn(ACONST_NULL);
        direct.visitInsn(ARETURN);
        direct.visitMaxs(1, 1);
        node.interfaces.add(BRIDGE);
        node.methods.add(direct);
        return true;
    }

    static boolean patch(ClassNode node) {
        MethodNode m = holder(node);
        if (m == null) return false;
        var code = of(m).code();
        m.instructions.set(code[4], new MethodInsnNode(INVOKESTATIC, BRIDGE, "read",
                "(L" + LAZY + ";)Ljava/lang/Object;", true));
        m.instructions.remove(code[5]);
        m.instructions.remove(code[6]);
        return true;
    }
}
