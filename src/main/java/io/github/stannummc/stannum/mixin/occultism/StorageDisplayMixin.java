package io.github.stannummc.stannum.mixin.occultism;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase", remap = false)
abstract class StorageDisplayMixin {}
