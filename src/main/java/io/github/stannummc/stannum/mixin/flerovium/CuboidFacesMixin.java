package io.github.stannummc.stannum.mixin.flerovium;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.immediate.model.ModelCuboid", priority = 500, remap = false)
abstract class CuboidFacesMixin {}
