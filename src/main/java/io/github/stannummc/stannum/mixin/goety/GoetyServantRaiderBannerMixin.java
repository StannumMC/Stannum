package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.illager.raider.RaiderServant;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;
import java.util.UUID;

@Mixin(value = RaiderServant.class, remap = false)
public abstract class GoetyServantRaiderBannerMixin {

    @Unique
    private ItemStack stannum$cachedBanner;

    @Unique
    private UUID stannum$bannerOwnerUuid;

    @Unique
    private long stannum$bannerExpireGameTime = Long.MIN_VALUE;

    @Inject(method = "getLeaderBannerInstance", at = @At("HEAD"), cancellable = true)
    private void stannum$getCachedBanner(CallbackInfoReturnable<ItemStack> cir) {
        RaiderServant self = (RaiderServant) (Object) this;
        long gameTime = ((Entity) (Object) this).m_9236_().m_46467_();
        UUID ownerId = self.getOwnerId();
        if (this.stannum$cachedBanner != null
                && gameTime < this.stannum$bannerExpireGameTime
                && Objects.equals(ownerId, this.stannum$bannerOwnerUuid)) {
            cir.setReturnValue(this.stannum$cachedBanner.m_41619_()
                    ? ItemStack.f_41583_
                    : this.stannum$cachedBanner.m_41777_());
        }
    }

    @Inject(method = "getLeaderBannerInstance", at = @At("RETURN"))
    private void stannum$storeCachedBanner(CallbackInfoReturnable<ItemStack> cir) {
        ItemStack result = cir.getReturnValue();
        if (result != null) {
            RaiderServant self = (RaiderServant) (Object) this;
            this.stannum$cachedBanner = result.m_41619_() ? ItemStack.f_41583_ : result.m_41777_();
            this.stannum$bannerOwnerUuid = self.getOwnerId();
            this.stannum$bannerExpireGameTime = ((Entity) (Object) this).m_9236_().m_46467_() + 20L;
        }
    }
}
