package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.utils.BlockFinder;
import io.github.stannummc.stannum.compat.goety.common.GoetyChunkBlockEntityLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockFinder.class, remap = false)
public abstract class GoetyBlockFinderMixin {

    @Inject(
            method = "findBlockEntity(Lnet/minecraft/world/level/block/entity/BlockEntityType;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;III)Lnet/minecraft/world/level/block/entity/BlockEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$chunkMapFindBlockEntity(
            BlockEntityType<?> blockEntityType,
            Level level,
            BlockPos blockPos,
            int x,
            int y,
            int z,
            CallbackInfoReturnable<BlockEntity> cir
    ) {
        cir.setReturnValue(GoetyChunkBlockEntityLookup.findFirstByType(blockEntityType, level, blockPos, x, y, z));
    }
}
