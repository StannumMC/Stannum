package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.AbstractNecromancer;
import io.github.stannummc.stannum.compat.goety.entity.GoetyNecromancerGoalAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = AbstractNecromancer.SummoningSpellGoal.class, remap = false)
public abstract class GoetyAiNecromancerBaseGoalMixin implements GoetyNecromancerGoalAccess {

    @Shadow
    @Final
    AbstractNecromancer this$0;

    @Override
    public AbstractNecromancer stannum$getNecromancer() {
        return this.this$0;
    }
}
