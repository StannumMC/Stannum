package io.github.stannummc.stannum.mixin.mods;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "cn.star.a_belated_gift.client.render.BladeMotionPoseCache", remap = false)
abstract class BladeMotionMixin {
    // poll() already cleared the entry. Keep the empty ArrayDeque, never a render frame or entity.
    @Redirect(method = "exit()V", at = @At(value = "INVOKE", target = "Ljava/lang/ThreadLocal;remove()V"))
    private static void stannum$keepEmptyStack(ThreadLocal<?> stack) {
    }
}
