package io.github.stannummc.stannum.mixin.shouldersurfing;

import com.github.exopandora.shouldersurfing.client.ShoulderSurfingCamera;
import io.github.stannummc.stannum.compat.ShoulderSurfingCompat;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ShoulderSurfingCamera.class, remap = false)
abstract class ShoulderSurfingCameraMixin {
    @Inject(
            method = "calcDynamicOffsets(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;)"
                    + "Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$fastDynamicOffsets(
            Camera camera,
            Entity cameraEntity,
            BlockGetter level,
            Vec3 offset,
            CallbackInfoReturnable<Vec3> cir
    ) {
        Vec3 fast = ShoulderSurfingCompat.calcDynamicOffsetsOrNull(camera, cameraEntity, level, offset);
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }
}
