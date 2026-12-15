package io.github.stannummc.stannum.mixin.embeddiumplus;

import io.github.stannummc.stannum.compat.embeddium.EmbeddiumPlusCompat;
import me.srrapero720.embeddiumplus.foundation.fastmodels.FastModels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(value = FastModels.class, remap = false)
public abstract class EmbeddiumPlusFastModelsMixin {
    @Overwrite(remap = false)
    public static boolean canUseOnChests() {
        return EmbeddiumPlusCompat.canUseOnChests();
    }
}
