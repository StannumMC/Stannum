package io.github.stannummc.stannum.mixin.superbwarfare;

import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareEntityIndex;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, remap = false)
public abstract class SuperbWarfareEntityTrackerMixin {
    @Inject(method = "onAddedToLevel", at = @At("TAIL"), remap = false, require = 0)
    private void stannum$onAddedToLevel(CallbackInfo ci) {
        SuperbWarfareEntityIndex.onEntityAdded((Entity) (Object) this);
    }

    @Inject(method = "onRemovedFromLevel", at = @At("TAIL"), remap = false, require = 0)
    private void stannum$onRemovedFromLevel(CallbackInfo ci) {
        SuperbWarfareEntityIndex.onEntityRemoved((Entity) (Object) this);
    }
}
