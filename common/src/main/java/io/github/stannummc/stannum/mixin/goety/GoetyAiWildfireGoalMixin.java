package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.Wildfire;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Wildfire.SummonBlazes.class, remap = false)
public abstract class GoetyAiWildfireGoalMixin {

    @Shadow
    @Final
    Wildfire this$0;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkSummonPreconditions(CallbackInfoReturnable<Boolean> cir) {
        Wildfire wildfire = this.this$0;
        LivingEntity target = wildfire.m_5448_();
        if (target == null || wildfire.getSummonCooldown() > 0 || (double) target.m_20270_(wildfire) <= 10.0D) {
            cir.setReturnValue(false);
        }
    }
}
