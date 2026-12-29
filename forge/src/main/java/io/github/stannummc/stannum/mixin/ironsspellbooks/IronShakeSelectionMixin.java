package io.github.stannummc.stannum.mixin.ironsspellbooks;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "io.redspace.ironsspellbooks.api.util.CameraShakeManager", priority = 500, remap = false)
abstract class IronShakeSelectionMixin {}
