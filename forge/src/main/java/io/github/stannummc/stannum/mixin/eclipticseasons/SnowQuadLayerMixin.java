package io.github.stannummc.stannum.mixin.eclipticseasons;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "com.teamtea.eclipticseasons.client.core.ModelManager",
        "com.teamtea.eclipticseasons.client.core.ExtraModelManager"
}, priority = 500, remap = false)
abstract class SnowQuadLayerMixin {}
