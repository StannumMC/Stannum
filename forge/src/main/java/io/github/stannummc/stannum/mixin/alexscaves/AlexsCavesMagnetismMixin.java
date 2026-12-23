package io.github.stannummc.stannum.mixin.alexscaves;

import com.github.alexmodguy.alexscaves.server.entity.util.MagnetUtil;
import io.github.stannummc.stannum.compat.alexscaves.AlexsCavesMagnetCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;
import java.util.stream.Stream;

/** Accelerates equipment checks and bounds the upstream POI search without replacing magnetic physics. */
@Mixin(value = MagnetUtil.class, remap = false)
public abstract class AlexsCavesMagnetismMixin {

    @Inject(
            method = "isPulledByMagnets(Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastIsPulledByMagnets(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!AlexsCavesMagnetCompat.FAST_MAGNETISM_ENABLED || entity == null) {
            return;
        }
        cir.setReturnValue(AlexsCavesMagnetCompat.isPulledByMagnets(entity));
    }

    @Inject(
            method = "attachesToMagnets(Lnet/minecraft/world/entity/Entity;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private static void stannum$fastAttachesToMagnets(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!AlexsCavesMagnetCompat.FAST_MAGNETISM_ENABLED || entity == null) {
            return;
        }
        cir.setReturnValue(AlexsCavesMagnetCompat.attachesToMagnets(entity));
    }

    @Redirect(
            method = {
                    "getNearbyAttractingMagnets(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;I)Ljava/util/stream/Stream;",
                    "getNearbyRepellingMagnets(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;I)Ljava/util/stream/Stream;"
            },
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/village/poi/PoiManager;"
                    + "m_27138_(Ljava/util/function/Predicate;Ljava/util/function/Predicate;"
                    + "Lnet/minecraft/core/BlockPos;ILnet/minecraft/world/entity/ai/village/poi/PoiManager$Occupancy;)"
                    + "Ljava/util/stream/Stream;"),
            require = 0
    )
    private static Stream<BlockPos> stannum$findNearbyMagnets(
            PoiManager manager, Predicate<Holder<PoiType>> type, Predicate<BlockPos> position, BlockPos origin,
            int range, PoiManager.Occupancy occupancy, BlockPos source, ServerLevel level, int sourceRange) {
        return AlexsCavesMagnetCompat.findNearbyMagnets(manager, type, position, origin, range, occupancy, level);
    }
}
