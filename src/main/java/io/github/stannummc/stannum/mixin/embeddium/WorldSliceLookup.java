package io.github.stannummc.stannum.mixin.embeddium;

import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(targets = "me.jellysquid.mods.sodium.client.world.WorldSlice", remap = false)
public interface WorldSliceLookup {
    @Invoker("getBlockState")
    BlockState stannum$getBlockState(int x, int y, int z);
}
