package io.github.stannummc.stannum.mixin.soundphysics;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.sonicether.soundphysics.SoundPhysics", remap = false)
abstract class InitialSoundRaysMixin {}
