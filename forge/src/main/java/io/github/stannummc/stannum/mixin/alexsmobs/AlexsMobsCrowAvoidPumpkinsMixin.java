package io.github.stannummc.stannum.mixin.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityCrow;
import io.github.stannummc.stannum.compat.AlexsMobsCompat;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Accelerates {@code EntityCrow$AIAvoidPumpkins#searchForDestination()} ({@code 40x40x11 = 17,600} blocks)
 * via {@code LevelChunkSection.maybeHas} palette pre-filtering while visiting candidate blocks in the
 * exact upstream {@code (dyLoop, r, dx, dz)} spiral order.
 */
@Mixin(targets = "com.github.alexthe666.alexsmobs.entity.EntityCrow$AIAvoidPumpkins", remap = false)
public abstract class AlexsMobsCrowAvoidPumpkinsMixin {
    @Unique
    private static final ThreadLocal<BlockPos[]> STANNUM_OUT_POS =
            ThreadLocal.withInitial(() -> new BlockPos[1]);

    @Shadow
    @Final
    private int searchLength;

    @Shadow
    protected BlockPos destinationBlock;

    @Shadow
    @Final
    EntityCrow this$0;

    @Inject(
            method = "searchForDestination()Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void stannum$fastSearchForDestination(CallbackInfoReturnable<Boolean> cir) {
        if (!AlexsMobsCompat.FAST_CROW_AI_ENABLED) {
            return;
        }
        BlockPos[] out = STANNUM_OUT_POS.get();
        out[0] = null;
        Boolean result = AlexsMobsCompat.tryFindNearestPumpkin(this.this$0, this.searchLength, out);
        if (result == null) {
            return;
        }
        if (result) {
            this.destinationBlock = out[0];
            out[0] = null;
            cir.setReturnValue(Boolean.TRUE);
        } else {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
