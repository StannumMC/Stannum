package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.PedestalBlockEntity;
import com.Polarice3.Goety.common.ritual.Ritual;
import io.github.stannummc.stannum.compat.goety.common.GoetyChunkBlockEntityLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = Ritual.class, remap = false)
public abstract class GoetyRitualPedestalsMixin {

    @Inject(
            method = "getPedestals(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Ljava/util/List;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stannum$chunkMapGetPedestals(
            Level world,
            BlockPos darkAltarPos,
            CallbackInfoReturnable<List<PedestalBlockEntity>> cir
    ) {
        cir.setReturnValue(GoetyChunkBlockEntityLookup.collectPedestals(world, darkAltarPos, Ritual.PEDESTAL_RANGE));
    }
}
