package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.BlackBeast;
import io.github.stannummc.stannum.compat.goety.entity.GoetySummonCooldownAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.Polarice3.Goety.common.entities.ally.BlackBeast$SummonGoal", remap = false)
public abstract class GoetyAiBlackBeastGoalMixin {

    @Shadow
    @Final
    BlackBeast this$0;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkSummonPreconditions(CallbackInfoReturnable<Boolean> cir) {
        BlackBeast beast = this.this$0;
        LivingEntity target = beast.m_5448_();
        if (target == null
                || ((GoetySummonCooldownAccess) beast).stannum$getSummonCooldown() > 0
                || beast.m_20145_()
                || beast.m_6047_()) {
            cir.setReturnValue(false);
        }
    }
}
