package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static org.objectweb.asm.Opcodes.*;

final class AlexsCavesCollisionListPatcher {
    static final String PROPERTY = "stannum.alexsCavesCollisionLists";
    private static final String MIXIN = "com.github.alexmodguy.alexscaves.mixin.EntityMixin";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String MAGNET = "com/github/alexmodguy/alexscaves/server/entity/util/MagnetUtil";
    private static final String LIST = "Ljava/util/List;";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String HANDLER = "(" + VEC + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V";
    private static final String IMMUTABLE = "com/google/common/collect/ImmutableList";
    private static final String BUILDER = IMMUTABLE + "$Builder";
    private static final List<Predicate<AbstractInsnNode>> COMBINE = List.of(
            member(INVOKESTATIC, IMMUTABLE, "builder", "()L" + BUILDER + ";"),
            variable(ALOAD, 5), member(INVOKEVIRTUAL, BUILDER, "addAll", "(Ljava/lang/Iterable;)L" + BUILDER + ";"),
            variable(ALOAD, 6), member(INVOKEVIRTUAL, BUILDER, "addAll", "(Ljava/lang/Iterable;)L" + BUILDER + ";"),
            member(INVOKEVIRTUAL, BUILDER, "build", "()L" + IMMUTABLE + ";"), variable(ASTORE, 5));

    private AlexsCavesCollisionListPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(MIXIN, "ac_collide", HANDLER, method -> uniqueCombination(method) >= 0) != null;
    }

    static boolean patch(ClassNode target) {
        if (!ENTITY.equals(target.name)) return false;
        for (var method : target.methods) {
            if (!HANDLER.equals(method.desc) || !MIXIN.equals(BytecodeInstructions.mergedOwner(method))) continue;
            int index = uniqueCombination(method);
            if (index < 0) continue;
            var code = BytecodeInstructions.of(method).code();
            InsnList replacement = new InsnList();
            replacement.add(new VarInsnNode(ALOAD, 5));
            replacement.add(new VarInsnNode(ALOAD, 6));
            replacement.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/alexscaves/AlexsCavesCollisionLists",
                    "combine", "(" + LIST + LIST + ")" + LIST, false));
            method.instructions.insertBefore(code[index], replacement);
            for (int i = index; i < index + COMBINE.size() - 1; i++) method.instructions.remove(code[i]);
            return true;
        }
        return false;
    }

    private static int uniqueCombination(MethodNode method) {
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var preceding = member(INVOKESTATIC, MAGNET, "getMovingBlockCollisions",
                "(L" + ENTITY + ";Lnet/minecraft/world/phys/AABB;)" + LIST);
        int result = -1;
        for (int i = 2; i < code.length; i++) {
            if (!preceding.test(code[i - 2]) || !variable(ASTORE, 6).test(code[i - 1])
                    || !body.matches(i, COMBINE)) continue;
            if (result >= 0) return -1;
            result = i;
        }
        return result;
    }

    private static Predicate<AbstractInsnNode> variable(int opcode, int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }
}
