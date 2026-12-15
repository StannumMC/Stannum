package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.undead.GraveGolem;
import io.github.stannummc.stannum.compat.goety.entity.GoetySummonCooldownAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = GraveGolem.SummonGoal.class, remap = false)
public abstract class GoetyAiGraveGolemGoalMixin {

    @Shadow
    @Final
    GraveGolem this$0;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkSummonPreconditions(CallbackInfoReturnable<Boolean> cir) {
        GraveGolem golem = this.this$0;
        LivingEntity target = golem.m_5448_();
        if (target == null
                || !target.m_6084_()
                || ((GoetySummonCooldownAccess) golem).stannum$getSummonCooldown() > 0
                || golem.isShooting()
                || golem.isMeleeAttacking()
                || !golem.m_20096_()
                || golem.m_20270_(target) > 16.0F) {
            cir.setReturnValue(false);
        }
    }
}
