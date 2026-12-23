package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.stannummc.stannum.compat.PoseStackPool;
import java.util.ArrayDeque;
import java.util.Deque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = PoseStack.class, priority = 900, remap = false)
abstract class PoseStackPoolMixin {
    @Unique private ArrayDeque<PoseStack.Pose> stannum$poses;

    @Redirect(method = "pushPose", at = @At(value = "NEW", target =
            "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;)Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"), require = 0)
    private PoseStack.Pose stannum$copy(PoseStack.Pose parent) {
        var entry = stannum$poses == null ? null : stannum$poses.pollLast();
        if (entry == null || !PoseStackPool.copy(parent, entry)) return parent.copy();
        return entry;
    }

    @Redirect(method = "popPose", at = @At(value = "INVOKE",
            target = "Ljava/util/Deque;removeLast()Ljava/lang/Object;"), require = 0)
    private Object stannum$recycle(Deque<PoseStack.Pose> stack) {
        var entry = stack.removeLast();
        if (stannum$poses == null) stannum$poses = new ArrayDeque<>(4);
        if (stannum$poses.size() < 64) stannum$poses.addLast(entry);
        return entry;
    }
}
