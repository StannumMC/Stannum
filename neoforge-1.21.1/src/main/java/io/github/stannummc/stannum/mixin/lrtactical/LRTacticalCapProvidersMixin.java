package io.github.stannummc.stannum.mixin.lrtactical;

import io.github.stannummc.stannum.compat.CombatAttachment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Optional;

@Pseudo
@Mixin(targets = "me.xjqsh.lrtactical.capability.CombatProperties", remap = false)
abstract class LRTacticalCapProvidersMixin implements CombatAttachment {
    @Unique private final Optional<?> stannum$wrapper = Optional.of(this);

    @Override
    public Optional<?> stannum$asOptional() {
        return stannum$wrapper;
    }

    @Redirect(method = "get", at = @At(value = "INVOKE",
            target = "Ljava/util/Optional;of(Ljava/lang/Object;)Ljava/util/Optional;"))
    private static Optional<?> stannum$reuseOptional(Object data) {
        return data instanceof CombatAttachment cached ? cached.stannum$asOptional() : Optional.of(data);
    }
}
