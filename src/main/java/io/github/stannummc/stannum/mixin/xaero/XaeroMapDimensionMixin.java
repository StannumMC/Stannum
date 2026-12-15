package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroCacheSetAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Pseudo
@Mixin(targets = "xaero.map.world.MapDimension", remap = false)
abstract class XaeroMapDimensionMixin implements XaeroCacheSetAccess {
    @Shadow(remap = false) @Final public ArrayList<?> regionsToCache;

    @Unique private volatile Set<Object> stannum$regionsToCacheSet;

    @Override
    public Set<Object> stannum$regionsToCacheSet() {
        Set<Object> set = stannum$regionsToCacheSet;
        if (set == null) {
            synchronized (this) {
                set = stannum$regionsToCacheSet;
                if (set == null) {
                    set = ConcurrentHashMap.newKeySet(256);
                    stannum$regionsToCacheSet = set;
                }
            }
        }
        return set;
    }

    @Inject(method = "clear()V", at = @At("HEAD"), require = 0)
    private void stannum$clearRegionsToCacheSet(CallbackInfo callback) {
        ArrayList<?> list = regionsToCache;
        if (list != null) {
            synchronized (list) {
                if (stannum$regionsToCacheSet != null) {
                    stannum$regionsToCacheSet.clear();
                }
            }
        } else if (stannum$regionsToCacheSet != null) {
            stannum$regionsToCacheSet.clear();
        }
    }
}
