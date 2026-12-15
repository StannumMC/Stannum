package io.github.stannummc.stannum.mixin.modernfix;

import com.google.common.base.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import org.embeddedt.modernfix.world.gen.PositionalBiomeGetter;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Function;

@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$Context", remap = false)
abstract class SurfaceRuleBiomeSupplierMixin {
    @Shadow @Final private Function<BlockPos, Holder<Biome>> f_189542_;
    @Shadow @Final private BlockPos.MutableBlockPos f_189554_;

    @Unique private PositionalBiomeGetter stannum$biomeGetter;
    @Unique private Supplier<Holder<Biome>> stannum$biomeSupplier;

    @Redirect(method = "m_189576_(IIIIII)V", at = @At(value = "INVOKE",
            target = "Lcom/google/common/base/Suppliers;memoize(Lcom/google/common/base/Supplier;)Lcom/google/common/base/Supplier;"),
            require = 0)
    private Supplier<Holder<Biome>> stannum$reuseBiomeSupplier(Supplier<Holder<Biome>> original,
                                                               int stoneAbove, int stoneBelow, int waterHeight,
                                                               int x, int y, int z) {
        // The optional ModernFix worldgen allocation patch already replaces this call when enabled.
        if (stannum$biomeGetter == null) {
            stannum$biomeGetter = new PositionalBiomeGetter(f_189542_, f_189554_);
            stannum$biomeSupplier = stannum$biomeGetter::get;
        }
        stannum$biomeGetter.update(x, y, z);
        return stannum$biomeSupplier;
    }
}
