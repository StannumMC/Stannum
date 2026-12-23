package io.github.stannummc.stannum.mixin.shouldersurfing;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.client.world.phys.BlockCollisionPredicate;
import com.github.exopandora.shouldersurfing.api.client.world.phys.IObjectPicker;
import com.github.exopandora.shouldersurfing.client.event.handler.ComputeTargetCameraOffsetEventHandlerImpl;
import io.github.stannummc.stannum.compat.ShoulderSurfingCompat;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = ComputeTargetCameraOffsetEventHandlerImpl.DynamicOffsets.class, remap = false)
abstract class ShoulderSurfing5DynamicOffsetsMixin {
    @Shadow(remap = false)
    private static BlockCollisionPredicate getBlockCollisionPredicate() {
        throw new AssertionError();
    }

    @Inject(
            method = "calcDynamicOffsets(Lnet/minecraft/client/Camera;Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/phys/Vec3;)"
                    + "Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$fastDynamicOffsets5(
            Camera camera,
            Entity cameraEntity,
            BlockGetter level,
            Vec3 offset,
            CallbackInfoReturnable<Vec3> cir
    ) {
        IShoulderSurfing ss = IShoulderSurfing.getInstance();
        if (ss == null) {
            return;
        }
        IObjectPicker picker = ss.getObjectPicker();
        if (picker == null) {
            return;
        }
        BlockCollisionPredicate predicate = getBlockCollisionPredicate();
        Vec3 fast = ShoulderSurfingCompat.calcDynamicOffsetsColliderOrNull(
                camera,
                cameraEntity,
                level,
                offset,
                ctx -> picker.clip(level, ctx, predicate));
        if (fast != null) {
            cir.setReturnValue(fast);
        }
    }
}
