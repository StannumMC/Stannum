package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.compat.ModelPartFastStream;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.Set;
import java.util.stream.Stream;

@Mixin(value = ModelPart.class, remap = false)
public abstract class ModelPartReusableStreamMixin implements ModelPartFastStream {
    @Shadow @Final private Map<String, ModelPart> f_104213_;

    @Unique private ModelPart[] stannum$partsArray;
    @Unique private Stream<ModelPart> stannum$reusableStream;
    @Unique private int stannum$childrenStamp = -1;

    @Override
    public ModelPart[] stannum$getPartsArray() {
        Map<String, ModelPart> children = this.f_104213_;
        int size = children != null ? children.size() : 0;
        ModelPart[] current = this.stannum$partsArray;
        if (current != null && this.stannum$childrenStamp == size) {
            return current;
        }
        List<ModelPart> collected = new ArrayList<>(16);
        Set<ModelPart> visited = Collections.newSetFromMap(new IdentityHashMap<>(16));
        stannum$collectParts((ModelPart) (Object) this, collected, visited);
        ModelPart[] built = collected.toArray(ModelPart[]::new);
        this.stannum$partsArray = built;
        this.stannum$reusableStream = new ArrayBackedReusableStream(built);
        this.stannum$childrenStamp = size;
        return built;
    }

    @Override
    public Stream<ModelPart> stannum$getReusableStream() {
        stannum$getPartsArray();
        return this.stannum$reusableStream;
    }

    @Unique
    private static void stannum$collectParts(ModelPart node, List<ModelPart> out, Set<ModelPart> visited) {
        if (node == null || !visited.add(node)) {
            return;
        }
        out.add(node);
        if ((Object) node instanceof ModelPartReusableStreamMixin self && self.f_104213_ != null) {
            for (ModelPart child : self.f_104213_.values()) {
                stannum$collectParts(child, out, visited);
            }
        }
    }
}
