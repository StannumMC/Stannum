package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.events.ModEvents;
import io.github.stannummc.stannum.compat.goety.common.GoetyLivingTickCache;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Eliminates redundant back-to-back {@code MiscCapHelper} capability lookups and
 * {@code CallbackInfoReturnable} allocations inside {@code ModEvents.LivingEffects}
 * across Goety {@code 2.5.49.3} and {@code 2.5.60.6}.
 *
 * <p>Note: {@code LivingEffects} starts with uppercase {@code 'L'}, so every Mixin 0.8.5
 * method selector MUST carry the explicit owner descriptor {@code Lcom/Polarice3/Goety/common/events/ModEvents;}.
 */
@Mixin(value = ModEvents.class, remap = false)
public abstract class GoetyEventModLivingMixin {
    private static final String LIVING_EFFECTS =
            "Lcom/Polarice3/Goety/common/events/ModEvents;LivingEffects("
                    + "Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V";

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;"
                            + "getEntity()Lnet/minecraft/world/entity/LivingEntity;"
            ),
            remap = false
    )
    private static LivingEntity stannum$beginLivingEffectsMiscScope(LivingEvent.LivingTickEvent event) {
        return GoetyLivingTickCache.beginLivingEffects(event);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getClientTargetID(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            remap = false
    )
    private static int stannum$fastClientTargetId(LivingEntity entity) {
        return GoetyLivingTickCache.getClientTargetID(entity);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getEnchanterTime(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            require = 0,
            remap = false
    )
    private static int stannum$fastEnchanterTime(LivingEntity entity) {
        return GoetyLivingTickCache.getEnchanterTime(entity);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getShields(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            remap = false
    )
    private static int stannum$fastShields(LivingEntity entity) {
        return GoetyLivingTickCache.getShields(entity);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getShieldTime(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            remap = false
    )
    private static int stannum$fastShieldTime(LivingEntity entity) {
        return GoetyLivingTickCache.getShieldTime(entity);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getShieldCool(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            remap = false
    )
    private static int stannum$fastShieldCool(LivingEntity entity) {
        return GoetyLivingTickCache.getShieldCool(entity);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getShakeTime(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            remap = false
    )
    private static int stannum$fastShakeTime(LivingEntity entity) {
        return GoetyLivingTickCache.getShakeTime(entity);
    }

    @Redirect(
            method = LIVING_EFFECTS,
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/Polarice3/Goety/utils/MiscCapHelper;"
                            + "getSunscreen(Lnet/minecraft/world/entity/LivingEntity;)I"
            ),
            require = 0,
            remap = false
    )
    private static int stannum$fastSunscreen(LivingEntity entity) {
        return GoetyLivingTickCache.getSunscreen(entity);
    }
}
