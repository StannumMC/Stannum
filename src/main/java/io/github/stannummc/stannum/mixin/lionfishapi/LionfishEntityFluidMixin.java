package io.github.stannummc.stannum.mixin.lionfishapi;

import io.github.stannummc.stannum.compat.LionfishCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Entity.class, priority = 2000, remap = false)
public abstract class LionfishEntityFluidMixin {
    @Dynamic("Merged onto Entity by com.github.L_Ender.lionfishapi.mixin.EntityMixin (@ModifyVariable fluidCollision)")
    @Inject(
            method = "@stannum:merged(com.github.L_Ender.lionfishapi.mixin.EntityMixin#fluidCollision(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;)",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void stannum$fastFluidCollision(Vec3 original, CallbackInfoReturnable<Vec3> cir) {
        if (!LionfishCompat.FAST_FLUID_ENABLED) {
            return;
        }
        cir.setReturnValue(LionfishCompat.resolveFluidCollision((Entity) (Object) this, original));
    }
}
