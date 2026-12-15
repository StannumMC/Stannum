package io.github.stannummc.stannum.mixin.goetyfix;

import com.example.goetyfix.PlayerLeakFixer;
import io.github.stannummc.stannum.compat.goety.addons.GoetyFixCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces per-entity {@code entity.getClass().getName().contains("goety_cataclysm")} string scans
 * in {@link PlayerLeakFixer} with a zero-allocation {@link ClassValue} lookup.
 */
@Mixin(value = PlayerLeakFixer.class, remap = false)
public abstract class GoetyFixPlayerLeakFilterMixin {

    @Inject(
            method = "clearCasterField(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)I",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastRejectNonGcCasterField(
            Entity entity, Player player, CallbackInfoReturnable<Integer> cir) {
        if (!GoetyFixCompat.isGoetyCataclysmEntity(entity)) {
            cir.setReturnValue(0);
        }
    }

    @Inject(
            method = "clearCasterIfRemoved(Lnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastRejectNonGcCasterRemoved(Entity entity, CallbackInfo ci) {
        if (!GoetyFixCompat.isGoetyCataclysmEntity(entity)) {
            ci.cancel();
        }
    }
}
