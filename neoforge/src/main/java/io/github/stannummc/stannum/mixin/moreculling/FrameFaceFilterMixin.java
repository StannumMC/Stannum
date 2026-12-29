package io.github.stannummc.stannum.mixin.moreculling;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.minecraft.client.renderer.block.ModelBlockRenderer", priority = 800, remap = false)
abstract class FrameFaceFilterMixin {}
