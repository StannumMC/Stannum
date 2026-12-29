package io.github.stannummc.stannum.mixin.cosmeticarmor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "lain.mods.cos.impl.client.PlayerRenderHandler", priority = 500, remap = false)
abstract class CosmeticRestoreMixin {}
