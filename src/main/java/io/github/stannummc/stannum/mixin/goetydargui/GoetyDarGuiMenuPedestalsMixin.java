package io.github.stannummc.stannum.mixin.goetydargui;

import com.Polarice3.Goety.common.blocks.entities.PedestalBlockEntity;
import com.luoyanyuchen.goetydargui.ritual.DarkAltarMenu;
import io.github.stannummc.stannum.compat.goety.addons.GoetyDarGuiCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Replaces the {@code 17x17x17 = 4,913} per-block {@code getBlockEntity} cube scan in
 * {@link DarkAltarMenu#findNearbyPedestals} with loaded-chunk block entity map iteration.
 */
@Mixin(value = DarkAltarMenu.class, remap = false)
public abstract class GoetyDarGuiMenuPedestalsMixin {

    @Inject(
            method = "findNearbyPedestals(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Ljava/util/List;",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void stannum$fastFindNearbyPedestals(
            Level level, BlockPos center, CallbackInfoReturnable<List<PedestalBlockEntity>> cir) {
        cir.setReturnValue(GoetyDarGuiCompat.findNearbyPedestalsFast(level, center));
    }
}
