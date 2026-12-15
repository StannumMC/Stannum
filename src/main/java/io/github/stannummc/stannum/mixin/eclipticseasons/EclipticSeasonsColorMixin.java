package io.github.stannummc.stannum.mixin.eclipticseasons;

import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import com.teamtea.eclipticseasons.api.constant.solar.color.leaves.BirchLeavesColor;
import com.teamtea.eclipticseasons.api.constant.solar.color.leaves.LeaveColor;
import com.teamtea.eclipticseasons.client.color.season.BiomeColorsHandler;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BiomeColorsHandler.class, remap = false)
abstract class EclipticSeasonsColorMixin {
    @Unique private static volatile boolean stannum$fixColorDisabled;
    @Inject(method = "getSpruceColor(Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/core/BlockPos;I)I", at = @At("HEAD"), cancellable = true)
    private static void stannum$fastSpruceColor(BlockState state, BlockAndTintGetter getter, BlockPos pos,
                                                int tintIndex, CallbackInfoReturnable<Integer> callback) {
        if (EclipticSeasonsCompat.shouldBypassLeavesSeasonalColor()) {
            callback.setReturnValue(FoliageColor.m_46106_());
        }
    }

    @Inject(method = "getBirchColor(Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/core/BlockPos;I)I", at = @At("HEAD"), cancellable = true)
    private static void stannum$fastBirchColor(BlockState state, BlockAndTintGetter getter, BlockPos pos,
                                               int tintIndex, CallbackInfoReturnable<Integer> callback) {
        if (EclipticSeasonsCompat.shouldBypassLeavesSeasonalColor()) {
            callback.setReturnValue(FoliageColor.m_46112_());
        }
    }

    @Inject(method = "getMangroveColor(Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/core/BlockPos;I)I", at = @At("HEAD"), cancellable = true)
    private static void stannum$fastMangroveColor(BlockState state, BlockAndTintGetter getter, BlockPos pos,
                                                  int tintIndex, CallbackInfoReturnable<Integer> callback) {
        if (EclipticSeasonsCompat.shouldBypassLeavesSeasonalColor()) {
            callback.setReturnValue(FoliageColor.m_220346_());
        }
    }

    @Inject(method = "getLeavesColor(I[Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
            + "Lnet/minecraft/core/BlockPos;)I", at = @At("HEAD"), cancellable = true)
    private static void stannum$fastLeavesColor(int original, LeaveColor[] colors, BlockPos pos,
                                                CallbackInfoReturnable<Integer> callback) {
        if (EclipticSeasonsCompat.shouldBypassLeavesSeasonalColor()) {
            callback.setReturnValue(original);
        }
    }

    @Unique
    private static long stannum$tryFastFixBirchColor(LeaveColor[] colors, BlockPos pos,
                                                     SolarTerm solarTerm, int color) {
        if (stannum$fixColorDisabled) {
            return -1L;
        }
        try {
            if (!(colors instanceof BirchLeavesColor[])) {
                return Integer.toUnsignedLong(color);
            }
            if (solarTerm == null || pos == null) {
                return -1L;
            }
            if (solarTerm.isInTerms(SolarTerm.END_OF_HEAT, SolarTerm.LIGHT_SNOW)) {
                float sx = (float) ((Math.sin((float) pos.m_123341_() / 16.0F) + 1.0D) / 2.0D);
                float sy = (float) ((Math.sin((float) pos.m_123342_() / 128.0F) + 1.0D) / 2.0D);
                float sz = (float) ((Math.sin((float) pos.m_123343_() / 32.0F) + 1.0D) / 2.0D);
                float avg = (sx + sy + sz) / 3.0F;
                float hue = 0.025F + avg * 0.14F;
                return Integer.toUnsignedLong(EclipticSeasonsCompat.hsbToRgb(hue, 1.0F, 1.0F));
            }
            return Integer.toUnsignedLong(color);
        } catch (Throwable failure) {
            stannum$fixColorDisabled = true;
            OptimizationWarnings.fallback("EclipticSeasonsColorMixin", "BiomeColorsHandler.fixColor", failure);
            return -1L;
        }
    }

    @Inject(method = "fixColor([Lcom/teamtea/eclipticseasons/api/constant/solar/color/leaves/LeaveColor;"
            + "Lnet/minecraft/core/BlockPos;"
            + "Lcom/teamtea/eclipticseasons/api/constant/solar/SolarTerm;I)I",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$fastFixBirchColor(LeaveColor[] colors, BlockPos pos, SolarTerm solarTerm,
                                                  int color, CallbackInfoReturnable<Integer> callback) {
        long packed = stannum$tryFastFixBirchColor(colors, pos, solarTerm, color);
        if (packed >= 0L) {
            callback.setReturnValue((int) packed);
        }
    }

    @Inject(method = "lambda$static$0(Lnet/minecraft/world/level/biome/Biome;DD)I",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastGrassResolver(Biome biome, double x, double z,
                                                  CallbackInfoReturnable<Integer> callback) {
        if (biome != null && EclipticSeasonsCompat.shouldBypassSeasonalColor()) {
            callback.setReturnValue(biome.m_47464_(x, z));
        }
    }

    @Inject(method = "lambda$static$1(Lnet/minecraft/world/level/biome/Biome;DD)I",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$fastFoliageResolver(Biome biome, double x, double z,
                                                    CallbackInfoReturnable<Integer> callback) {
        if (biome != null && EclipticSeasonsCompat.shouldBypassSeasonalColor()) {
            callback.setReturnValue(biome.m_47542_());
        }
    }
}
