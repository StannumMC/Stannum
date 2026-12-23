package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.world.level.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GameRules.class, remap = false)
abstract class FireTickRuleMixin {
    @Unique private GameRules.BooleanValue stannum$fireTickRule;

    @Redirect(method = "m_46207_(Lnet/minecraft/world/level/GameRules$Key;)Z",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/GameRules;m_46170_(Lnet/minecraft/world/level/GameRules$Key;)Lnet/minecraft/world/level/GameRules$Value;"))
    private GameRules.Value<?> stannum$fireTickRule(GameRules rules, GameRules.Key<GameRules.BooleanValue> key) {
        if (key != GameRules.f_46131_ || rules.getClass() != GameRules.class) {
            return rules.m_46170_(key);
        }
        var rule = stannum$fireTickRule;
        if (rule == null) {
            rule = rules.m_46170_(key);
            // Commands update the live BooleanValue in place.
            stannum$fireTickRule = rule;
        }
        return rule;
    }
}
