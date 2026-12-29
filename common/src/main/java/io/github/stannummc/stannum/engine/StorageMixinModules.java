package io.github.stannummc.stannum.engine;

import java.util.List;

import static io.github.stannummc.stannum.engine.StorageDrawerPatches.*;
import static io.github.stannummc.stannum.engine.StorageDisplayPatch.*;
import static io.github.stannummc.stannum.engine.StorageNetworkPatches.*;
import static io.github.stannummc.stannum.engine.StorageMachinePatches.*;
import static io.github.stannummc.stannum.engine.StoragePositionPatches.*;
import static io.github.stannummc.stannum.engine.StorageTransportPatches.*;

/** Optional storage networks and machine integrations. */
final class StorageMixinModules {
    private StorageMixinModules() {}

    static List<MixinModule> all() {
        return MixinModule.combine(List.of(tomsStorage(), create(), pneumaticCraft(), functionalStorage(),
                occultism(), sophisticatedStorage(), integratedDynamics(), storageNetwork(), storageDrawers(),
                immersiveEngineering(), industrialForegoing(), productiveBees(), StorageSlotPatch.module(),
                StorageCablePatches.module(), ironFurnaces(), StorageColonyPatches.module(),
                StorageAgriculturePatches.module(), StorageCraftingPatch.module(), StorageBiomePatch.module(),
                StorageRoutePatch.module(), StorageIngredientPatches.module(false), StorageDummyPatch.module(),
                StorageTradePatches.module(), StorageComputerPatch.module(), StorageCompassPatch.module()),
                StoragePlatformModules.all(), StorageHivePatches.all(), StorageRecipePatches.all(),
                StorageTransferPatches.all());
    }

    private static MixinModule ironFurnaces() {
        return MixinModule.forMod("ironfurnaces_factory", "ironfurnaces", "Iron Furnaces Factory", "ironfurnaces")
                .anchors(FACTORY)
                .optInServerPatch("FactoryDirectionsMixin", "stannum.factoryDirections",
                        p -> DIRECTIONS.matches(p, FACTORY), n -> DIRECTIONS.edit(n, true))
                .serverPatch("FactorySlotCountsMixin", "stannum.factorySlotCounts",
                        p -> FACTORY_SLOTS.matches(p, FACTORY), n -> FACTORY_SLOTS.edit(n, true))
                .build();
    }

    private static MixinModule productiveBees() {
        return MixinModule.forMod("productivebees", "productivebees", "Productive Bees", "productivebees")
                .anchors(StorageBeePatches.CENTRIFUGE)
                .serverPatch("CentrifugeCaptureMixin", "stannum.centrifugeCapture",
                        p -> StorageBeePatches.CAPTURE.matches(p, StorageBeePatches.CENTRIFUGE),
                        n -> StorageBeePatches.CAPTURE.edit(n, true))
                .build();
    }

    private static MixinModule industrialForegoing() {
        return MixinModule.forMod("industrialforegoing", "industrialforegoing", "Industrial Foregoing", "industrialforegoing")
                .anchors(StorageAugmentPatches.CRUSHER)
                .serverPatch("MachineAugmentsMixin", "stannum.machineAugments",
                        StorageAugmentPatches::supported, n -> StorageAugmentPatches.AUGMENTS.edit(n, true))
                .serverPatch("CrusherCandidatesMixin", "stannum.crusherCandidates",
                        p -> p.hasClass(StorageAugmentPatches.MACHINE)
                                && StorageAugmentPatches.CRUSH.matches(p, StorageAugmentPatches.CRUSHER),
                        n -> StorageAugmentPatches.CRUSH.edit(n, true))
                .build();
    }

    private static MixinModule immersiveEngineering() {
        return MixinModule.forMod("immersiveengineering", "immersiveengineering", "Immersive Engineering",
                        "immersiveengineering")
                .anchors(WIRE, PIPE)
                .serverPatch("WireOutputsMixin", "stannum.wireOutputs",
                        p -> OUTPUTS.matches(p, WIRE), n -> OUTPUTS.edit(n, true))
                .serverPatch("WireOverloadMixin", "stannum.wireOverload",
                        p -> p.hasMethod("it.unimi.dsi.fastutil.objects.Object2DoubleMaps", "fastIterator",
                                "(Lit/unimi/dsi/fastutil/objects/Object2DoubleMap;)Lit/unimi/dsi/fastutil/objects/ObjectIterator;")
                                && OVERLOAD.matches(p, WIRE), n -> OVERLOAD.edit(n, true))
                .serverPatch("PipeTraversalMixin", "stannum.pipeTraversal",
                        StoragePositionPatches::canTraverse, n -> TRAVERSE.edit(n, true))
                .serverPatch("FermenterSlotsMixin", "stannum.fermenterSlots",
                        p -> FERMENT.matches(p, FERMENTER), n -> FERMENT.edit(n, true))
                .serverPatch("SqueezerSlotsMixin", "stannum.squeezerSlots",
                        p -> SQUEEZE.matches(p, SQUEEZER), n -> SQUEEZE.edit(n, true))
                .build();
    }

    private static MixinModule storageDrawers() {
        return MixinModule.forMod("storagedrawers", "storagedrawers", "Storage Drawers", "storagedrawers")
                .anchors(StorageLabelPatch.RENDERER)
                .patch("DrawerLabelsMixin", "stannum.drawerLabels", StorageLabelPatch::supported,
                        n -> StorageLabelPatch.LABELS.edit(n, true))
                .build();
    }

    private static MixinModule storageNetwork() {
        String owner = StoragePlatformModules.FILTER;
        return MixinModule.forMod("storagenetwork", "storagenetwork", "Simple Storage Network", "storagenetwork")
                .anchors(owner)
                .serverPatch("FilterMatchersMixin", "stannum.storageFilterMatchers",
                        p -> StorageFilterPatch.supported(p, owner), n -> StorageFilterPatch.MATCHERS.edit(n, true))
                .build();
    }

    private static MixinModule sophisticatedStorage() {
        return MixinModule.forMod("sophisticatedstorage", "sophisticatedstorage", "Sophisticated Storage", "sophisticatedstorage")
                .anchors(FLUID_HANDLER, STORAGE)
                .serverPatch("LoadedRepresentativesMixin", "stannum.storageRepresentatives",
                        p -> p.hasClass(STORAGE) && REPRESENTATIVES.matches(p, CORE), n -> REPRESENTATIVES.edit(n, true))
                .serverPatch("ExternalFluidHandlersMixin", "stannum.storageFluidHandlers",
                        p -> p.hasMethod(CORE, "getLoadedStorageRepresentatives", "()Ljava/util/List;")
                                && HANDLERS.matches(p, STORAGE), n -> HANDLERS.edit(n, true))
                .serverPatch("SingleTankMixin", "stannum.storageSingleTank",
                        p -> p.hasMethod(CORE, "getLoadedStorageRepresentatives", "()Ljava/util/List;")
                                && HANDLERS.matches(p, STORAGE) && SINGLE_TANK.matches(p, FLUID_HANDLER),
                        n -> SINGLE_TANK.edit(n, true))
                .build();
    }

    private static MixinModule integratedDynamics() {
        return MixinModule.forMod("integrateddynamics", "integrateddynamics", "Integrated Dynamics", "integrateddynamics")
                .anchors(VARIABLE)
                .serverPatch("VariableSnapshotMixin", "stannum.variableSnapshot",
                        p -> VARIABLES.matches(p, VARIABLE), n -> VARIABLES.edit(n, true))
                .build();
    }

    private static MixinModule functionalStorage() {
        return MixinModule.forMod("functionalstorage", "functionalstorage", "Functional Storage", "functionalstorage")
                .anchors(CONTROLLER)
                .serverGroup(List.of("HandlerPositionMixin"), "stannum.drawerHandlerIndex",
                        StorageDrawerPatches::controllerSupported)
                .serverPatch("ControllerSlotsMixin", "stannum.drawerHandlerIndex",
                        StorageDrawerPatches::controllerSupported, n -> SLOT_INDEX.edit(n, true))
                .build();
    }

    private static MixinModule occultism() {
        return MixinModule.forMod("occultism", "occultism", "Occultism", "occultism")
                .anchors(SCREEN, PROXY, TREE)
                .serverPatch("StorageProxyScanMixin", "stannum.occultismStorageProxy",
                        p -> canScan(p, PROXY, PROXY_SCAN), n -> PROXY_SCAN.edit(n, true))
                .serverPatch("TreeStumpScanMixin", "stannum.occultismTreeStump",
                        p -> canScan(p, TREE, STUMP_SCAN), n -> STUMP_SCAN.edit(n, true))
                .patch("StorageDisplayMixin", "stannum.occultismStorageDisplay",
                        StorageDisplayPatch::supported, n -> DISPLAY.edit(n, true))
                .build();
    }

    private static MixinModule tomsStorage() {
        return MixinModule.forMod("toms_storage", "tomsstorage", "Tom's Simple Storage", "toms_storage")
                .anchors(TERMINAL)
                .serverPatch("TerminalIdMapMixin", "stannum.terminalIdMap", probe ->
                                probe.hasMethod(HASH_MAP.replace('/', '.'), "<init>", "(I)V")
                                        && TERMINAL_IDS.matches(probe, TERMINAL),
                        node -> TERMINAL_IDS.edit(node, true))
                .build();
    }

    private static MixinModule create() {
        return MixinModule.forMod("create_transport", "create", "Create", "create")
                .anchors(BELT, LOGISTICS)
                .optInPatch("LinkedPreviewMixin", "stannum.linkedPreview",
                        StoragePreviewPatch::supported, n -> StoragePreviewPatch.PREVIEW.edit(n, true))
                .serverPatch("BeltEmptyRemovalMixin", "stannum.beltEmptyRemoval",
                        p -> BELT_REMOVAL.matches(p, BELT), n -> BELT_REMOVAL.edit(n, true))
                .optInServerPatch("BeltInsertionMixin", "stannum.beltInsertion",
                        StorageTransportPatches::canInsert, n -> INSERT.edit(n, true))
                .serverPatch("LogisticsSnapshotMixin", "stannum.logisticsSnapshot",
                        p -> LINK_SNAPSHOT.matches(p, LOGISTICS), n -> LINK_SNAPSHOT.edit(n, true))
                .build();
    }

    private static MixinModule pneumaticCraft() {
        return MixinModule.forMod("pneumaticcraft", "pneumaticcraft", "PneumaticCraft", "pneumaticcraft")
                .anchors(AIR, HEAT)
                .serverPatch("ExtraAirHandlersMixin", "stannum.extraAirHandlers",
                        p -> EXTRA_AIR.matches(p, AIR), n -> EXTRA_AIR.edit(n, true))
                .serverPatch("HeatExchangeCountMixin", "stannum.heatExchangeCount",
                        p -> EXCHANGE_COUNT.matches(p, HEAT), n -> EXCHANGE_COUNT.edit(n, true))
                .build();
    }
}
