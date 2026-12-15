package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.common.capability.entity.GRPlayerCapability;
import com.mega.revelationfix.proxy.CommonProxy;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces {@code new boolean[]{false}} + capturing {@code ifPresent} lambda allocation on every
 * {@code Player#revelationfix$isBaseAttributeMode()} call with a zero-allocation {@code orElse(null)}
 * capability read.
 */
@Mixin(value = Player.class, priority = 2000, remap = false)
public abstract class RevelationFixPlayerAttributeModeMixin {

    @Dynamic("Merged onto Player by RevelationFix PlayerMixin (PlayerInterface)")
    @Inject(
            method = "revelationfix$isBaseAttributeMode()Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$getAttributeModeZeroAlloc(CallbackInfoReturnable<Boolean> cir) {
        GRPlayerCapability cap = CommonProxy.getPlayerCapOptional((Player) (Object) this).orElse(null);
        cir.setReturnValue(cap != null && cap.isDefaultAttributeMode());
    }
}
