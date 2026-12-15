package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.events.PotionEvents;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.UUID;

@Pseudo
@Mixin(value = PotionEvents.class, remap = false)
public abstract class GoetyEventPotionTickLegacyMixin {

    @Redirect(
            method = {
                    "Lcom/Polarice3/Goety/common/events/PotionEvents;LivingEffects(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
                    "Lcom/Polarice3/Goety/common/events/PotionEvents;ChargeEffect(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V"
            },
            at = @At(value = "INVOKE", target = "Ljava/util/UUID;fromString(Ljava/lang/String;)Ljava/util/UUID;"),
            require = 0
    )
    private static UUID stannum$reusePotionTickUuid(String raw) {
        return GoetyCommonCompat.resolveLegacyUuid(raw);
    }

    @Redirect(
            method = {
                    "Lcom/Polarice3/Goety/common/events/PotionEvents;LivingEffects(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V",
                    "Lcom/Polarice3/Goety/common/events/PotionEvents;ChargeEffect(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V"
            },
            at = @At(
                    value = "NEW",
                    target = "(Ljava/util/UUID;Ljava/lang/String;DLnet/minecraft/world/entity/ai/attributes/AttributeModifier$Operation;)Lnet/minecraft/world/entity/ai/attributes/AttributeModifier;"
            ),
            require = 0
    )
    private static AttributeModifier stannum$reusePotionTickModifier(
            UUID id,
            String name,
            double amount,
            AttributeModifier.Operation operation
    ) {
        return GoetyCommonCompat.resolveLegacyModifier(id, name, amount, operation);
    }
}
