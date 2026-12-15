package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroRenderRadarCompat;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import xaero.map.palette.FastIntPalette;

import java.util.List;

@Pseudo
@Mixin(value = FastIntPalette.class, remap = false)
abstract class XaeroWorldMapPaletteMixin {
    @Shadow(remap = false)
    @Final
    private Int2IntMap indexHelper;

    @Redirect(
            method = "add(I)I",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/List;size()I",
                    ordinal = 1
            ),
            require = 0
    )
    private int stannum$skipNullScanWhenDense(List<?> elements) {
        int size = elements.size();
        // indexHelper holds one entry per distinct non-null Element; when sizes match,
        // elements contains zero null slots and the linear scan in add(int) cannot match.
        if (XaeroRenderRadarCompat.FAST_PALETTE_ENABLED && size == this.indexHelper.size()) {
            return 0;
        }
        return size;
    }
}
