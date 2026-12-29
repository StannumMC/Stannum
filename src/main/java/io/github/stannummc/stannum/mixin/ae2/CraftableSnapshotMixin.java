package io.github.stannummc.stannum.mixin.ae2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "appeng.menu.me.common.MEStorageMenu", remap = false)
abstract class CraftableSnapshotMixin {}
