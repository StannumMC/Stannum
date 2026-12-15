package io.github.stannummc.stannum.mixin.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import io.github.stannummc.stannum.compat.AlexsMobsCompat;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Eliminates per-Y {@code BlockPos.below()} allocations, repeated chunk lookups, and redundant air-section
 * scans in {@code EntityCrow#getCrowGround(BlockPos)} and {@code EntityCrow#isOverWater()}.
 */
@Mixin(value = EntityCrow.class, remap = false)
public abstract class AlexsMobsCrowMixin {

    @Inject(
            method = "getCrowGround(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$fastGetCrowGround(BlockPos in, CallbackInfoReturnable<BlockPos> cir) {
        if (!AlexsMobsCompat.FAST_CROW_AI_ENABLED || in == null) {
            return;
        }
        cir.setReturnValue(AlexsMobsCompat.findCrowGround((EntityCrow) (Object) this, in));
    }

    @Inject(
            method = "isOverWater()Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$fastIsOverWater(CallbackInfoReturnable<Boolean> cir) {
        if (!AlexsMobsCompat.FAST_CROW_AI_ENABLED) {
            return;
        }
        cir.setReturnValue(AlexsMobsCompat.isCrowOverWater((EntityCrow) (Object) this));
    }
}
