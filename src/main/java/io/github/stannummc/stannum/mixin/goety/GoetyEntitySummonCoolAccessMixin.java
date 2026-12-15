package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.BlackBeast;
import com.Polarice3.Goety.common.entities.ally.golem.RedstoneMonstrosity;
import com.Polarice3.Goety.common.entities.ally.undead.GraveGolem;
import com.Polarice3.Goety.common.entities.hostile.illagers.HostileRedstoneMonstrosity;
import io.github.stannummc.stannum.compat.goety.entity.GoetySummonCooldownAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(
        value = {
            RedstoneMonstrosity.class,
            HostileRedstoneMonstrosity.class,
            GraveGolem.class,
            BlackBeast.class
        },
        remap = false)
public abstract class GoetyEntitySummonCoolAccessMixin implements GoetySummonCooldownAccess {

    @Shadow(remap = false)
    private int summonCool;

    @Override
    public int stannum$getSummonCooldown() {
        return this.summonCool;
    }
}
