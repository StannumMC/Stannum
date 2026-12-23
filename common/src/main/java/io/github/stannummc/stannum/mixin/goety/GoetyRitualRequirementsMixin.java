package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.ritual.RitualRequirements;
import io.github.stannummc.stannum.compat.goety.common.GoetyRitualStructureCache;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = RitualRequirements.class, remap = false)
public abstract class GoetyRitualRequirementsMixin {

    @Inject(
            method = "getStructures(Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Level;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$getCachedStructures(
            String craftType,
            Player pPlayer,
            BlockPos pPos,
            Level pLevel,
            CallbackInfoReturnable<Boolean> cir
    ) {
        Boolean cached = GoetyRitualStructureCache.getCachedStructureResult(craftType, pPlayer, pPos, pLevel);
        if (cached != null) {
            cir.setReturnValue(cached.booleanValue());
        }
    }

    @Inject(
            method = "getStructures(Ljava/lang/String;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/Level;)Z",
            at = @At("RETURN")
    )
    private static void stannum$storeCachedStructures(
            String craftType,
            Player pPlayer,
            BlockPos pPos,
            Level pLevel,
            CallbackInfoReturnable<Boolean> cir
    ) {
        GoetyRitualStructureCache.putStructureResult(craftType, pPos, pLevel, cir.getReturnValueZ());
    }
}
