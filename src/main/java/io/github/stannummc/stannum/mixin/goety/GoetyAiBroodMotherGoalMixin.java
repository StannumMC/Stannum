package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.AbstractBroodMother;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = AbstractBroodMother.SummonSpiders.class, remap = false)
public abstract class GoetyAiBroodMotherGoalMixin {

    @Shadow
    @Final
    AbstractBroodMother this$0;

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkSummonPreconditions(CallbackInfoReturnable<Boolean> cir) {
        AbstractBroodMother mother = this.this$0;
        LivingEntity target = mother.m_5448_();
        if (target == null
                || mother.getSummonCooldown() > 0
                || ((double) target.m_20270_(mother) <= 10.0D && mother.getMultiLay() <= 0)) {
            cir.setReturnValue(false);
        }
    }
}
