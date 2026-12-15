package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.DefaultBlockFluid;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class ModernFixFluidCachePatcher {
    static final String PROPERTY = "stannum.modernFixEmptyFluidCache";
    private static final String OWNER = "org.embeddedt.modernfix.common.mixin.perf.reduce_blockstate_cache_rebuilds.BlockStateBaseMixin";
    private static final String BEHAVIOUR = "net/minecraft/world/level/block/state/BlockBehaviour";
    private static final String STATE = BEHAVIOUR + "$BlockStateBase";
    private static final String STATE_DESC = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String FLUID = "net/minecraft/world/level/material/Fluid";
    private static final String FLUID_STATE = "L" + FLUID + "State;";
    private static final String FLUID_GETTER = "(" + STATE_DESC + ")" + FLUID_STATE;
    private static final String HANDLER = "(L" + STATE + ";)" + FLUID_STATE;
    private static final String STATE_HOLDER = "net/minecraft/world/level/block/state/StateHolder";
    private static final String BLOCK = "net/minecraft/world/level/block/Block";

    private ModernFixFluidCachePatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(OWNER, "genCacheBeforeGettingFluid", HANDLER,
                method -> "genCacheBeforeGettingFluid".equals(method.name)
                        && matchingEmptyReturn(method, OWNER.replace('.', '/')) != null) != null
                && probe.resolveMethod(BEHAVIOUR.replace('/', '.'), "m_5888_", FLUID_GETTER,
                ModernFixFluidCachePatcher::isDefaultGetter) != null;
    }

    static boolean patch(ClassNode target) {
        if (BEHAVIOUR.equals(target.name)) {
            if (target.methods.stream().noneMatch(ModernFixFluidCachePatcher::isDefaultGetter)) return false;
            DefaultBlockFluid.verifyDefaultGetter();
            return true;
        }
        if (!STATE.equals(target.name)) return false;
        for (MethodNode method : target.methods) {
            if (!HANDLER.equals(method.desc) || !OWNER.equals(BytecodeInstructions.mergedOwner(method))) continue;
            JumpInsnNode done = matchingEmptyReturn(method, STATE);
            if (done == null) continue;
            var fastPath = new InsnList();
            fastPath.add(new VarInsnNode(ALOAD, 0));
            fastPath.add(new FieldInsnNode(GETFIELD, STATE_HOLDER, "f_61112_", "Ljava/lang/Object;"));
            fastPath.add(new TypeInsnNode(CHECKCAST, BLOCK));
            fastPath.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/DefaultBlockFluid",
                    "isAlwaysEmpty", "(L" + BLOCK + ";)Z", false));
            fastPath.add(new JumpInsnNode(IFNE, done.label));
            method.instructions.insert(done, fastPath);
            return true;
        }
        return false;
    }

    private static boolean isDefaultGetter(MethodNode method) {
        if (!"m_5888_".equals(method.name) || !FLUID_GETTER.equals(method.desc)) return false;
        var body = BytecodeInstructions.of(method);
        return body.code().length == 3 && body.matches(0, List.of(
                member(GETSTATIC, FLUID + "s", "f_76191_", "L" + FLUID + ";"),
                member(INVOKEVIRTUAL, FLUID, "m_76145_", "()" + FLUID_STATE),
                opcode(ARETURN)));
    }

    private static JumpInsnNode matchingEmptyReturn(MethodNode method, String owner) {
        var body = BytecodeInstructions.of(method);
        int done = body.code().length - 3;
        if (!body.matches(0, List.of(
                variable(ALOAD, 0), member(GETFIELD, owner, "cacheInvalid", "Z"), opcode(IFEQ)))
                || !body.matches(3, List.of(
                variable(ALOAD, 0), member(GETFIELD, owner, "f_243896_", FLUID_STATE),
                member(GETSTATIC, owner, "MFIX$VANILLA_DEFAULT_FLUID", FLUID_STATE), opcode(IF_ACMPNE)))
                || !body.jumpsTo(2, done) || !body.jumpsTo(6, done)
                || !body.matches(7, List.of(
                node -> node instanceof LdcInsnNode ldc && Type.getObjectType(STATE).equals(ldc.cst),
                opcode(DUP), variable(ASTORE, 2), opcode(MONITORENTER)))
                || !body.matches(done, List.of(
                variable(ALOAD, 0), member(GETFIELD, owner, "f_243896_", FLUID_STATE), opcode(ARETURN)))) return null;
        return (JumpInsnNode) body.code()[6];
    }
}
