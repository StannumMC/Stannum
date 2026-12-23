package io.github.stannummc.stannum.mixin.eclipticseasons;

import com.teamtea.eclipticseasons.client.core.ModelManager;
import com.teamtea.eclipticseasons.client.model.SnowyBakedModelWrapper;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import io.github.stannummc.stannum.mixin.embeddium.WorldSliceLookup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.GrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = ModelManager.class, remap = false)
abstract class EclipticSeasonsModelMixin {
    @Unique
    private static volatile boolean stannum$modelDisabled;

    @Unique
    private static boolean stannum$shouldReturnFalseCutoutMipped() {
        if (stannum$modelDisabled) {
            return false;
        }
        try {
            return !EclipticSeasonsCompat.isSnowyWinter();
        } catch (Throwable failure) {
            stannum$modelDisabled = true;
            OptimizationWarnings.fallback("EclipticSeasonsModelMixin", "ModelManager.shouldCutoutMipped", failure);
            return false;
        }
    }

    @Unique
    private static boolean stannum$shouldReturnQuadsCancelTop(BakedModel model) {
        if (stannum$modelDisabled) {
            return false;
        }
        try {
            return !EclipticSeasonsCompat.isSnowyWinter() && !(model instanceof SnowyBakedModelWrapper);
        } catch (Throwable failure) {
            stannum$modelDisabled = true;
            OptimizationWarnings.fallback("EclipticSeasonsModelMixin", "ModelManager.cancelTop", failure);
            return false;
        }
    }

    @Unique
    private static boolean stannum$shouldReturnNullFindModel(BlockAndTintGetter blockAndTintGetter,
                                                             BlockPos pos, BlockState state) {
        if (stannum$modelDisabled) {
            return false;
        }
        try {
            if (EclipticSeasonsCompat.isSnowyWinter()) {
                return false;
            }
            // When SnowyWinter is disabled, upstream findModel can ONLY return a model for GrassBlock
            // with FlowerOnGrass enabled during Spring when the block directly above is air.
            if (state == null || !(state.m_60734_() instanceof GrassBlock)
                    || !EclipticSeasonsCompat.isFlowerOnGrass()) {
                return true;
            }
            Minecraft mc = Minecraft.m_91087_();
            ClientLevel level = mc == null ? null : mc.f_91073_;
            if (level == null || !EclipticSeasonsCompat.isSpring(level)) {
                return true;
            }
            if (blockAndTintGetter != null && pos != null) {
                BlockState above = blockAndTintGetter instanceof WorldSliceLookup slice
                        ? slice.stannum$getBlockState(pos.m_123341_(), pos.m_123342_() + 1, pos.m_123343_())
                        : blockAndTintGetter.m_8055_(pos.m_7494_());
                if (above != null && !above.m_60795_()) {
                    return true;
                }
            }
            return false;
        } catch (Throwable failure) {
            stannum$modelDisabled = true;
            OptimizationWarnings.fallback("EclipticSeasonsModelMixin", "ModelManager.findModel", failure);
            return false;
        }
    }

    @Inject(method = "shouldCutoutMipped(Lnet/minecraft/world/level/block/state/BlockState;)Z",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastCutoutMipped(BlockState state, CallbackInfoReturnable<Boolean> callback) {
        if (stannum$shouldReturnFalseCutoutMipped()) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "cancelTop(Lnet/minecraft/client/resources/model/BakedModel;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/core/Direction;"
            + "Lnet/minecraft/util/RandomSource;J"
            + "Ljava/util/List;)Ljava/util/List;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastCancelTop(BakedModel model, BlockAndTintGetter blockAndTintGetter,
                                              BlockState state, BlockPos pos, Direction direction,
                                              RandomSource random, long seed, List<BakedQuad> quads,
                                              CallbackInfoReturnable<List<BakedQuad>> callback) {
        if (stannum$shouldReturnQuadsCancelTop(model)) {
            callback.setReturnValue(quads);
        }
    }

    @Inject(method = "findModel(Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/util/RandomSource;)Lnet/minecraft/client/resources/model/BakedModel;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastFindModel(BlockAndTintGetter blockAndTintGetter, BlockPos pos,
                                              BlockState state, RandomSource random,
                                              CallbackInfoReturnable<BakedModel> callback) {
        if (stannum$shouldReturnNullFindModel(blockAndTintGetter, pos, state)) {
            callback.setReturnValue(null);
        }
    }
}
