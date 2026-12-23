package io.github.stannummc.stannum.compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.*;

public final class RelicsFluidGuard {
    private RelicsFluidGuard() {}

    public static boolean mayCollide(BlockBehaviour.BlockStateBase state, CollisionContext context) {
        if (!(context instanceof EntityCollisionContext entity)) return false;
        if (entity.getClass() != EntityCollisionContext.class) return true;
        return entity.getEntity() instanceof LivingEntity && !state.getFluidState().isEmpty();
    }

    public static void apply(ClassNode node) {
        for (var method : node.methods) {
            if (!method.name.equals("getCollisionShape")
                    || !method.desc.equals(SlashBladeCollisionBytecodePatcher.STATE_BASE_SHAPE_DESC)) continue;
            var match = MixinHeadCallback.findUnique(node, method, (call, handler) ->
                    call.name.endsWith("$getFluidCollisionShape")
                            && MixinHeadCallback.belongsTo(handler, "it.hurts.sskirillss.relics.mixin.BlockStateMixin", false));
            if (match == null) continue;
            var guard = new InsnList();
            guard.add(new VarInsnNode(ALOAD, 0));
            guard.add(new VarInsnNode(ALOAD, 3));
            guard.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/RelicsFluidGuard",
                    "mayCollide", "(Lnet/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase;"
                    + "Lnet/minecraft/world/phys/shapes/CollisionContext;)Z", false));
            guard.add(new JumpInsnNode(IFEQ, match.resume()));
            method.instructions.insertBefore(match.allocation(), guard);
        }
    }
}
