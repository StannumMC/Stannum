package io.github.stannummc.stannum.mixin.physicsmod;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.diebuddies.physics.smoke.fire.MobFireRenderCollector", remap = false)
abstract class MobFireSlotMixin {}
