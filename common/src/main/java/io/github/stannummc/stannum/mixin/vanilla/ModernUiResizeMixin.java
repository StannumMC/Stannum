package io.github.stannummc.stannum.mixin.vanilla;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "icyllis.modernui.mc.UIManager", remap = false)
abstract class ModernUiResizeMixin {
    @Shadow @Final private Thread mUiThread;

    @Inject(method = "resize(II)V", at = @At("HEAD"), cancellable = true)
    private void stannum$skipStoppedUiThread(int width, int height, CallbackInfo callback) {
        if (mUiThread.getState() == Thread.State.TERMINATED) {
            callback.cancel();
        }
    }
}
