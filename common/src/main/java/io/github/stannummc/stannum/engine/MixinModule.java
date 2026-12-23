package io.github.stannummc.stannum.engine;

import java.util.ArrayList;
import java.util.List;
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
            Predicate<BytecodeProbe> compatibilityCheck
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
            units.add(new Unit(List.of(qualify(simpleMixinName)), unitPropertyKeys, null, false, check));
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
            units.add(new Unit(qualified, unitPropertyKeys, optInProperty, dedicatedServer, check));
            return this;
        }

        public MixinModule build() {
            return new MixinModule(id, subpackage, displayName, modIds, anchorClasses, propertyKeys, units);
        }
    }
}
