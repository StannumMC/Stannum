package io.github.stannummc.stannum.mixin.mods;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "xaero.map.palette.FastIntPalette", remap = false)
abstract class XaeroPaletteMixin {
    @Shadow @Final private Int2IntMap indexHelper;

    // The first size() selects the append index, the second bounds the search for a vacant slot.
    @Redirect(method = "add(I)I", at = @At(value = "INVOKE", target = "Ljava/util/List;size()I", ordinal = 1))
    private int stannum$skipDenseScan(List<?> elements) {
        int size = elements.size();
        return size == indexHelper.size() ? 0 : size;
    }
}
