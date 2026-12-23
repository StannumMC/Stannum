package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class PhysicsVertexCallbackPatcher {
    private static final String VERTEX = "net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex";
    private static final String MIXIN = "net.diebuddies.mixins.sodium.MixinQuad";
    private static final String WRITE = "(JFFFIFFIII)V";
    private static final String CALLBACK = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CALLBACK_ARG = "L" + CALLBACK + ";";

    static boolean matches(BytecodeProbe probe) {
        return probe.hasMethod(VERTEX, "write", WRITE)
                && probe.resolveMethod(MIXIN, "physicsmod$catchRenderingForBlockEntities",
                        callbackDescriptor(), PhysicsVertexCallbackPatcher::unusedCallback) != null;
    }

    static boolean patch(ClassNode target) {
        if (!VERTEX.equals(target.name.replace('/', '.'))) return false;
        String callbackDesc = callbackDescriptor();
        List<MethodNode> callbacks = target.methods.stream().filter(method ->
                callbackDesc.equals(method.desc) && MIXIN.equals(mergedOwner(method)) && unusedCallback(method)).toList();
        if (callbacks.size() != 1) return false;
        List<Predicate<AbstractInsnNode>> allocation = List.of(
                node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && CALLBACK.equals(type.desc),
                opcode(DUP), node -> node instanceof LdcInsnNode id && id.cst instanceof String,
                opcode(ICONST_0), member(INVOKESPECIAL, CALLBACK, "<init>", "(Ljava/lang/String;Z)V"),
                member(INVOKESTATIC, target.name, callbacks.get(0).name, callbackDesc));

        for (MethodNode method : target.methods) {
            if (!"write".equals(method.name) || !WRITE.equals(method.desc)) continue;
            var body = of(method);
            int start = -1;
            for (int i = 0; i <= body.code().length - allocation.size(); i++) {
                if (body.matches(i, allocation)) {
                    if (start >= 0) return false;
                    start = i;
                }
            }
            if (start < 0) return false;
            method.instructions.set(body.code()[start], new InsnNode(ACONST_NULL));
            for (int i = 1; i < 5; i++) method.instructions.remove(body.code()[start + i]);
            return true;
        }
        return false;
    }

    private static String callbackDescriptor() {
        return WRITE.substring(0, WRITE.length() - 2) + CALLBACK_ARG + ")V";
    }

    private static boolean unusedCallback(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0) return false;
        int slot = (Type.getArgumentsAndReturnSizes(method.desc) >> 2) - 2;
        for (var instruction : method.instructions) {
            if (instruction instanceof VarInsnNode var && var.var == slot) return false;
        }
        return true;
    }
}
