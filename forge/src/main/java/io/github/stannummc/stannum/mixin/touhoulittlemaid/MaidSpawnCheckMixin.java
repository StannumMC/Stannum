package io.github.stannummc.stannum.mixin.touhoulittlemaid;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.github.tartaricacid.touhoulittlemaid.init.registry.MobSpawnInfoRegistry", priority = 500, remap = false)
abstract class MaidSpawnCheckMixin {}
