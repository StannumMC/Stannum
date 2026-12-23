package io.github.stannummc.stannum.mixin.embeddium;

import net.minecraft.util.SimpleBitStorage;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = SimpleBitStorage.class, remap = false, priority = 900)
abstract class NativeMeshUnpackMixin {}
