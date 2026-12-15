package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.tools.SeekTool;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

@Pseudo
@Mixin(value = SeekTool.class, remap = false)
public abstract class SuperbWarfareSeekToolMixin {
    @Shadow(remap = false)
    @Final
    @Mutable
    public static Predicate<Entity> NOT_IN_SMOKE;

    @Shadow(remap = false)
    @Final
    @Mutable
    public static BiPredicate<Entity, Double> NOT_IN_SMOKE_WITH_RANGE;

    @Inject(method = "<clinit>", at = @At("RETURN"), remap = false)
    private static void stannum$replaceSmokePredicates(CallbackInfo ci) {
        NOT_IN_SMOKE = SuperbWarfareCompat.FAST_NOT_IN_SMOKE;
        NOT_IN_SMOKE_WITH_RANGE = SuperbWarfareCompat.FAST_NOT_IN_SMOKE_RANGE;
    }
}
