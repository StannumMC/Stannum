package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.WandUtil;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = WandUtil.class, remap = false)
public abstract class GoetyClientWandFocusCacheMixin {
    @Inject(
            method = "findFocus(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$cacheFindFocusDuringRenderPass(
            LivingEntity entity, CallbackInfoReturnable<ItemStack> cir) {
        if (GoetyRenderFrameCache.isComputingFocus()
                || !GoetyRenderFrameCache.canUseRenderFrameCacheFor(entity)) {
            return;
        }
        cir.setReturnValue(GoetyRenderFrameCache.findFocusCached(entity, WandUtil::findFocus));
    }
}
