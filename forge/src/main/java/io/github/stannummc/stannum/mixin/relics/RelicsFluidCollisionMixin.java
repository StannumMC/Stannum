package io.github.stannummc.stannum.mixin.relics;

import io.github.stannummc.stannum.compat.RelicsFluidCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts {@code Relics}'s {@code it.hurts.sskirillss.relics.mixin.EntityMixin#fluidCollision(Vec3)}
 * merged onto {@link Entity} (renamed by Mixin to {@code localvar$<uid>$fluidCollision}) via
 * {@link RelicsFluidCompat.MergedMixinSelector} so it coexists cleanly alongside {@code LionfishAPI}
 * and {@code RevelationFix}.
 *
 * <p>Eliminates per-{@code Entity.move} {@code int[12][3]} + 12 {@code BlockPos} + 24 {@code VoxelShape}
 * allocations and 12 {@code Level.getFluidState} queries for all non-eligible entities while preserving
 * 100% identical fluid-walking behavior for {@code AquaWalkerItem}, {@code MagmaWalkerItem}, and any
 * external {@code FluidCollisionEvent} listener.
 */
@Mixin(value = Entity.class, priority = 2000, remap = false)
public abstract class RelicsFluidCollisionMixin {

    @Dynamic("Merged onto Entity by it.hurts.sskirillss.relics.mixin.EntityMixin (@ModifyVariable fluidCollision)")
    @Inject(
            method = "@stannum:merged(it.hurts.sskirillss.relics.mixin.EntityMixin#fluidCollision(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;)",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void stannum$fastRelicsFluidCollision(Vec3 original, CallbackInfoReturnable<Vec3> cir) {
        if (!RelicsFluidCompat.FAST_FLUID_ENABLED) {
            return;
        }
        cir.setReturnValue(RelicsFluidCompat.resolveFluidCollision((Entity) (Object) this, original));
    }
}
