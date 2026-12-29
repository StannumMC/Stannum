package io.github.stannummc.stannum.mixin.soundphysics;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.sonicether.soundphysics.world.ClonedClientLevel", remap = false)
abstract class SoundChunkIndexMixin {}
