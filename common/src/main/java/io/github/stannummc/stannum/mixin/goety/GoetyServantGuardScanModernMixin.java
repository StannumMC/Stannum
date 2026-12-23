package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.api.entities.IOwned;
import com.Polarice3.Goety.common.entities.ally.spider.AbstractSpiderServant;
import com.Polarice3.Goety.common.entities.neutral.Owned;
import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = {Owned.class, AbstractSpiderServant.class}, remap = false)
public abstract class GoetyServantGuardScanModernMixin {

    public void targetingTick() {
        GoetyServantHelper.targetingTickModern((IOwned) this);
    }
}
