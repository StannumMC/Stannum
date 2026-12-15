package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.HierarchicalModelCacheCompat;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;

/**
 * Adds a lightweight per-root descendant lookup table slot directly onto {@link ModelPart},
 * coexisting cleanly with {@link ModelPartReusableStreamMixin} (disjoint fields and methods).
 */
@Mixin(value = ModelPart.class, remap = false)
public abstract class ModelPartDescendantCacheMixin implements HierarchicalModelCacheCompat.DescendantCacheHolder {
    @Shadow @Final private Map<String, ModelPart> f_104213_;

    @Unique
    private volatile HierarchicalModelCacheCompat.DescendantIndex stannum$descendantIndex;

    @Override
    public Map<String, ModelPart> stannum$childrenMap() {
        return this.f_104213_;
    }

    @Override
    public HierarchicalModelCacheCompat.DescendantIndex stannum$getDescendantIndex() {
        return this.stannum$descendantIndex;
    }

    @Override
    public void stannum$setDescendantIndex(HierarchicalModelCacheCompat.DescendantIndex index) {
        this.stannum$descendantIndex = index;
    }
}
