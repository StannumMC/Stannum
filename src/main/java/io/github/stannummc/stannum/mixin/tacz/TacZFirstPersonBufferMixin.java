package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.client.renderer.item.GunItemRendererWrapper;
import io.github.stannummc.stannum.compat.tacz.TacZLeafPoseReuse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = GunItemRendererWrapper.class, remap = false)
abstract class TacZFirstPersonBufferMixin {
    @Inject(method = "renderFirstPerson(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/item/ItemStack;"
            + "Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;IF)V",
            at = @At("RETURN"), require = 0)
    private void stannum$finishFirstPersonDraw(CallbackInfo ci) {
        TacZLeafPoseReuse.finishDraw();
    }
}
