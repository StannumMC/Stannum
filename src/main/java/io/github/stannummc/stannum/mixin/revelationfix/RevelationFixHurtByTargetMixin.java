package io.github.stannummc.stannum.mixin.revelationfix;

import io.github.stannummc.stannum.compat.goety.addons.RevelationFixCompat;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.monster.Spider;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Short-circuits {@code RevelationFix}'s 3 {@code LivingHurtByTargetGoalEvent.CanUse} allocations
 * and bus posts in {@link HurtByTargetGoal#m_8036_()} when no external listener is registered
 * (only {@code Spider} mobs in {@code canUse$tail} are ever acted upon by {@code RevelationFix}).
 */
@Mixin(value = HurtByTargetGoal.class, priority = 2000, remap = false)
public abstract class RevelationFixHurtByTargetMixin extends TargetGoal {
    @Unique
    private static final String UPSTREAM_SELECTOR = "@stannum:merged(com.mega.revelationfix.mixin.HurtByTargetGoalMixin#";
    @Unique
    private static final String UPSTREAM_SIGNATURE = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V)";

    protected RevelationFixHurtByTargetMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @Dynamic("Merged onto HurtByTargetGoal by RevelationFix HurtByTargetGoalMixin")
    @Inject(
            method = UPSTREAM_SELECTOR + "canUse$head" + UPSTREAM_SIGNATURE,
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$skipUnusedHeadPhase(
            CallbackInfoReturnable<Boolean> outerCir, CallbackInfo ci) {
        if (RevelationFixCompat.getHurtByTargetListenerMode() != RevelationFixCompat.ListenerMode.EXTERNAL) {
            ci.cancel();
        }
    }

    @Dynamic("Merged onto HurtByTargetGoal by RevelationFix HurtByTargetGoalMixin")
    @Inject(
            method = UPSTREAM_SELECTOR + "canUse$beforeIgnore" + UPSTREAM_SIGNATURE,
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$skipUnusedBeforeIgnorePhase(
            CallbackInfoReturnable<Boolean> outerCir, CallbackInfo ci) {
        if (RevelationFixCompat.getHurtByTargetListenerMode() != RevelationFixCompat.ListenerMode.EXTERNAL) {
            ci.cancel();
        }
    }

    @Dynamic("Merged onto HurtByTargetGoal by RevelationFix HurtByTargetGoalMixin")
    @Inject(
            method = UPSTREAM_SELECTOR + "canUse$tail" + UPSTREAM_SIGNATURE,
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$skipNonSpiderTailPhase(
            CallbackInfoReturnable<Boolean> outerCir, CallbackInfo ci) {
        RevelationFixCompat.ListenerMode mode = RevelationFixCompat.getHurtByTargetListenerMode();
        if (mode == RevelationFixCompat.ListenerMode.NONE) {
            ci.cancel();
        } else if (mode == RevelationFixCompat.ListenerMode.BUILTIN_ONLY && !(this.f_26135_ instanceof Spider)) {
            ci.cancel();
        }
    }
}
