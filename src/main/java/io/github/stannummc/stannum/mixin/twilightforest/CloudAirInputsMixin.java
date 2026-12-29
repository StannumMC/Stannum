package io.github.stannummc.stannum.mixin.twilightforest;

import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.EmptyFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = {Level.class, LevelChunk.class, ClientChunkCache.class, Heightmap.Types.class,
        BlockBehaviour.BlockStateBase.class, FluidState.class, EmptyFluid.class}, priority = 450, remap = false)
abstract class CloudAirInputsMixin {}
