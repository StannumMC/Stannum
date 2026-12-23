package io.github.stannummc.stannum.mixin.mods;

import io.github.stannummc.stannum.compat.AabbCorners;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.cerbon.cerbons_api.api.multipart_entities.util.OrientedBox", remap = false)
abstract class OrientedBoxMixin {
    @Inject(method = "getVertices(Lnet/minecraft/world/phys/AABB;)[Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"), cancellable = true)
    private static void stannum$corners(AABB box, CallbackInfoReturnable<Vec3[]> cir) {
        if (box != null && box.getClass() == AABB.class) cir.setReturnValue(AabbCorners.get(box));
    }
}
