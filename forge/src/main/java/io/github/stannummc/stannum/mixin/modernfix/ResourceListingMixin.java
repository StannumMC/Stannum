package io.github.stannummc.stannum.mixin.modernfix;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import org.embeddedt.modernfix.resources.CachedResourcePath;
import org.embeddedt.modernfix.resources.PackResourcesCacheEngine;
import org.embeddedt.modernfix.util.PackTypeHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

@Pseudo
@Mixin(value = PackResourcesCacheEngine.class, remap = false)
abstract class ResourceListingMixin {
    @Shadow @Final private EnumMap<PackType, Map<String, List<CachedResourcePath>>> resourceListings;
    @Shadow private void awaitLoad() { throw new AssertionError(); }

    @Inject(method = "getResources", at = @At("HEAD"), cancellable = true)
    private void stannum$filterBeforeJoining(PackType type, String namespace, String path, int maxDepth,
                                             Predicate<ResourceLocation> filter,
                                             CallbackInfoReturnable<Collection<ResourceLocation>> result) {
        if (!PackTypeHelper.isVanillaPackType(type) || path == null || path.isEmpty()
                || path.charAt(0) == '/' || path.contains("//")) {
            return;
        }
        awaitLoad();
        List<CachedResourcePath> entries = resourceListings.get(type).get(namespace);
        if (entries == null || entries.isEmpty()) {
            result.setReturnValue(Collections.emptyList());
            return;
        }

        // The first two components are the pack type and the namespace.
        String[] prefix = path.split("/");
        List<ResourceLocation> matches = new ArrayList<>();
        for (CachedResourcePath entry : entries) {
            int depth = entry.getNameCount() - 2;
            if (depth > maxDepth || depth < prefix.length || !stannum$matchesPrefix(entry, prefix)) {
                continue;
            }
            ResourceLocation location = new ResourceLocation(namespace, entry.getFullPath(2));
            if (filter.test(location)) {
                matches.add(location);
            }
        }
        result.setReturnValue(matches);
    }

    @Unique
    private static boolean stannum$matchesPrefix(CachedResourcePath entry, String[] prefix) {
        for (int index = 0; index < prefix.length; index++) {
            if (!prefix[index].equals(entry.getNameAt(index + 2))) {
                return false;
            }
        }
        return true;
    }
}
