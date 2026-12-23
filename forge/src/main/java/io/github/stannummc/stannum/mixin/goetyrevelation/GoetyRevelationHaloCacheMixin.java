package io.github.stannummc.stannum.mixin.goetyrevelation;

import io.github.stannummc.stannum.compat.goety.addons.RevelationRenderTypeCache;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import z1gned.goetyrevelation.util.ATAHelper;

/**
 * Caches {@link ATAHelper#hasHalo} and {@link ATAHelper#hasBrokenHalo} per entity per tick so
 * Curios capability and slot stacks are queried at most once per entity per tick.
 */
@Mixin(value = ATAHelper.class, remap = false)
public abstract class GoetyRevelationHaloCacheMixin {
    @Unique
    private static final ThreadLocal<Boolean> STANNUM$COMPUTING =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(method = "hasHalo(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void stannum$cacheHasHalo(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (STANNUM$COMPUTING.get()) {
            return;
        }
        boolean result = RevelationRenderTypeCache.getCachedHasHalo(entity, e -> {
            STANNUM$COMPUTING.set(Boolean.TRUE);
            try {
                return ATAHelper.hasHalo(e);
            } finally {
                STANNUM$COMPUTING.set(Boolean.FALSE);
            }
        });
        cir.setReturnValue(result);
    }

    @Inject(method = "hasBrokenHalo(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
    private static void stannum$cacheHasBrokenHalo(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
        if (STANNUM$COMPUTING.get()) {
            return;
        }
        boolean result = RevelationRenderTypeCache.getCachedHasBrokenHalo(entity, e -> {
            STANNUM$COMPUTING.set(Boolean.TRUE);
            try {
                return ATAHelper.hasBrokenHalo(e);
            } finally {
                STANNUM$COMPUTING.set(Boolean.FALSE);
            }
        });
        cir.setReturnValue(result);
    }
}
