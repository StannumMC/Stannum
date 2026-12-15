package io.github.stannummc.stannum.mixin.shouldersurfing;

import com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera;
import com.github.exopandora.shouldersurfing.config.CameraConfig;
import com.github.exopandora.shouldersurfing.config.Config;
import io.github.stannummc.stannum.compat.ShoulderSurfingCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ShoulderSurfingCamera.class, remap = false)
abstract class ShoulderSurfing5CollisionCacheMixin {
    @Inject(
            method = "hasNoCollision(Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/BlockGetter;"
                    + "Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$fastHasNoCollision(
            BlockState state,
            BlockGetter level,
            BlockPos pos,
            CallbackInfoReturnable<Boolean> cir
    ) {
        Config.ClientConfig clientConfig = Config.CLIENT;
        if (clientConfig == null) {
            return;
        }
        CameraConfig cameraConfig = clientConfig.getCameraConfig();
        if (cameraConfig == null) {
            return;
        }
        cir.setReturnValue(ShoulderSurfingCompat.hasNoCollision5(
                state, level, pos, cameraConfig.getNonCollidableBlocks()));
    }
}
