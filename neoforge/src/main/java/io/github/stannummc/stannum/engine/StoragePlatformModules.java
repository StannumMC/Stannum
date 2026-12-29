package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StoragePlatformModules {
    private StoragePlatformModules() {}

    static final String FILTER = StorageFilterPatch.NEO_FILTER;

    private static final String KEY = "net.blay09.mods.cookingforblockheads.crafting.CraftingOperation$IngredientTokenKey";
    private static final String KITCHEN = "net.blay09.mods.cookingforblockheads.kitchen.CombinedKitchenItemProvider";
    private static final String ASPECT = "org.cyclops.integrateddynamics.core.part.PartStateAspectVariablesHandler";

    static List<MixinModule> all() {
        return List.of(StorageApotheosisPatch.module(), StorageAttributePatch.module(true),
                StorageTimerPatches.module(), StorageCellPatches.module(),
                StoragePotColor.module(), StorageEnergyPatch.module(),
                StorageAugmentSlot.module(), StorageResourcePatch.module(), StorageRestrictionPatch.module(),
                MixinModule.forMod("cookingforblockheads", "cookingforblockheads",
                        "Cooking for Blockheads", "cookingforblockheads")
                .anchors(KEY, KITCHEN)
                .optInServerPatch("EmptyTokenViewMixin", "stannum.emptyTokenView", p -> {
                    var view = p.findClass("com.google.common.collect.AbstractMapBasedMultimap$WrappedCollection");
                    return original(method(view, "refreshIfEmpty", "()V"), "baf2db705a876bbb7ff17754")
                            && original(method(view, "spliterator", "()Ljava/util/Spliterator;"),
                                    "50b332ee523664c138fff78c") && TOKENS.matches(p, KITCHEN);
                }, n -> TOKENS.edit(n, true))
                .serverPatch("IngredientTokenHashMixin", "stannum.ingredientTokenHash",
                        p -> HASH.matches(p, KEY), n -> HASH.edit(n, true))
                .build(),
                MixinModule.forMod("industrialforegoing_transport", "industrialforegoing",
                                "Industrial Foregoing Transporter", "industrialforegoing")
                        .anchors(StorageAugmentPatches.TRANSPORTER)
                        .serverPatch("TransporterAugmentsMixin", "stannum.transporterAugments",
                                p -> p.hasClass(StorageAugmentPatches.MACHINE)
                                        && StorageAugmentPatches.AUGMENTS.matches(p, StorageAugmentPatches.TRANSPORTER),
                                n -> StorageAugmentPatches.AUGMENTS.edit(n, true))
                        .build(),
                MixinModule.forMod("integrateddynamics_aspects", "integrateddynamics",
                                "Integrated Dynamics Aspects", "integrateddynamics")
                        .anchors(ASPECT)
                        .serverPatch("AspectSnapshotMixin", "stannum.aspectSnapshot",
                                p -> ASPECTS.matches(p, ASPECT), n -> ASPECTS.edit(n, true))
                        .build());
    }

    private static final Edit ASPECTS = (target, apply) -> {
        String api = "Lorg/cyclops/integrateddynamics/api/";
        return original(method(target, "<init>", "()V"), "59086507bb6e4bb784709cb7")
                && StorageNetworkPatches.snapshot(method(target, "updateAspectVariables",
                        "(" + api + "part/IPartType;" + api + "part/IPartState;" + api + "network/INetwork;"
                                + api + "network/IPartNetwork;" + api + "part/PartTarget;)V"),
                        apply, "a48e64b12ee4ec517883a7da");
    };

    static final Edit TOKENS = (target, apply) -> {
        var filter = method(target, "getFilteredIngredientTokens", "(Ljava/util/Collection;I)Ljava/util/Collection;");
        if (!original(filter, "acc632eeb6e7d86c9dec243a")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(filter).code();
            for (int i : new int[]{1, 4, 6}) filter.instructions.remove(code[i]);
            filter.instructions.set(code[7], new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/storage/IngredientTokens", "filtered",
                    "(Ljava/util/Collection;Ljava/util/function/Predicate;Ljava/util/function/Function;)Ljava/util/Collection;", false));
            filter.maxStack = Math.max(filter.maxStack, 3);
        }
        return true;
    };

    private static final Edit HASH = (target, apply) -> {
        var hash = method(target, "hashCode", "()I");
        if ((target.access & ACC_RECORD) == 0 || !original(hash, "cf4a94b39796442e8297cbc5")) return false;
        if (apply) {
            // Objects.hash(providerIndex, stackingIds), preserving int overflow and mutable IDs.
            var code = BytecodeInstructions.of(hash).code();
            var arithmetic = new InsnList();
            arithmetic.add(new IntInsnNode(BIPUSH, 31));
            arithmetic.add(code[4].clone(null));
            arithmetic.add(code[5].clone(null));
            arithmetic.add(new InsnNode(IADD));
            arithmetic.add(new IntInsnNode(BIPUSH, 31));
            arithmetic.add(new InsnNode(IMUL));
            arithmetic.add(code[10].clone(null));
            arithmetic.add(code[11].clone(null));
            arithmetic.add(new MethodInsnNode(INVOKESTATIC, "java/util/Objects", "hashCode", "(Ljava/lang/Object;)I", false));
            arithmetic.add(new InsnNode(IADD));
            hash.instructions.insertBefore(code[0], arithmetic);
            for (int i = 0; i < 14; i++) hash.instructions.remove(code[i]);
        }
        return true;
    };
}
