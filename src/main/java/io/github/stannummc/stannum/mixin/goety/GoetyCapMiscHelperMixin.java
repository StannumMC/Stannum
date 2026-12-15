package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.capabilities.misc.IMisc;
import com.Polarice3.Goety.utils.MiscCapHelper;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = MiscCapHelper.class, remap = false)
public abstract class GoetyCapMiscHelperMixin {

    @Inject(
            method = "getCapability(Lnet/minecraft/world/entity/LivingEntity;)Lcom/Polarice3/Goety/common/capabilities/misc/IMisc;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$lazyMiscCapability(LivingEntity livingEntity, CallbackInfoReturnable<IMisc> cir) {
        cir.setReturnValue(GoetyCommonCompat.getMiscCapability(livingEntity));
    }
}
