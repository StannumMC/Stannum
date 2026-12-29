package io.github.stannummc.stannum.mixin.storagedrawers;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.jaquadro.minecraft.storagedrawers.client.renderer.BlockEntityDrawersRenderer", remap = false)
abstract class DrawerLabelsMixin {}
