package io.github.stannummc.stannum.mixin.eclipticseasons;

import com.teamtea.eclipticseasons.client.core.ExtraModelManager;
import io.github.stannummc.stannum.compat.eclipticseasons.EclipticSeasonsCompat;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Pseudo
@Mixin(value = ExtraModelManager.class, remap = false)
abstract class EclipticSeasonsExtraModelMixin {
    @Shadow(remap = false)
    @Mutable
    public static Map<BlockState, BakedModel> snowyModelsCache;

    @Shadow(remap = false)
    @Mutable
    public static Map<BlockState, BakedModel> snowyModelsCache2;

    @Inject(method = "<clinit>", at = @At("RETURN"), remap = false)
    private static void stannum$useConcurrentSnowyModelCaches(CallbackInfo callback) {
        Map<BlockState, BakedModel> existing1 = snowyModelsCache;
        ConcurrentHashMap<BlockState, BakedModel> concurrent1 = new ConcurrentHashMap<>(256);
        if (existing1 != null && !existing1.isEmpty()) {
            concurrent1.putAll(existing1);
        }
        snowyModelsCache = concurrent1;

        Map<BlockState, BakedModel> existing2 = snowyModelsCache2;
        ConcurrentHashMap<BlockState, BakedModel> concurrent2 = new ConcurrentHashMap<>(256);
        if (existing2 != null && !existing2.isEmpty()) {
            concurrent2.putAll(existing2);
        }
        snowyModelsCache2 = concurrent2;
    }

    @Inject(method = "shouldRenderedWithSnowInside("
            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
            + "Lnet/minecraft/client/resources/model/BakedModel;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$fastSkipSnowInside(BlockAndTintGetter blockAndTintGetter, BlockPos pos,
                                                   BlockState state, BlockPos.MutableBlockPos mutablePos,
                                                   CallbackInfoReturnable<BakedModel> callback) {
        if (EclipticSeasonsCompat.isReady() && !EclipticSeasonsCompat.isSnowyWinter()) {
            callback.setReturnValue(null);
        }
    }

    @Inject(method = "shouldBlockAsSnowyState("
            + "Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/BlockAndTintGetter;"
            + "Lnet/minecraft/core/BlockPos$MutableBlockPos;)"
            + "Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$fastSkipSnowyState(BlockState state, BlockAndTintGetter blockAndTintGetter,
                                                   BlockPos.MutableBlockPos mutablePos,
                                                   CallbackInfoReturnable<BlockState> callback) {
        if (EclipticSeasonsCompat.isReady() && !EclipticSeasonsCompat.isSnowyWinter()) {
            callback.setReturnValue(state);
        }
    }
}
