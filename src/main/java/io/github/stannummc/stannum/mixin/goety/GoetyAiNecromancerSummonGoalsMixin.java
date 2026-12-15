package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.AbstractCairnNecromancer;
import com.Polarice3.Goety.common.entities.neutral.AbstractMossyNecromancer;
import com.Polarice3.Goety.common.entities.neutral.AbstractNecromancer;
import com.Polarice3.Goety.common.entities.neutral.AbstractWitherNecromancer;
import com.Polarice3.Goety.common.entities.neutral.DrownedNecromancer;
import io.github.stannummc.stannum.compat.goety.entity.GoetyNecromancerGoalAccess;
import io.github.stannummc.stannum.compat.goety.entity.GoetySummonCooldownAccess;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(
        value = {
            AbstractNecromancer.SummonZombieSpell.class,
            DrownedNecromancer.SummonServantSpell.class,
            AbstractWitherNecromancer.SummonServantSpell.class,
            AbstractCairnNecromancer.SummonServantSpell.class,
            AbstractMossyNecromancer.SummonServantSpell.class
        },
        remap = false)
public abstract class GoetyAiNecromancerSummonGoalsMixin {

    @Inject(method = "m_8036_", at = @At("HEAD"), cancellable = true)
    private void stannum$checkPreconditionsBeforeWorldScan(CallbackInfoReturnable<Boolean> cir) {
        AbstractNecromancer necro = ((GoetyNecromancerGoalAccess) this).stannum$getNecromancer();
        LivingEntity target = necro.m_5448_();
        if (target == null
                || !target.m_6084_()
                || necro.isSpellCasting()
                || ((GoetySummonCooldownAccess) necro).stannum$getSummonCooldown() > 0
                || (double) target.m_20270_(necro) > 12.0D) {
            cir.setReturnValue(false);
        }
    }
}
