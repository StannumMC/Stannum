package io.github.stannummc.stannum.mixin.goety;

import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, remap = false)
public abstract class GoetyClientEntityTrackerMixin {
    @Inject(method = "onAddedToWorld", at = @At("TAIL"), remap = false)
    private void stannum$trackGoetyEntityAdded(CallbackInfo ci) {
        if (GoetyEntityRenderTracker.ENTITY_TRACKER_ENABLED) {
            GoetyEntityRenderTracker.onEntityAdded((Entity) (Object) this);
        }
    }

    @Inject(method = "onRemovedFromWorld", at = @At("TAIL"), remap = false)
    private void stannum$trackGoetyEntityRemoved(CallbackInfo ci) {
        if (GoetyEntityRenderTracker.ENTITY_TRACKER_ENABLED) {
            GoetyEntityRenderTracker.onEntityRemoved((Entity) (Object) this);
        }
    }
}
