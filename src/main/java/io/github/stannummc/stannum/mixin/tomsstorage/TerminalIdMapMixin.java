package io.github.stannummc.stannum.mixin.tomsstorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "com.tom.storagemod.util.TerminalSyncManager", remap = false)
abstract class TerminalIdMapMixin {}
