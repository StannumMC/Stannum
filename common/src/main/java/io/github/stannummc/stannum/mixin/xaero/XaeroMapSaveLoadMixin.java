package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroCacheSetAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.WorldMap;
import xaero.map.region.LeveledRegion;
import xaero.map.world.MapDimension;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Set;

@Pseudo
@Mixin(targets = "xaero.map.file.MapSaveLoad", remap = false)
abstract class XaeroMapSaveLoadMixin {
    @Unique private static final boolean STANNUM_FAST_CACHE_QUEUE =
            Boolean.parseBoolean(System.getProperty("stannum.xaeroFastCacheQueue", "true"));
    @Unique private static final MethodHandle STANNUM_NEW_DEBUG_GETTER = stannum$findNewDebugGetter();
    @Unique private static final MethodHandle STANNUM_LEGACY_SETTINGS_GETTER = stannum$findLegacySettingsGetter();
    @Unique private static final MethodHandle STANNUM_LEGACY_DEBUG_GETTER = stannum$findLegacyDebugGetter();

    @Unique
    private static MethodHandle stannum$findNewDebugGetter() {
        try {
            Class<?> cls = Class.forName("xaero.map.config.util.WorldMapClientConfigUtils",
                    false, XaeroMapSaveLoadMixin.class.getClassLoader());
            return MethodHandles.publicLookup().findStatic(cls, "getDebug", MethodType.methodType(boolean.class));
        } catch (Throwable absent) {
            return null;
        }
    }

    @Unique
    private static MethodHandle stannum$findLegacySettingsGetter() {
        try {
            var field = WorldMap.class.getField("settings");
            return MethodHandles.publicLookup().unreflectGetter(field);
        } catch (Throwable absent) {
            return null;
        }
    }

    @Unique
    private static MethodHandle stannum$findLegacyDebugGetter() {
        try {
            Class<?> cls = Class.forName("xaero.map.settings.ModSettings",
                    false, XaeroMapSaveLoadMixin.class.getClassLoader());
            var field = cls.getField("debug");
            return MethodHandles.publicLookup().unreflectGetter(field);
        } catch (Throwable absent) {
            return null;
        }
    }

    @Unique
    private static boolean stannum$isDebugEnabled() {
        try {
            if (STANNUM_NEW_DEBUG_GETTER != null) {
                return (boolean) STANNUM_NEW_DEBUG_GETTER.invokeExact();
            }
            if (STANNUM_LEGACY_SETTINGS_GETTER != null && STANNUM_LEGACY_DEBUG_GETTER != null) {
                Object settings = STANNUM_LEGACY_SETTINGS_GETTER.invoke();
                return settings != null && (boolean) STANNUM_LEGACY_DEBUG_GETTER.invoke(settings);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @Unique
    private static Set<Object> stannum$syncSet(MapDimension dim, ArrayList<LeveledRegion<?>> list) {
        if (!((Object) dim instanceof XaeroCacheSetAccess access)) {
            return null;
        }
        Set<Object> set = access.stannum$regionsToCacheSet();
        if (list.isEmpty()) {
            if (!set.isEmpty()) {
                set.clear();
            }
        } else if (set.size() != list.size()) {
            set.clear();
            for (int i = 0, n = list.size(); i < n; i++) {
                set.add(list.get(i));
            }
        }
        return set;
    }

    @Inject(method = "toCacheContains(Lxaero/map/region/LeveledRegion;)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$toCacheContainsFast(LeveledRegion<?> region, CallbackInfoReturnable<Boolean> callback) {
        if (!STANNUM_FAST_CACHE_QUEUE) {
            return;
        }
        MapDimension dim = region.getDim();
        ArrayList<LeveledRegion<?>> list = dim.regionsToCache;
        if ((Object) dim instanceof XaeroCacheSetAccess access) {
            Set<Object> fastSet = access.stannum$regionsToCacheSet();
            if (fastSet.size() == list.size()) {
                callback.setReturnValue(fastSet.contains(region));
                return;
            }
        }
        synchronized (list) {
            Set<Object> set = stannum$syncSet(dim, list);
            callback.setReturnValue(set != null ? set.contains(region) : list.contains(region));
        }
    }

    @Inject(method = "requestCache(Lxaero/map/region/LeveledRegion;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$requestCacheFast(LeveledRegion<?> region, CallbackInfo callback) {
        if (!STANNUM_FAST_CACHE_QUEUE) {
            return;
        }
        MapDimension dim = region.getDim();
        ArrayList<LeveledRegion<?>> list = dim.regionsToCache;
        if ((Object) dim instanceof XaeroCacheSetAccess access) {
            Set<Object> fastSet = access.stannum$regionsToCacheSet();
            if (fastSet.contains(region) && fastSet.size() == list.size()) {
                callback.cancel();
                return;
            }
        }
        boolean added;
        synchronized (list) {
            Set<Object> set = stannum$syncSet(dim, list);
            if (set != null) {
                added = set.add(region);
                if (added) {
                    list.add(region);
                }
            } else {
                added = !list.contains(region);
                if (added) {
                    list.add(region);
                }
            }
        }
        if (added && stannum$isDebugEnabled()) {
            WorldMap.LOGGER.info("Requesting cache! " + region);
        }
        callback.cancel();
    }

    @Inject(method = "removeToCache(Lxaero/map/world/MapDimension;I)Lxaero/map/region/LeveledRegion;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$removeToCacheAt(MapDimension mapDim, int index,
                                         CallbackInfoReturnable<LeveledRegion<?>> callback) {
        if (!STANNUM_FAST_CACHE_QUEUE) {
            return;
        }
        ArrayList<LeveledRegion<?>> list = mapDim.regionsToCache;
        synchronized (list) {
            Set<Object> set = stannum$syncSet(mapDim, list);
            LeveledRegion<?> removed = list.remove(index);
            if (set != null) {
                set.remove(removed);
            }
            callback.setReturnValue(removed);
        }
    }

    @Inject(method = "removeToCache(Lxaero/map/region/LeveledRegion;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$removeToCacheRegion(LeveledRegion<?> region, CallbackInfo callback) {
        if (!STANNUM_FAST_CACHE_QUEUE) {
            return;
        }
        MapDimension dim = region.getDim();
        ArrayList<LeveledRegion<?>> list = dim.regionsToCache;
        synchronized (list) {
            Set<Object> set = stannum$syncSet(dim, list);
            if (set != null) {
                if (set.remove(region)) {
                    list.remove(region);
                }
            } else {
                list.remove(region);
            }
        }
        callback.cancel();
    }
}
