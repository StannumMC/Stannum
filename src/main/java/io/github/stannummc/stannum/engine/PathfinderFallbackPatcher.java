package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class PathfinderFallbackPatcher {
    static final String TARGET = "net.mcreator.pathfinder.procedures.PlacePathProcedure";
    private static final String VARIABLES = "net/mcreator/pathfinder/network/PathfinderModVariables$PlayerVariables";
    private static final String LAZY = "net/minecraftforge/common/util/LazyOptional";
    private static final String SUPPLIER = "Lnet/minecraftforge/common/util/NonNullSupplier;";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final String DESC = "(Lnet/minecraftforge/eventbus/api/Event;Lnet/minecraft/world/level/LevelAccessor;DDDLnet/minecraft/world/entity/Entity;)V";
    private static final List<Predicate<org.objectweb.asm.tree.AbstractInsnNode>> FALLBACK = List.of(
            type(NEW), opcode(DUP), member(INVOKESPECIAL, VARIABLES, "<init>", "()V"),
            member(INVOKEVIRTUAL, LAZY, "orElse", "(" + OBJECT + ")" + OBJECT), type(CHECKCAST));

    private PathfinderFallbackPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.hasMethod(LAZY.replace('/', '.'), "orElseGet", "(" + SUPPLIER + ")" + OBJECT)
                && probe.resolveMethod(TARGET, "execute", DESC, PathfinderFallbackPatcher::hasFallback) != null;
    }

    private static boolean hasFallback(MethodNode method) {
        var body = BytecodeInstructions.of(method);
        for (int i = 0; i < body.code().length; i++) {
            if (body.matches(i, FALLBACK)) return true;
        }
        return false;
    }

    static int patch(ClassNode target) {
        for (var method : target.methods) {
            if (!"execute".equals(method.name) || !DESC.equals(method.desc)) continue;
            var body = BytecodeInstructions.of(method);
            var code = body.code();
            int patched = 0;
            for (int i = 0; i < code.length; i++) {
                if (!body.matches(i, FALLBACK)) continue;
                method.instructions.insertBefore(code[i], new InvokeDynamicInsnNode("get", "()" + SUPPLIER,
                        BytecodeInstructions.LAMBDA_METAFACTORY, Type.getMethodType("()" + OBJECT),
                        new Handle(H_NEWINVOKESPECIAL, VARIABLES, "<init>", "()V", false),
                        Type.getMethodType("()L" + VARIABLES + ";")));
                for (int j = 0; j < 3; j++) method.instructions.remove(code[i+j]);
                method.instructions.set(code[i+3], new MethodInsnNode(INVOKEVIRTUAL, LAZY,
                        "orElseGet", "(" + SUPPLIER + ")" + OBJECT, false));
                patched++;
                i += 4;
            }
            return patched;
        }
        return 0;
    }

    private static Predicate<org.objectweb.asm.tree.AbstractInsnNode> type(int opcode) {
        return node -> node instanceof TypeInsnNode type && type.getOpcode() == opcode && VARIABLES.equals(type.desc);
    }
}
