package io.github.stannummc.stannum.mixin.bomd;

import io.github.stannummc.stannum.compat.BmdWardScan;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

@Pseudo
@Mixin(targets = "com.cerbon.bosses_of_mass_destruction.capability.ChunkBlockCache", remap = false)
abstract class BmdChunkBlockCacheMixin implements BmdWardScan.Index {
    @Shadow @Final private HashMap<ChunkPos, HashMap<Block, HashSet<BlockPos>>> map;

    @Override
    public Map<ChunkPos, HashMap<Block, HashSet<BlockPos>>> stannum$wardChunkMap() {
        return this.map;
    }
}
