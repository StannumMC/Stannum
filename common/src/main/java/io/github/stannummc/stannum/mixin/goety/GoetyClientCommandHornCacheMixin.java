package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.items.magic.CommandHorn;
import io.github.stannummc.stannum.compat.goety.render.GoetyRenderFrameCache;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(value = CommandHorn.class, remap = false)
public abstract class GoetyClientCommandHornCacheMixin {
    @Inject(
            method = "getEntities(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;)Ljava/util/List;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$cacheCommandHornEntitiesDuringRenderPass(
            Level level, Player player, CallbackInfoReturnable<List<LivingEntity>> cir) {
        if (GoetyRenderFrameCache.isComputingHorn()
                || !GoetyRenderFrameCache.canUseRenderFrameCacheFor(player)) {
            return;
        }
        cir.setReturnValue(
                GoetyRenderFrameCache.getCommandHornEntitiesCached(level, player, CommandHorn::getEntities));
    }
}
