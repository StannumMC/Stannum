package io.github.stannummc.stannum.mixin.alexsmobs;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.github.alexthe666.alexsmobs.event.ServerEvents", remap = false)
abstract class AlexsMobsSpawnerCacheMixin {}
