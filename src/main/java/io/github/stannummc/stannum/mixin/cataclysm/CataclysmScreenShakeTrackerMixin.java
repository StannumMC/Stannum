package io.github.stannummc.stannum.mixin.cataclysm;

import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Entity.class, remap = false)
public abstract class CataclysmScreenShakeTrackerMixin {
    @Inject(method = "onAddedToWorld", at = @At("TAIL"), remap = false, require = 0)
    private void stannum$onAddedToWorld(CallbackInfo ci) {
        if (CataclysmCompat.SCREEN_SHAKE_INDEX_ENABLED) {
            CataclysmCompat.onEntityAdded((Entity) (Object) this);
        }
    }

    @Inject(method = "onRemovedFromWorld", at = @At("TAIL"), remap = false, require = 0)
    private void stannum$onRemovedFromWorld(CallbackInfo ci) {
        if (CataclysmCompat.SCREEN_SHAKE_INDEX_ENABLED) {
            CataclysmCompat.onEntityRemoved((Entity) (Object) this);
        }
    }
}
