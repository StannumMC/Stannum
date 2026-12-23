package io.github.stannummc.stannum.mixin.embeddium;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.api.vertex.format.common.EntityVertex", remap = false, priority = 2000)
abstract class PhysicsModelVertexCallbackMixin {}
