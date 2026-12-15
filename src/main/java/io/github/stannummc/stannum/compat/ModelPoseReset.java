package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import net.minecraft.client.model.geom.ModelPart;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** An opt-in accessor installed only when ModelPart still uses the vanilla traversal. */
public interface ModelPoseReset {
    Map<String, ModelPart> stannum$getResetChildren();

    Consumer<ModelPart> RESET_POSE = ModelPart::m_233569_;
    Consumer<ModelPart> RESET_DESCENDANT = ModelPoseReset::resetDescendant;

    static void reset(ModelPart part) {
        if (!resetPlainPart(part)) {
            part.m_171331_().forEach(RESET_POSE);
        }
    }

    static void forEachPart(ModelPart part, Consumer<ModelPart> action) {
        if (!visitPlainPart(part, action)) {
            part.m_171331_().forEach(action);
        }
    }

    private static void resetDescendant(ModelPart part) {
        if (!resetPlainPart(part)) {
            visitOriginalDescendant(part, RESET_POSE);
        }
    }

    private static void visitOriginalDescendant(ModelPart part, Consumer<ModelPart> action) {
        // Match Stream.flatMap for an overriding child, including sequential traversal and close.
        try (var parts = part.m_171331_()) {
            if (parts != null) {
                parts.sequential().forEach(action);
            }
        }
    }

    private static boolean resetPlainPart(ModelPart part) {
        Map<String, ModelPart> children = plainChildren(part);
        if (children == null) {
            return false;
        }
        part.m_233569_();
        if (!children.isEmpty()) {
            children.values().forEach(RESET_DESCENDANT);
        }
        return true;
    }

    private static boolean visitPlainPart(ModelPart part, Consumer<ModelPart> action) {
        Map<String, ModelPart> children = plainChildren(part);
        if (children == null) {
            return false;
        }
        action.accept(part);
        if (!children.isEmpty()) {
            for (ModelPart child : children.values()) {
                if (!visitPlainPart(child, action)) {
                    visitOriginalDescendant(child, action);
                }
            }
        }
        return true;
    }

    private static Map<String, ModelPart> plainChildren(ModelPart part) {
        if (part.getClass() != ModelPart.class || !((Object) part instanceof ModelPoseReset access)) {
            return null;
        }
        Map<String, ModelPart> children = access.stannum$getResetChildren();
        if (children == null) {
            return null;
        }
        Class<?> mapType = children.getClass();
        return mapType == Object2ObjectArrayMap.class || mapType == HashMap.class || mapType == LinkedHashMap.class
                ? children : null;
    }
}
