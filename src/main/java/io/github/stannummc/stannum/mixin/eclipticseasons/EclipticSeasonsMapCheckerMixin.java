package io.github.stannummc.stannum.mixin.eclipticseasons;

import com.teamtea.eclipticseasons.common.core.map.MapChecker;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Mixin(value = MapChecker.class, remap = false)
abstract class EclipticSeasonsMapCheckerMixin {
    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void stannum$useConcurrentBlockTypeCache(CallbackInfo callback) {
        Map<BlockState, Integer> existing = MapChecker.blockTypeCache;
        ConcurrentHashMap<BlockState, Integer> concurrent = new ConcurrentHashMap<>(512);
        if (existing != null && !existing.isEmpty()) {
            concurrent.putAll(existing);
        }
        MapChecker.blockTypeCache = concurrent;
    }
}
