package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.hostile.illagers.HostileRedstoneMonstrosity;
import io.github.stannummc.stannum.compat.goety.entity.GoetySummonCooldownAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = HostileRedstoneMonstrosity.SummonGoal.class, remap = false)
public abstract class GoetyAiHostileMonstrosityGoalMixin {

    @Shadow
    public HostileRedstoneMonstrosity mob;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkSummonPreconditions(CallbackInfoReturnable<Boolean> cir) {
        HostileRedstoneMonstrosity m = this.mob;
        LivingEntity target = m.m_5448_();
        if (target == null
                || !target.m_6084_()
                || ((GoetySummonCooldownAccess) m).stannum$getSummonCooldown() > 0
                || m.isMeleeAttacking()
                || m.isBelching()
                || !m.m_20096_()
                || m.m_20270_(target) >= 16.0F) {
            cir.setReturnValue(false);
        }
    }
}
