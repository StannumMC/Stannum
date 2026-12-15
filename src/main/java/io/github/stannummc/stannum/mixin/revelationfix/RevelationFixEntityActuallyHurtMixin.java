package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.util.entity.EntityActuallyHurt;
import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces {@code RevelationFix 4.0}'s unsynchronized / live-health-mutating
 * {@link EntityActuallyHurt#checkAndSave(LivingEntity)} with a thread-safe, strictly read-only
 * hierarchy accessor lookup. Probe-gated so {@code RF 4.9} skips this Mixin automatically.
 */
@Pseudo
@Mixin(value = EntityActuallyHurt.class, remap = false)
public abstract class RevelationFixEntityActuallyHurtMixin {

    @Inject(
            method = "checkAndSave(Lnet/minecraft/world/entity/LivingEntity;)Lcom/mega/revelationfix/util/entity/EntityActuallyHurt$IndexAndType;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$checkAndSaveReadOnly(
            LivingEntity living, CallbackInfoReturnable<EntityActuallyHurt.IndexAndType> cir) {
        cir.setReturnValue(RevelationFixCompat.resolveHealthDataReadOnly(living));
    }
}
