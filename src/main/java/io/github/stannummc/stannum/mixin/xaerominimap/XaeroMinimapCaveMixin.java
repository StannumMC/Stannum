package io.github.stannummc.stannum.mixin.xaerominimap;

import io.github.stannummc.stannum.compat.xaero.XaeroCaveStabilizer;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.common.minimap.write.MinimapWriter;

@Pseudo
@Mixin(value = MinimapWriter.class, remap = false)
abstract class XaeroMinimapCaveMixin {
    @Shadow(remap = false)
    private int loadingCaving;

    @Shadow(remap = false)
    private int lastCaving;

    @Unique
    private int stannum$frameCaving = Integer.MAX_VALUE;

    @Inject(
            method = "getCaving(ZDDDLnet/minecraft/world/level/Level;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private void stannum$stabilizeAutoCaveRoof(
            boolean manualCaveMode,
            double playerX,
            double playerY,
            double playerZ,
            Level world,
            CallbackInfoReturnable<Integer> cir
    ) {
        int rawCaving = cir.getReturnValueI();
        if (manualCaveMode) {
            XaeroCaveStabilizer.resetMinimap();
            this.stannum$frameCaving = rawCaving;
            return;
        }
        int stabilized = XaeroCaveStabilizer.stabilizeMinimap(world, playerY, rawCaving);
        this.stannum$frameCaving = stabilized;
        if (stabilized != rawCaving) {
            this.lastCaving = stabilized;
            cir.setReturnValue(stabilized);
        }
    }

    @Inject(
            method = "getCaving(DDDLnet/minecraft/world/level/Level;)I",
            at = @At("RETURN"),
            cancellable = true,
            require = 0
    )
    private void stannum$stabilizeAutoCaveRoofModern(
            double playerX,
            double playerY,
            double playerZ,
            Level world,
            CallbackInfoReturnable<Integer> cir
    ) {
        int rawCaving = cir.getReturnValueI();
        Boolean manual = XaeroCaveStabilizer.resolveManualCaveMode(this);
        if (manual == null) {
            this.stannum$frameCaving = rawCaving;
            return;
        }
        if (manual) {
            XaeroCaveStabilizer.resetMinimap();
            this.stannum$frameCaving = rawCaving;
            return;
        }
        int stabilized = XaeroCaveStabilizer.stabilizeMinimap(world, playerY, rawCaving);
        this.stannum$frameCaving = stabilized;
        if (stabilized != rawCaving) {
            this.lastCaving = stabilized;
            cir.setReturnValue(stabilized);
        }
    }

    @ModifyConstant(
            method = "onRender()V",
            constant = @Constant(longValue = XaeroCaveStabilizer.UPSTREAM_RENDER_BUDGET_NS_PER_MS),
            require = 0
    )
    private long stannum$smoothCaveRenderBudget(long originalNsPerMs) {
        if (this.stannum$frameCaving != Integer.MAX_VALUE || this.loadingCaving != Integer.MAX_VALUE) {
            return XaeroCaveStabilizer.CAVE_RENDER_BUDGET_NS_PER_MS;
        }
        return XaeroCaveStabilizer.renderBudgetNsPerMs();
    }
}
