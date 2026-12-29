package io.github.stannummc.stannum.mixin.eclipticseasons;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "com.teamtea.eclipticseasons.client.model.QuadFixer",
        "com.teamtea.eclipticseasons.client.model.bakequad.QuadFixer"
}, priority = 500, remap = false)
abstract class SnowQuadBoundsMixin {}
