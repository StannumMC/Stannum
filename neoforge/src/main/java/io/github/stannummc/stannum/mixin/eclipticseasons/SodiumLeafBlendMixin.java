package io.github.stannummc.stannum.mixin.eclipticseasons;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.teamtea.eclipticseasons.compat.sodium.SodiumBlenderColorProvider", remap = false)
interface SodiumLeafBlendMixin {}
