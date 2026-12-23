package io.github.stannummc.stannum.mixin.mowziesmobs;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.bobmowzie.mowziesmobs.server.world.feature.structure.WroughtnautChamberStructure", remap = false)
abstract class WroughtnautColumnMixin {}
