package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.hostile.Wight;
import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(value = Wight.class, remap = false)
public abstract class GoetyClientWightLookupMixin {
    @Inject(
            method = "findWight(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)Lcom/Polarice3/Goety/common/entities/hostile/Wight;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastTrackedFindWight(
            Entity entity, Predicate<Wight> predicate, CallbackInfoReturnable<Wight> cir) {
        if (GoetyEntityRenderTracker.ENTITY_TRACKER_ENABLED) {
            cir.setReturnValue(GoetyEntityRenderTracker.findWight(entity, predicate));
        }
    }
}
