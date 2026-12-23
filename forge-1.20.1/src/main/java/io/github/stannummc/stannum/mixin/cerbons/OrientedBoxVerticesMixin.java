package io.github.stannummc.stannum.mixin.cerbons;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.cerbon.cerbons_api.api.multipart_entities.util.OrientedBox", remap = false)
abstract class OrientedBoxVerticesMixin {}
