package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.Polarice3.Goety.common.entities.boss.Apostle$DamnedSpellGoal", remap = false)
public abstract class GoetyAiApostleDamnedGoalMixin {

    @Shadow
    @Final
    Apostle this$0;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkDamnedPreconditions(CallbackInfoReturnable<Boolean> cir) {
        Apostle apostle = this.this$0;
        LivingEntity target = apostle.m_5448_();
        if (target == null
                || !target.m_6084_()
                || !apostle.isSecondPhase()
                || apostle.isSettingUpSecond()
                || apostle.getSpellCycle() != 0
                || apostle.getDamnedCoolDown() > 0
                || apostle.isCasting()
                || apostle.aboutToShoot()
                || apostle.toTeleportTime > 0
                || apostle.getCoolDown() < apostle.spellStart()) {
            cir.setReturnValue(false);
        }
    }
}
