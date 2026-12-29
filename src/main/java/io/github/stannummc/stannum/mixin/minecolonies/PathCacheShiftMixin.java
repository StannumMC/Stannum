package io.github.stannummc.stannum.mixin.minecolonies;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.minecolonies.core.entity.pathfinding.world.CachingBlockLookup", remap = false)
abstract class PathCacheShiftMixin {}
