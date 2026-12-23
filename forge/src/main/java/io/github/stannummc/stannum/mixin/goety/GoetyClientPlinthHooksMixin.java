package io.github.stannummc.stannum.mixin.goety;

import io.github.stannummc.stannum.compat.goety.render.GoetyEntityRenderTracker;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.Polarice3.Goety.common.blocks.entities.PlinthHooks", remap = false)
public abstract class GoetyClientPlinthHooksMixin {
    private static final String STANNUM$TAG_PLINTH = "Plinth";
    private static final String STANNUM$TAG_FROZEN = "PlinthFrozen";

    @Inject(
            method = "isResting(Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$peekBeforeIsResting(
            Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!GoetyEntityRenderTracker.canPeekPersistentData()) {
            return;
        }
        if (!(entity instanceof Mob)) {
            cir.setReturnValue(Boolean.FALSE);
            return;
        }
        CompoundTag raw = GoetyEntityRenderTracker.peekPersistentData(entity);
        if (raw == null || !raw.m_128441_(STANNUM$TAG_PLINTH)) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }

    @Inject(
            method = "thawClient(Lnet/minecraft/world/entity/Mob;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$peekBeforeThawClient(Mob mob, CallbackInfo ci) {
        if (!GoetyEntityRenderTracker.canPeekPersistentData()) {
            return;
        }
        CompoundTag raw = GoetyEntityRenderTracker.peekPersistentData(mob);
        if (raw == null || !raw.m_128471_(STANNUM$TAG_FROZEN)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "getPlinth(Lnet/minecraft/world/entity/Mob;)Lnet/minecraft/core/GlobalPos;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$peekBeforeGetPlinth(
            Mob mob, CallbackInfoReturnable<GlobalPos> cir) {
        if (!GoetyEntityRenderTracker.canPeekPersistentData()) {
            return;
        }
        CompoundTag raw = GoetyEntityRenderTracker.peekPersistentData(mob);
        if (raw == null || !raw.m_128441_(STANNUM$TAG_PLINTH)) {
            cir.setReturnValue(null);
        }
    }

    @Inject(
            method = "clearPlinth(Lnet/minecraft/world/entity/Mob;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$peekBeforeClearPlinth(Mob mob, CallbackInfo ci) {
        if (!GoetyEntityRenderTracker.canPeekPersistentData()) {
            return;
        }
        CompoundTag raw = GoetyEntityRenderTracker.peekPersistentData(mob);
        if (raw == null || !raw.m_128441_(STANNUM$TAG_PLINTH)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "recentlyWoke(Lnet/minecraft/world/entity/Mob;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$peekBeforeRecentlyWoke(
            Mob mob, CallbackInfoReturnable<Boolean> cir) {
        if (!GoetyEntityRenderTracker.canPeekPersistentData()) {
            return;
        }
        CompoundTag raw = GoetyEntityRenderTracker.peekPersistentData(mob);
        if (raw == null || !raw.m_128441_(STANNUM$TAG_PLINTH)) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
