package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Per-mod optimization module and rule descriptors for {@link StannumMixinEngine}.
 *
 * Each {@link MixinModule} maps strictly to one target Mod (with its Forge {@code modId}s,
 * subpackage under {@code io.github.stannummc.stannum.mixin.<subpackage>}, and presence anchor classes)
 * so {@link ModDetector} can automatically detect whether the Mod is installed before evaluating
 * fine-grained bytecode compatibility rules.
 */
public final class MixinModule {
    public enum Status {
        ACTIVE,
        SKIPPED_MOD_ABSENT,
        SKIPPED_UPSTREAM_CHANGED,
        SKIPPED_DISABLED
    }

    public record Unit(
            List<String> mixinNames,
            List<String> propertyKeys,
            String optInProperty,
            boolean dedicatedServer,
            Predicate<BytecodeProbe> compatibilityCheck,
            Predicate<ClassNode> transformer
    ) {
        public Unit {
            mixinNames = List.copyOf(mixinNames);
            propertyKeys = propertyKeys == null ? List.of() : List.copyOf(propertyKeys);
            Objects.requireNonNull(compatibilityCheck, "compatibilityCheck");
        }

        public List<String> simpleMixinNames() {
            return mixinNames.stream()
                    .map(name -> {
                        int dot = name.lastIndexOf('.');
                        return dot >= 0 ? name.substring(dot + 1) : name;
                    })
                    .toList();
        }
    }

    @SafeVarargs
    static List<MixinModule> combine(List<MixinModule>... groups) {
        record Target(String subpackage, String mod) {}
        var modules = new LinkedHashMap<Target, MixinModule>();
        for (var group : groups) {
            for (var module : group) {
                String mod = module.modIds.isEmpty() ? module.id : module.modIds.get(0);
                modules.merge(new Target(module.subpackage, mod), module, MixinModule::extend);
            }
        }
        return List.copyOf(modules.values());
    }

    // Preserve the original mod detector and aliases. A narrower switch applies only to the added units.
    private MixinModule extend(MixinModule extra) {
        if (!modIds.containsAll(extra.modIds)) {
            throw new IllegalArgumentException("Different target mods in package " + subpackage);
        }
        var combined = new ArrayList<>(units);
        for (var unit : extra.units) {
            var keys = new ArrayList<>(unit.propertyKeys);
            for (String key : extra.propertyKeys) {
                if (!propertyKeys.contains(key) && !keys.contains(key)) keys.add(key);
            }
            combined.add(new Unit(unit.mixinNames, keys, unit.optInProperty, unit.dedicatedServer,
                    unit.compatibilityCheck, unit.transformer));
        }
        return new MixinModule(id, subpackage, displayName, modIds, anchorClasses, propertyKeys, combined);
    }

    // Keep each optional post-apply transformation with its selection rule.
    static Map<String, Predicate<ClassNode>> patches(List<MixinModule> modules) {
        var result = new HashMap<String, Predicate<ClassNode>>();
        for (var module : modules) {
            for (var unit : module.units) {
                if (unit.transformer() == null) continue;
                String name = "io.github.stannummc.stannum.mixin." + unit.mixinNames().get(0);
                if (result.putIfAbsent(name, unit.transformer()) != null) {
                    throw new IllegalStateException("Multiple transformers for " + name);
                }
            }
        }
        return Map.copyOf(result);
    }

    private final String id;
    private final String subpackage;
    private final String displayName;
    private final List<String> modIds;
    private final List<String> anchorClasses;
    private final List<String> propertyKeys;
    private final List<Unit> units;

    private MixinModule(
            String id,
            String subpackage,
            String displayName,
            List<String> modIds,
            List<String> anchorClasses,
            List<String> propertyKeys,
            List<Unit> units
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.subpackage = Objects.requireNonNull(subpackage, "subpackage");
        this.displayName = Objects.requireNonNull(displayName, "displayName");
        this.modIds = List.copyOf(modIds);
        this.anchorClasses = List.copyOf(anchorClasses);
        this.propertyKeys = List.copyOf(propertyKeys);
        this.units = List.copyOf(units);
    }

    public String id() {
        return id;
    }

    public String subpackage() {
        return subpackage;
    }

    public String displayName() {
        return displayName;
    }

    public List<String> modIds() {
        return modIds;
    }

    public List<String> anchorClasses() {
        return anchorClasses;
    }

    public List<String> propertyKeys() {
        return propertyKeys;
    }

    public List<Unit> units() {
        return units;
    }

    public static Builder forMod(String id, String subpackage, String displayName, String... modIds) {
        return new Builder(id, subpackage, displayName, List.of(modIds));
    }

    public static final class Builder {
        private final String id;
        private final String subpackage;
        private final String displayName;
        private final List<String> modIds;
        private final List<String> anchorClasses = new ArrayList<>();
        private final List<String> propertyKeys = new ArrayList<>();
        private final List<Unit> units = new ArrayList<>();

        private Builder(String id, String subpackage, String displayName, List<String> modIds) {
            this.id = id;
            this.subpackage = subpackage;
            this.displayName = displayName;
            this.modIds = modIds;
            this.propertyKeys.add("stannum.mod." + id);
            this.propertyKeys.add("stannum.module." + id);
            for (String modId : modIds) {
                String modProp = "stannum.mod." + modId;
                if (!this.propertyKeys.contains(modProp)) {
                    this.propertyKeys.add(modProp);
                }
            }
        }

        public Builder anchors(String... classes) {
            for (String cls : classes) {
                if (cls != null && !cls.isEmpty() && !anchorClasses.contains(cls)) {
                    anchorClasses.add(cls);
                }
            }
            return this;
        }

        public Builder aliasProperty(String key) {
            if (key != null && !key.isEmpty() && !propertyKeys.contains(key)) {
                propertyKeys.add(key);
            }
            return this;
        }

        private String qualify(String simpleOrQualified) {
            if (simpleOrQualified.indexOf('.') >= 0) {
                return simpleOrQualified;
            }
            return subpackage + "." + simpleOrQualified;
        }

        public Builder mixin(String simpleMixinName, Predicate<BytecodeProbe> check) {
            return mixin(simpleMixinName, List.of(), check);
        }

        public Builder mixin(String simpleMixinName, String propertyKey, Predicate<BytecodeProbe> check) {
            return mixin(simpleMixinName, propertyKey == null ? List.of() : List.of(propertyKey), check);
        }

        public Builder mixin(String simpleMixinName, List<String> unitPropertyKeys, Predicate<BytecodeProbe> check) {
            return addGroup(List.of(simpleMixinName), unitPropertyKeys, null, false, check);
        }

        public Builder patch(String name, String property, Predicate<BytecodeProbe> check,
                             Predicate<ClassNode> transformer) {
            return addPatch(name, property, null, false, check, transformer);
        }

        public Builder serverPatch(String name, String property, Predicate<BytecodeProbe> check,
                                   Predicate<ClassNode> transformer) {
            return addPatch(name, property, null, true, check, transformer);
        }

        public Builder optInPatch(String name, String property, Predicate<BytecodeProbe> check,
                                  Predicate<ClassNode> transformer) {
            return addPatch(name, property, property, false, check, transformer);
        }

        public Builder optInServerPatch(String name, String property, Predicate<BytecodeProbe> check,
                                        Predicate<ClassNode> transformer) {
            return addPatch(name, property, property, true, check, transformer);
        }

        private Builder addPatch(String name, String property, String optIn, boolean server, Predicate<BytecodeProbe> check,
                                 Predicate<ClassNode> transformer) {
            units.add(new Unit(List.of(qualify(name)), List.of(property), optIn, server, check,
                    Objects.requireNonNull(transformer)));
            return this;
        }

        public Builder group(List<String> simpleMixinNames, Predicate<BytecodeProbe> check) {
            return group(simpleMixinNames, List.of(), check);
        }

        public Builder group(List<String> simpleMixinNames, String propertyKey, Predicate<BytecodeProbe> check) {
            return group(simpleMixinNames, propertyKey == null ? List.of() : List.of(propertyKey), check);
        }

        public Builder group(List<String> simpleMixinNames, List<String> unitPropertyKeys,
                             Predicate<BytecodeProbe> check) {
            return optInGroup(simpleMixinNames, unitPropertyKeys, null, check);
        }

        public Builder optInGroup(List<String> simpleMixinNames, List<String> unitPropertyKeys,
                                  String optInProperty, Predicate<BytecodeProbe> check) {
            return addGroup(simpleMixinNames, unitPropertyKeys, optInProperty, false, check);
        }

        public Builder serverGroup(List<String> simpleMixinNames, String propertyKey, Predicate<BytecodeProbe> check) {
            return addGroup(simpleMixinNames, List.of(propertyKey), null, true, check);
        }

        private Builder addGroup(List<String> simpleMixinNames, List<String> unitPropertyKeys, String optInProperty,
                                 boolean dedicatedServer, Predicate<BytecodeProbe> check) {
            List<String> qualified = simpleMixinNames.stream().map(this::qualify).toList();
            units.add(new Unit(qualified, unitPropertyKeys, optInProperty, dedicatedServer, check, null));
            return this;
        }

        public MixinModule build() {
            return new MixinModule(id, subpackage, displayName, modIds, anchorClasses, propertyKeys, units);
        }
    }
}
