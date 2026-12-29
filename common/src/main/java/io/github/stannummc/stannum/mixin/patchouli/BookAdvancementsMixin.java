package io.github.stannummc.stannum.mixin.patchouli;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "vazkii.patchouli.common.book.Book", remap = false)
abstract class BookAdvancementsMixin {}
