package io.github.stannummc.stannum.compat;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;

import java.util.Optional;

/** Traverse the current children in stream order, including when a model is modified in place. */
public final class HierarchicalModelCacheCompat {
    private HierarchicalModelCacheCompat() {}

    public static Optional<ModelPart> getAnyDescendantWithName(HierarchicalModel<?> model, String name) {
        if (name.equals("root")) return Optional.of(model.root());
        ModelPart root = model.root();
        ModelPart parent = findParent(root, name, 0);
        return parent == null ? Optional.empty() : Optional.ofNullable(parent.getChild(name));
    }

    private static ModelPart findParent(ModelPart part, String name, int depth) {
        if (part.getClass() != ModelPart.class || !((Object) part instanceof ModelPoseReset access) || depth >= 64) {
            return part.getAllParts().filter(child -> child.hasChild(name)).findFirst().orElse(null);
        }
        if (part.hasChild(name)) return part;
        var children = access.stannum$getResetChildren();
        if (children.isEmpty()) return null;
        for (ModelPart child : children.values()) {
            ModelPart found = findParent(child, name, depth + 1);
            if (found != null) return found;
        }
        return null;
    }
}
