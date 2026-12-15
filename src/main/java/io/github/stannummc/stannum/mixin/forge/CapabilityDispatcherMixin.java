package io.github.stannummc.stannum.mixin.forge;

import io.github.stannummc.stannum.compat.UniversalCapabilityCache;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = CapabilityDispatcher.class, remap = false)
abstract class CapabilityDispatcherMixin {
    @Redirect(method = "getCapability(Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)"
            + "Lnet/minecraftforge/common/util/LazyOptional;", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/common/capabilities/ICapabilityProvider;getCapability("
                    + "Lnet/minecraftforge/common/capabilities/Capability;Lnet/minecraft/core/Direction;)"
                    + "Lnet/minecraftforge/common/util/LazyOptional;"))
    private <T> LazyOptional<T> stannum$query(ICapabilityProvider provider, Capability<T> capability, Direction side) {
        return UniversalCapabilityCache.query(provider, capability, side);
    }
}
