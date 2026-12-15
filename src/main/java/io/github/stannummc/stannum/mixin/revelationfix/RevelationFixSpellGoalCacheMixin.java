package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.common.compat.SafeClass;
import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import net.minecraft.world.entity.ai.goal.Goal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Caches {@link SafeClass#isSpellGoal(Goal)} per {@link Goal} subclass via {@link ClassValue},
 * eliminating repeated {@code Class.getSimpleName()} reflection and substring scans per AI tick.
 */
@Pseudo
@Mixin(value = SafeClass.class, remap = false)
public abstract class RevelationFixSpellGoalCacheMixin {

    @Inject(
            method = "isSpellGoal(Lnet/minecraft/world/entity/ai/goal/Goal;)Z",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$getCachedSpellGoal(Goal goal, CallbackInfoReturnable<Boolean> cir) {
        if (goal == null) {
            cir.setReturnValue(false);
            return;
        }
        byte cached = RevelationFixCompat.getSpellGoalCachedState(goal.getClass());
        if (cached != 0) {
            cir.setReturnValue(cached == 2);
        }
    }

    @Inject(
            method = "isSpellGoal(Lnet/minecraft/world/entity/ai/goal/Goal;)Z",
            at = @At("RETURN"),
            require = 0
    )
    private static void stannum$storeCachedSpellGoal(Goal goal, CallbackInfoReturnable<Boolean> cir) {
        if (goal != null) {
            RevelationFixCompat.putSpellGoalCachedState(goal.getClass(), cir.getReturnValueZ());
        }
    }
}
