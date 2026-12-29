package io.github.stannummc.stannum.mixin.attributeview;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apothic_attributes.client.AttributesGui", remap = false)
abstract class AttributeNamesMixin {}
