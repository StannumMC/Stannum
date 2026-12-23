package io.github.stannummc.stannum.mixin.mods;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.cerbon.bosses_of_mass_destruction.capability.ChunkBlockCache", remap = false)
abstract class WardCacheMixin {
    @Shadow @Final private HashMap<ChunkPos, HashMap<Block, HashSet<BlockPos>>> map;

    // Keep the fresh, mutable empty list and the immutable snapshot used for present entries.
    @Inject(method = "getBlocksFromChunk", at = @At("HEAD"), cancellable = true)
    private void stannum$find(ChunkPos chunk, Block block, CallbackInfoReturnable<List<BlockPos>> cir) {
        var entries = map.get(chunk);
        if (entries == null) return;
        var positions = entries.get(block);
        if (positions != null) cir.setReturnValue(positions.stream().toList());
    }
}
