package io.github.stannummc.stannum.compat;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Zero-allocation O(1) descendant lookup cache for {@link HierarchicalModel#m_233393_(String)}
 * ({@code getAnyDescendantWithName}), eliminating the {@code 314–421 MiB/s} recursive
 * {@code ModelPart.getAllParts()} {@code Stream.concat}/{@code flatMap}/{@code SpinedBuffer}
 * allocation storm during animated mob rendering.
 *
 * <p>Preserves 100% exact pre-order DFS tie-breaking semantics of
 * {@code root.getAllParts().filter(p -> p.hasChild(name)).findFirst().map(p -> p.getChild(name))}
 * and caches hits, misses ({@link Optional#empty()}), and {@code "root"} with zero allocations.
 *
 * <p>Controlled by {@code -Dstannum.hierarchicalModelCache=false}.
 */
public final class HierarchicalModelCacheCompat {
    public static final String PROPERTY = "stannum.hierarchicalModelCache";
    public static final boolean ENABLED = Boolean.parseBoolean(System.getProperty(PROPERTY, "true"));

    /** Implemented directly on {@link ModelPart} via {@code ModelPartDescendantCacheMixin}. */
    public interface DescendantCacheHolder {
        Map<String, ModelPart> stannum$childrenMap();

        DescendantIndex stannum$getDescendantIndex();

        void stannum$setDescendantIndex(DescendantIndex index);
    }

    /** Immutable per-root lookup table (GC'd automatically alongside its owning {@link ModelPart}). */
    public static final class DescendantIndex {
        final int rootChildCount;
        final Optional<ModelPart> rootOptional;
        final HashMap<String, Optional<ModelPart>> byName;

        DescendantIndex(int rootChildCount, ModelPart root, HashMap<String, Optional<ModelPart>> byName) {
            this.rootChildCount = rootChildCount;
            this.rootOptional = Optional.of(root);
            this.byName = byName;
        }
    }

    private HierarchicalModelCacheCompat() {}

    /**
     * Exact drop-in replacement for {@link HierarchicalModel#m_233393_(String)}.
     */
    public static Optional<ModelPart> getAnyDescendantWithName(HierarchicalModel<?> model, String name) {
        // Evaluate name.equals("root") BEFORE model.root() to preserve exact vanilla NPE/evaluation order.
        boolean isRoot = name.equals("root");
        ModelPart root = model.m_142109_();
        if (root == null) {
            return isRoot ? Optional.of(null) : root.m_171331_().findFirst(); // throws NPE identically to vanilla
        }
        if ((Object) root instanceof DescendantCacheHolder holder) {
            DescendantIndex index = getOrBuildIndex(root, holder);
            if (isRoot) {
                return index.rootOptional;
            }
            return index.byName.getOrDefault(name, Optional.empty());
        }
        // Fallback when ModelPartDescendantCacheMixin is not applied.
        if (isRoot) {
            return Optional.of(root);
        }
        return root.m_171331_()
                .filter(part -> part.m_233562_(name))
                .findFirst()
                .map(part -> part.m_171324_(name));
    }

    /**
     * Direct helper operating on a {@link ModelPart} root (also used by offline regression tests).
     */
    public static Optional<ModelPart> lookupFromRoot(ModelPart root, String name) {
        boolean isRoot = name.equals("root");
        if (root == null) {
            return Optional.of(null);
        }
        if ((Object) root instanceof DescendantCacheHolder holder) {
            DescendantIndex index = getOrBuildIndex(root, holder);
            return isRoot ? index.rootOptional : index.byName.getOrDefault(name, Optional.empty());
        }
        if (isRoot) {
            return Optional.of(root);
        }
        return root.m_171331_()
                .filter(part -> part.m_233562_(name))
                .findFirst()
                .map(part -> part.m_171324_(name));
    }

    private static DescendantIndex getOrBuildIndex(ModelPart root, DescendantCacheHolder holder) {
        Map<String, ModelPart> rootChildren = holder.stannum$childrenMap();
        int childCount = rootChildren != null ? rootChildren.size() : 0;
        DescendantIndex existing = holder.stannum$getDescendantIndex();
        if (existing != null && existing.rootChildCount == childCount) {
            return existing;
        }
        DescendantIndex built = buildIndex(root, childCount);
        holder.stannum$setDescendantIndex(built);
        return built;
    }

    /**
     * Non-recursive pre-order DFS matching {@code ModelPart.m_171331_()} ({@code getAllParts()})
     * traversal order 100% identically, so duplicate child names resolve to the exact same first match.
     */
    private static DescendantIndex buildIndex(ModelPart root, int rootChildCount) {
        HashMap<String, Optional<ModelPart>> byName = new HashMap<>(32);
        Set<ModelPart> visited = Collections.newSetFromMap(new IdentityHashMap<>(32));
        ArrayDeque<ModelPart> stack = new ArrayDeque<>(32);
        List<ModelPart> childScratch = new ArrayList<>(16);

        stack.push(root);
        while (!stack.isEmpty()) {
            ModelPart node = stack.pop();
            if (node == null || !visited.add(node)) {
                continue;
            }
            if (!((Object) node instanceof DescendantCacheHolder nodeHolder)) {
                continue;
            }
            Map<String, ModelPart> children = nodeHolder.stannum$childrenMap();
            if (children == null || children.isEmpty()) {
                continue;
            }
            childScratch.clear();
            for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
                String key = entry.getKey();
                ModelPart value = entry.getValue();
                if (key != null && value != null) {
                    byName.putIfAbsent(key, Optional.of(value));
                }
                if (value != null) {
                    childScratch.add(value);
                }
            }
            // Push children in reverse order so the stack pops them in exact forward iteration order (pre-order DFS).
            for (int i = childScratch.size() - 1; i >= 0; i--) {
                stack.push(childScratch.get(i));
            }
        }
        return new DescendantIndex(rootChildCount, root, byName);
    }
}
