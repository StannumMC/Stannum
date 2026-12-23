package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.ServantUtil;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServantUtil.class, remap = false)
public abstract class GoetyServantHealMixin {

    @Inject(
            method = "healServant(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At("HEAD"),
            cancellable = true)
    private static void stannum$fastSkipFullHealthServant(
            Player owner,
            LivingEntity servant,
            CallbackInfo ci) {
        if (owner == null
                || servant == null
                || servant.m_9236_().f_46443_
                || servant.m_21223_() >= servant.m_21233_()
                || servant.m_6060_()
                || servant.m_21224_()) {
            ci.cancel();
        }
    }
}
