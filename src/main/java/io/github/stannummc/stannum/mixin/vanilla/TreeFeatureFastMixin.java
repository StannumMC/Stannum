package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.feature.TreeFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = TreeFeature.class, remap = false)
abstract class TreeFeatureFastMixin {
    @Unique private static final Direction[] STANNUM_DIRECTIONS = Direction.values();

    @Redirect(method = "m_225251_", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/Direction;values()[Lnet/minecraft/core/Direction;"))
    private static Direction[] stannum$sharedDirections() {
        return STANNUM_DIRECTIONS;
    }
}
