package io.github.stannummc.stannum.mixin.revelationfix;

import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Optimizes {@code RevelationFix}'s {@code EntityMixin#fluidCollision(Vec3)} merged onto
 * {@link Entity}: fast-returns {@code original} in O(1) unless Apocalyptium boots or an external
 * {@code StandOnFluidEvent} listener can cancel, and uses a zero-allocation 6-offset fluid scan
 * when evaluation is required.
 */
@Mixin(value = Entity.class, priority = 2000, remap = false)
public abstract class RevelationFixFluidCollisionMixin {

    @Dynamic("Merged onto Entity by com.mega.revelationfix.mixin.EntityMixin (@ModifyVariable fluidCollision)")
    @Inject(
            method = "@stannum:merged(com.mega.revelationfix.mixin.EntityMixin#fluidCollision(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;)",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void stannum$fastFluidCollision(Vec3 original, CallbackInfoReturnable<Vec3> cir) {
        cir.setReturnValue(RevelationFixCompat.evaluateFluidCollision((Entity) (Object) this, original));
    }
}
