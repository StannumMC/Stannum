package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import com.Polarice3.Goety.config.MobsConfig;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.Polarice3.Goety.common.entities.boss.Apostle$FireTornadoSpellGoal", remap = false)
public abstract class GoetyAiApostleFireTornadoGoalMixin {

    @Shadow
    @Final
    Apostle this$0;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkFireTornadoPreconditions(CallbackInfoReturnable<Boolean> cir) {
        if (!MobsConfig.ApostleTornado.get()) {
            cir.setReturnValue(false);
            return;
        }
        Apostle apostle = this.this$0;
        LivingEntity target = apostle.m_5448_();
        if (target == null
                || !target.m_6084_()
                || apostle.isSettingUpSecond()
                || apostle.isCasting()
                || apostle.aboutToShoot()
                || apostle.toTeleportTime > 0) {
            cir.setReturnValue(false);
            return;
        }
        if (apostle.getHitTimes() < 6
                && (apostle.getSpellCycle() != 3
                        || apostle.getTornadoCoolDown() > 0
                        || apostle.getCoolDown() < apostle.spellStart())) {
            cir.setReturnValue(false);
        }
    }
}
