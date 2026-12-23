package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FoliagePlacer.class, remap = false)
abstract class FoliagePlacerFastMixin {
    @Inject(method = "m_272253_", at = @At("HEAD"), cancellable = true)
    private static void stannum$tryPlaceLeafFast(
            LevelSimulatedReader level,
            FoliagePlacer.FoliageSetter setter,
            RandomSource random,
            TreeConfiguration config,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> callback
    ) {
        if (!(level instanceof WorldGenRegion region)) {
            return;
        }
        BlockState existing = region.m_8055_(pos);
        if (!existing.m_60795_() && !existing.m_204336_(BlockTags.f_278411_)) {
            callback.setReturnValue(Boolean.FALSE);
            return;
        }
        BlockState leafState = config.f_161213_.m_213972_(random, pos);
        if (leafState.m_61138_(BlockStateProperties.f_61362_)) {
            boolean isWater = !existing.m_60795_()
                    && existing.m_60819_().m_164512_(Fluids.f_76193_);
            if (leafState.m_61143_(BlockStateProperties.f_61362_) != isWater) {
                leafState = leafState.m_61124_(BlockStateProperties.f_61362_, Boolean.valueOf(isWater));
            }
        }
        setter.m_271838_(pos, leafState);
        callback.setReturnValue(Boolean.TRUE);
    }
}
