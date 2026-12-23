package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.neutral.AbstractNecromancer;
import io.github.stannummc.stannum.compat.goety.entity.GoetySummonCooldownAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = AbstractNecromancer.class, remap = false)
public abstract class GoetyEntityNecromancerCoolAccessMixin implements GoetySummonCooldownAccess {

    @Shadow
    protected int spellCooldown;

    @Override
    public int stannum$getSummonCooldown() {
        return this.spellCooldown;
    }
}
