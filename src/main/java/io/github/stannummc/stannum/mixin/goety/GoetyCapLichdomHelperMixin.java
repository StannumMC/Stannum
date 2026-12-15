package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.capabilities.lichdom.ILichdom;
import com.Polarice3.Goety.utils.LichdomHelper;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LichdomHelper.class, remap = false)
public abstract class GoetyCapLichdomHelperMixin {

    @Inject(
            method = "getCapability(Lnet/minecraft/world/entity/player/Player;)Lcom/Polarice3/Goety/common/capabilities/lichdom/ILichdom;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$lazyLichdomCapability(Player player, CallbackInfoReturnable<ILichdom> cir) {
        cir.setReturnValue(GoetyCommonCompat.getLichCapability(player));
    }
}
