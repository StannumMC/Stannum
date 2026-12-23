package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.init.ModCapabilities;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ModCapabilities.class, remap = false)
public abstract class CataclysmCapabilitiesMixin {
    @Inject(
            method = "getCapability(Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraftforge/common/capabilities/Capability;)Ljava/lang/Object;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static <T> void stannum$singleCapabilityLookup(
            Entity entity, Capability<T> capability, CallbackInfoReturnable<T> cir) {
        if (!CataclysmCompat.FAST_CAPABILITY_ENABLED) {
            return;
        }
        if (entity == null || !entity.m_6084_()) {
            cir.setReturnValue(null);
            return;
        }
        LazyOptional<T> optional = entity.getCapability(capability);
        cir.setReturnValue(optional != null ? optional.orElse(null) : null);
    }
}
