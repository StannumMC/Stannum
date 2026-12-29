package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.CitadelPathfindingCompat;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;
import java.util.function.Predicate;

/** Forge-only gameplay call sites. Each consumer verifies the final method before editing it. */
final class GameplayMixinModules {
    private GameplayMixinModules() {}

    static List<MixinModule> all() {
        return List.of(
                MixinModule.forMod("mermod_necklace", "mermod", "Mermod Curios necklace lookup", "mermod")
                        .anchors(NecklacePatcher.COMPAT)
                        .aliasProperty("stannum.mod.curios")
                        .optInServerPatch("NecklaceOptionalMixin", "stannum.mermodNecklace",
                                NecklacePatcher::compatible, n -> NecklacePatcher.optional(n, true))
                        .optInServerPatch("NecklaceLookupMixin", "stannum.mermodNecklace",
                                NecklacePatcher::compatible, n -> NecklacePatcher.lookup(n, true))
                        .build(),
                MixinModule.forMod("twilight_air", "twilightforest", "Twilight Forest air samples", "twilightforest")
                        .anchors(ClientScanPatcher.CLOUDS)
                        .optInPatch("CloudAirInputsMixin", "stannum.twilightAirRead",
                                CloudReadPatcher::compatible, n -> CloudReadPatcher.mark(n, true))
                        .optInPatch("CloudAirLookupMixin", "stannum.twilightAirRead",
                                CloudReadPatcher::compatible, n -> CloudReadPatcher.tick(n, true))
                        .build(),
                MixinModule.forMod("jade_background", "jade", "Jade tooltip background", "jade")
                        .anchors(JadeBatchPatcher.OVERLAY)
                        .optInPatch("JadeGradientMixin", "stannum.jadeBackground",
                                JadeBatchPatcher::compatible, n -> JadeBatchPatcher.helper(n, true))
                        .optInPatch("JadeBackgroundMixin", "stannum.jadeBackground",
                                JadeBatchPatcher::compatible, n -> JadeBatchPatcher.overlay(n, true))
                        .build(),
                MixinModule.forMod("flerovium_faces", "flerovium", "Flerovium visible cuboid UVs", "flerovium")
                        .anchors(CuboidFacePatcher.RENDERER)
                        .aliasProperty("stannum.mod.embeddium")
                        .optInPatch("CuboidPoseMixin", "stannum.fleroviumFaces",
                                CuboidFacePatcher::compatible, n -> CuboidFacePatcher.pose(n, true))
                        .optInPatch("CuboidFacesMixin", "stannum.fleroviumFaces",
                                CuboidFacePatcher::compatible, n -> CuboidFacePatcher.model(n, true))
                        .optInPatch("CuboidVisibleUvsMixin", "stannum.fleroviumFaces",
                                CuboidFacePatcher::compatible, n -> CuboidFacePatcher.renderer(n, true))
                        .build(),
                MixinModule.forMod("carryon_positions", "carryon", "Carry On nearby drop positions", "carryon")
                        .anchors(CarryPositionPatcher.HANDLER)
                        .optInServerPatch("CarryDistanceMixin", "stannum.carryPositions",
                                CarryPositionPatcher::compatible, n -> CarryPositionPatcher.entity(n, true))
                        .optInServerPatch("CarryCenterMixin", "stannum.carryPositions",
                                CarryPositionPatcher::compatible, n -> CarryPositionPatcher.center(n, true))
                        .optInServerPatch("CarryPlacementMixin", "stannum.carryPositions",
                                CarryPositionPatcher::compatible, n -> CarryPositionPatcher.placement(n, true))
                        .build(),
                MixinModule.forMod("hopper_frames", "botania", "First Frame queries", "botania")
                        .anchors(EntityPresencePatcher.HOPPER)
                        .optInServerPatch("FrameConstructorMixin", "stannum.hopperFrames",
                                p -> EntityPresencePatcher.compatible(p, false), n -> EntityPresencePatcher.constructors(n, false, true))
                        .optInServerPatch("FrameClassQueryMixin", "stannum.hopperFrames",
                                p -> EntityPresencePatcher.compatible(p, false), n -> EntityPresencePatcher.test(n, false, true))
                        .optInServerPatch("FrameEmptySectionsMixin", "stannum.hopperFrames",
                                p -> EntityPresencePatcher.compatible(p, false), n -> EntityPresencePatcher.storage(n, false, true))
                        .build(),
                MixinModule.forMod("mowzie_shakes", "mowziesmobs", "First Shake queries", "mowziesmobs")
                        .anchors(EntityPresencePatcher.CAMERA)
                        .optInPatch("ShakeConstructorMixin", "stannum.mowzieShakes",
                                p -> EntityPresencePatcher.compatible(p, true), n -> EntityPresencePatcher.constructors(n, true, true))
                        .optInPatch("ShakeClassQueryMixin", "stannum.mowzieShakes",
                                p -> EntityPresencePatcher.compatible(p, true), n -> EntityPresencePatcher.test(n, true, true))
                        .optInPatch("ShakeEmptySectionsMixin", "stannum.mowzieShakes",
                                p -> EntityPresencePatcher.compatible(p, true), n -> EntityPresencePatcher.storage(n, true, true))
                        .build(),
                MixinModule.forMod("mugging_nearest", "mugging", "Mugging Villagers target selection", "mugging_villagers_mod")
                        .anchors(ItemTagPatcher.MUGGING)
                        .optInServerPatch("MuggingDistanceMixin", "stannum.muggingNearest",
                                MuggingNearestPatcher::compatible, n -> MuggingNearestPatcher.point(n, true))
                        .optInServerPatch("MuggingNearestMixin", "stannum.muggingNearest",
                                MuggingNearestPatcher::compatible, n -> MuggingNearestPatcher.select(n, true))
                        .build(),
                MixinModule.forMod("aether_damage", "aether", "The Aether boss target selection", "aether")
                        .anchors(TargetSelectionPatcher.AGGRO)
                        .serverPatch("AetherStrongestMixin", "stannum.aetherStrongest",
                                TargetSelectionPatcher::aggroCompatible, n -> TargetSelectionPatcher.aggro(n, true))
                        .build(),
                MixinModule.forMod("alex_targets", "alexsmobs", "Alex's Mobs target scans", "alexsmobs")
                        .anchors(TargetSelectionPatcher.SHRIMP, TargetSelectionPatcher.CREATURE)
                        .optInServerPatch("ShrimpCoordinatesMixin", "stannum.shrimpCoordinates",
                                TargetSelectionPatcher::shrimpCompatible, n -> TargetSelectionPatcher.shrimp(n, true))
                        .optInServerPatch("DropQueryMixin", "stannum.alexNearestItem",
                                TargetSelectionPatcher::dropsCompatible, n -> TargetSelectionPatcher.query(n, true))
                        .optInServerPatch("DropDistanceMixin", "stannum.alexNearestItem",
                                TargetSelectionPatcher::dropsCompatible, n -> TargetSelectionPatcher.distance(n, true))
                        .optInServerPatch("CreatureDropSorterMixin", "stannum.alexNearestItem",
                                TargetSelectionPatcher::dropsCompatible, n -> TargetSelectionPatcher.sorter(n, true))
                        .optInServerPatch("EndergradeDropSorterMixin", "stannum.alexNearestItem",
                                TargetSelectionPatcher::dropsCompatible, n -> TargetSelectionPatcher.sorter(n, true))
                        .optInServerPatch("CreatureItemSearchMixin", "stannum.alexNearestItem",
                                TargetSelectionPatcher::dropsCompatible, n -> TargetSelectionPatcher.drops(n, true))
                        .optInServerPatch("EndergradeItemSearchMixin", "stannum.alexNearestItem",
                                TargetSelectionPatcher::dropsCompatible, n -> TargetSelectionPatcher.drops(n, true))
                        .build(),
                MixinModule.forMod("snow_quads", "eclipticseasons", "Ecliptic Seasons snow quads", "eclipticseasons")
                        .anchors(SnowQuadPatcher.LEGACY, SnowQuadPatcher.CURRENT)
                        .optInPatch("SnowQuadReadMixin", "stannum.snowQuadBounds",
                                SnowQuadPatcher::compatible, n -> SnowQuadPatcher.quad(n, true))
                        .optInPatch("SnowQuadBoundsMixin", "stannum.snowQuadBounds",
                                SnowQuadPatcher::compatible, n -> SnowQuadPatcher.fixer(n, true))
                        .optInPatch("SnowQuadLayerMixin", "stannum.snowQuadLayer",
                                p -> SnowQuadPatcher.manager(p.findClass(SnowQuadPatcher.MODEL), false)
                                        || SnowQuadPatcher.manager(p.findClass(SnowQuadPatcher.EXTRA), false),
                                n -> SnowQuadPatcher.manager(n, true))
                        .build(),
                MixinModule.forMod("mutant_ribs", "mutants", "Mutant Monsters constrict transforms", "mutantmonsters")
                        .anchors(RibAnimationPatcher.MODEL)
                        .patch("RibAnimatorMixin", "stannum.mutantRibs",
                                RibAnimationPatcher::compatible, n -> RibAnimationPatcher.animator(n, true))
                        .patch("RibTransformMixin", "stannum.mutantRibs",
                                RibAnimationPatcher::compatible, n -> RibAnimationPatcher.transform(n, true))
                        .patch("RibAnimationMixin", "stannum.mutantRibs",
                                RibAnimationPatcher::compatible, n -> RibAnimationPatcher.model(n, true))
                        .build(),
                MixinModule.forMod("cosmetic_restore", "cosmeticarmor", "Cosmetic Armor restore slots", "cosmeticarmorreworked")
                        .anchors(PlayerRenderPatcher.ARMOR)
                        .optInPatch("CosmeticRestoreMixin", "stannum.cosmeticRestore",
                                p -> PlayerRenderPatcher.armor(p.findClass(PlayerRenderPatcher.ARMOR), false),
                                n -> PlayerRenderPatcher.armor(n, true))
                        .build(),
                MixinModule.forMod("player_rotation", "playeranimator", "Player Animator rotation copy", "playeranimator")
                        .anchors(PlayerRenderPatcher.PLAYER)
                        .optInPatch("PlayerRotationCopyMixin", "stannum.playerRotationCopy",
                                PlayerRenderPatcher::rotationCompatible, n -> PlayerRenderPatcher.rotation(n, true))
                        .build(),
                MixinModule.forMod("belated_ranks", "slashblade", "A Belated Gift rank callback", "slashblade")
                        .aliasProperty("stannum.mod.a_belated_gift")
                        .anchors(PlayerRenderPatcher.RANK)
                        .optInPatch("BelatedRankCallbackMixin", "stannum.belatedRankCallback",
                                PlayerRenderPatcher::rankCompatible, PlayerRenderPatcher::rank)
                        .build(),
                MixinModule.forMod("quark_positions", "quark", "Quark animal scans and textures", "quark")
                        .anchors(QuarkInputPatcher.TORTOISE)
                        .optInServerPatch("QuarkLevelReadMixin", "stannum.quarkToretoise",
                                QuarkInputPatcher::scanCompatible, n -> QuarkInputPatcher.read(n, true))
                        .optInServerPatch("QuarkChunkReadMixin", "stannum.quarkToretoise",
                                QuarkInputPatcher::scanCompatible, n -> QuarkInputPatcher.read(n, true))
                        .optInServerPatch("QuarkToretoiseScanMixin", "stannum.quarkToretoise",
                                QuarkInputPatcher::scanCompatible, n -> QuarkInputPatcher.scan(n, true))
                        .optInServerPatch("QuarkShibaSightMixin", "stannum.quarkShibaSight",
                                QuarkInputPatcher::shibaCompatible, n -> QuarkInputPatcher.shiba(n, true))
                        .optInPatch("QuarkBeeTextureMixin", "stannum.quarkBeeTexture",
                                p -> QuarkInputPatcher.bees(p.findClass(QuarkInputPatcher.BEES), false),
                                n -> QuarkInputPatcher.bees(n, true))
                        .build(),
                MixinModule.forMod("hatstand_point", "supplementaries", "Supplementaries hat stand point", "supplementaries")
                        .anchors(ModelInputPatcher.HAT)
                        .optInPatch("HatStandPoseMixin", "stannum.hatStandPoint",
                                ModelInputPatcher::hatCompatible, n -> ModelInputPatcher.stack(n, true))
                        .optInPatch("HatStandPointMixin", "stannum.hatStandPoint",
                                ModelInputPatcher::hatCompatible, n -> ModelInputPatcher.hat(n, true))
                        .build(),
                MixinModule.forMod("aquaculture_path", "aquaculture", "Aquaculture fish texture paths", "aquaculture")
                        .anchors(ModelInputPatcher.FISH)
                        .optInPatch("FishTexturePathMixin", "stannum.aquacultureTexturePath",
                                p -> ModelInputPatcher.fish(p.findClass(ModelInputPatcher.FISH), false),
                                n -> ModelInputPatcher.fish(n, true))
                        .build(),
                MixinModule.forMod("tabula_reset", "citadel", "Citadel Tabula pose reset", "citadel")
                        .anchors(TabulaResetPatcher.TABULA)
                        .optInPatch("CitadelBoxPoseGuardMixin", "stannum.tabulaPoseReset",
                                TabulaResetPatcher::compatible, n -> TabulaResetPatcher.box(n, true))
                        .optInPatch("CitadelPoseGuardMixin", "stannum.tabulaPoseReset",
                                TabulaResetPatcher::compatible, n -> TabulaResetPatcher.parent(n, true))
                        .optInPatch("CitadelTabulaResetMixin", "stannum.tabulaPoseReset",
                                TabulaResetPatcher::compatible, n -> TabulaResetPatcher.model(n, true))
                        .build(),
                MixinModule.forMod("easy_professions", "easyvillagers", "Easy Villagers workstation professions", "easy_villagers")
                        .anchors(TraderProfessionPatcher.TARGET)
                        .optInServerPatch("TraderProfessionMixin", "stannum.easyWorkstation",
                                TraderProfessionPatcher::compatible, n -> TraderProfessionPatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("geckolib_transition", "geckolib", "GeckoLib 4 animation transitions", "geckolib")
                        .anchors(ForgeTransitionPatcher.CONTROLLER)
                        .optInPatch("GeckoTransitionTracksMixin", "stannum.transitionBoneNames",
                                ForgeTransitionPatcher::compatible, n -> ForgeTransitionPatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("curios_entities", "curios", "Curios entity slots", "curios")
                        .anchors(ArtifactEquipmentPatcher.MANAGER)
                        .optInServerPatch("CuriosEntitySlotsMixin", "stannum.curiosEntitySlots",
                                ArtifactEquipmentPatcher::managerCompatible, n -> ArtifactEquipmentPatcher.manager(n, true))
                        .build(),
                MixinModule.forMod("artifact_effects", "artifacts", "Artifacts equipped effects", "artifacts")
                        .anchors(ArtifactEquipmentPatcher.EFFECT)
                        .optInServerPatch("ArtifactEquipmentMixin", "stannum.artifactEquipment",
                                ArtifactEquipmentPatcher::compatible, n -> ArtifactEquipmentPatcher.platform(n, true))
                        .optInServerPatch("ArtifactEffectMixin", "stannum.artifactEquipment",
                                ArtifactEquipmentPatcher::compatible, n -> ArtifactEquipmentPatcher.effect(n, true))
                        .build(),
                MixinModule.forMod("irons_shake", "ironsspellbooks", "Iron's Spells camera shake", "irons_spellbooks")
                        .anchors(CameraShakePatcher.TARGET)
                        .optInPatch("IronShakeSelectionMixin", "stannum.ironShakeSelection",
                                CameraShakePatcher::compatible, n -> CameraShakePatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("carryon_model", "carryon", "Carry On model data", "carryon")
                        .anchors(CarryPreviewPatcher.RENDER)
                        .optInPatch("CarryRenderDataMixin", "stannum.carryModelData",
                                CarryPreviewPatcher::compatible, n -> CarryPreviewPatcher.data(n, true))
                        .optInPatch("CarryRenderManagerMixin", "stannum.carryModelData",
                                CarryPreviewPatcher::compatible, n -> CarryPreviewPatcher.manager(n, true))
                        .optInPatch("CarryRenderProviderMixin", "stannum.carryModelData",
                                p -> CarryPreviewPatcher.compatible(p) && CarryPreviewPatcher.provider(
                                        p.findClass(CarryPreviewPatcher.PROVIDER), false),
                                n -> CarryPreviewPatcher.provider(n, true))
                        .optInPatch("CarryRenderLookupMixin", "stannum.carryModelData",
                                CarryPreviewPatcher::compatible, n -> CarryPreviewPatcher.render(n, true))
                        .build(),
                MixinModule.forMod("mutant_shoulders", "mutants", "Mutant Monsters shoulder IDs", "mutantmonsters")
                        .anchors(ShoulderEntityPatcher.HANDLER)
                        .optInServerPatch("MutantShoulderIdsMixin", "stannum.mutantShoulderIds",
                                p -> ShoulderEntityPatcher.compatible(p, false), n -> ShoulderEntityPatcher.parser(n, true))
                        .optInServerPatch("MutantShoulderSoundMixin", "stannum.mutantShoulderIds",
                                p -> ShoulderEntityPatcher.compatible(p, false), n -> ShoulderEntityPatcher.consumer(n, false, true))
                        .optInPatch("MutantShoulderLayerMixin", "stannum.mutantShoulderIds",
                                p -> ShoulderEntityPatcher.compatible(p, true), n -> ShoulderEntityPatcher.consumer(n, true, true))
                        .build(),
                MixinModule.forMod("maid_spawn_capacity", "touhoulittlemaid", "Maid and ModernFix spawn lists", "touhou_little_maid")
                        .anchors(GameplayCollectionPatcher.MAID)
                        .optInServerPatch("MaidSpawnFactoryMixin", "stannum.maidSpawnCopy",
                                SpawnListPatcher::compatible, SpawnListPatcher::factory)
                        .optInServerPatch("MaidSpawnListMixin", "stannum.maidSpawnCopy",
                                SpawnListPatcher::compatible, SpawnListPatcher::event)
                        .build(),
                MixinModule.forMod("souls_mod_lookup", "soulsweapons", "Soulslike Weaponry mod checks", "soulsweapons")
                        .anchors(WeaponModPatcher.WEAPON)
                        .optInServerPatch("WeaponModLookupMixin", "stannum.soulsCombatMods",
                                WeaponModPatcher::compatible, n -> WeaponModPatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("ftb_neighbors", "ftbultimine", "FTB Ultimine adjacent positions", "ftbultimine")
                        .anchors(SimulationGridPatcher.MINE)
                        .optInServerPatch("UltimineNeighborMixin", "stannum.ultimineNeighbors",
                                SimulationGridPatcher::mineCompatible, n -> SimulationGridPatcher.mine(n, true))
                        .build(),
                MixinModule.forMod("quest_inventory", "ftb", "FTB Quests deferred inventory", "ftbquests")
                        .anchors(SimulationGridPatcher.QUESTS)
                        .optInServerPatch("QuestInventoryDetectionMixin", "stannum.questInventory",
                                p -> SimulationGridPatcher.quests(p.findClass(SimulationGridPatcher.QUESTS), false),
                                n -> SimulationGridPatcher.quests(n, true))
                        .build(),
                MixinModule.forMod("botania_cells", "botania", "Botania Dandelifeon cells", "botania")
                        .anchors(SimulationGridPatcher.FLOWER)
                        .optInServerPatch("DandelifeonGridMixin", "stannum.botaniaCellColumns",
                                SimulationGridPatcher::flowerCompatible, n -> SimulationGridPatcher.flower(n, true))
                        .build(),
                MixinModule.forMod("item_directions", "flerovium", "Flerovium item directions", "flerovium")
                        .anchors(GameplayCollectionPatcher.MODELS)
                        .optInPatch("FleroviumDirectionMixin", "stannum.fleroviumDirections",
                                GameplayCollectionPatcher::directionsCompatible, n -> GameplayCollectionPatcher.directions(n, true))
                        .build(),
                MixinModule.forMod("ending_empty_colors", "endinglib", "Ending Library empty text colors", "ending_library")
                        .anchors(EndingLibraryPatcher.COLOR)
                        .optInPatch("EndingEmptyTextMapMixin", "stannum.endingEmptyColors",
                                EndingLibraryPatcher::entriesCompatible, n -> EndingLibraryPatcher.filter(n, true))
                        .build(),
                MixinModule.forMod("clumps_merge", "clumps", "Clumps orb aggregation", "clumps")
                        .anchors(ClumpsMergePatcher.SOURCE)
                        .serverPatch("ClumpsMergeMapsMixin", "stannum.clumpsMergeMaps",
                                ClumpsMergePatcher::compatible, ClumpsMergePatcher::patch)
                        .build(),
                MixinModule.forMod("ending_keys", "endinglib", "Ending Library key callbacks", "ending_library")
                        .anchors(InactiveKeyPatcher.OWNER)
                        .patch("EndingInactiveKeyMixin", "stannum.endingInactiveKeys",
                                InactiveKeyPatcher::compatible, InactiveKeyPatcher::patch)
                        .build(),
                MixinModule.forMod("epicfight_projection", "epicfight", "Epic Fight collision projection", "epicfight")
                        .anchors(CombatLookupPatcher.OBB)
                        .optInServerPatch("EpicFightProjectionMixin", "stannum.epicFightProjection",
                                CombatLookupPatcher::projectionCompatible, n -> CombatLookupPatcher.projection(n, true))
                        .build(),
                MixinModule.forMod("slashblade_ranks", "slashblade", "SlashBlade concentration ranks", "slashblade")
                        .anchors(CombatLookupPatcher.RANKS)
                        .optInServerPatch("BladeConcentrationRankMixin", "stannum.bladeConcentrationRank",
                                p -> CombatLookupPatcher.rank(p.findClass(CombatLookupPatcher.RANKS), false),
                                n -> CombatLookupPatcher.rank(n, true))
                        .build(),
                MixinModule.forMod("curios_lookup", "curios", "Curios first slot", "curios")
                        .anchors(GameplayCollectionPatcher.CURIOS)
                        .serverPatch("CuriosFirstSlotMixin", "stannum.curiosFirstSlot",
                                p -> GameplayLookupPatcher.curios(p.findClass(GameplayCollectionPatcher.CURIOS), false),
                                n -> GameplayLookupPatcher.curios(n, true))
                        .build(),
                MixinModule.forMod("irons_bolts", "ironsspellbooks", "Iron's Spells guiding bolts", "irons_spellbooks")
                        .anchors(GameplayLookupPatcher.BOLTS)
                        .serverPatch("IronGuidingBoltMixin", "stannum.guidingBoltSync",
                                p -> GameplayLookupPatcher.bolts(p.findClass(GameplayLookupPatcher.BOLTS), false),
                                n -> GameplayLookupPatcher.bolts(n, true))
                        .build(),
                MixinModule.forMod("waystones_distance", "waystones", "Waystones distance labels", "waystones")
                        .anchors(GameplayLookupPatcher.BUTTON)
                        .patch("WaystoneDistanceMixin", "stannum.waystoneDistance",
                                p -> GameplayLookupPatcher.kilometers(p.findClass(GameplayLookupPatcher.BUTTON), false),
                                n -> GameplayLookupPatcher.kilometers(n, true))
                        .build(),
                MixinModule.forMod("forge_owner_key", "forge", "Forge registry reverse lookup", "forge")
                        .anchors(GameplayLookupPatcher.REGISTRY)
                        .optInServerPatch("ForgeOwnerKeyMixin", "stannum.forgeOwnerKey",
                                GameplayLookupPatcher::registryCompatible, n -> GameplayLookupPatcher.registry(n, true))
                        .build(),
                MixinModule.forMod("relics_ability", "relics", "Relics ability slots", "relics")
                        .anchors(ClientLookupPatcher.CACHE, ClientLookupPatcher.HUD)
                        .patch("RelicsHudSlotMixin", "stannum.relicsHudSlot",
                                ClientLookupPatcher::hudCompatible, n -> ClientLookupPatcher.hud(n, true))
                        .patch("RelicsAbilityDefaultMixin", "stannum.relicsAbilityDefault",
                                ClientLookupPatcher::cacheCompatible, n -> ClientLookupPatcher.cache(n, true))
                        .build(),
                MixinModule.forMod("etf_variants", "etf", "Entity Texture Features variants", "entity_texture_features")
                        .anchors(ClientLookupPatcher.ETF)
                        .optInPatch("EtfVariatorLookupMixin", "stannum.etfSingleLookup",
                                ClientLookupPatcher::etfCompatible, n -> ClientLookupPatcher.etf(n, true))
                        .build(),
                MixinModule.forMod("aircraft_shapes", "aircraft", "Immersive Aircraft collision boxes", "immersive_aircraft")
                        .anchors(AircraftShapePatcher.AIRCRAFT)
                        .serverPatch("AircraftShapeRotationMixin", "stannum.aircraftShapeRotation",
                                AircraftShapePatcher::compatible, n -> AircraftShapePatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("ars_scry", "arsnouveau", "Ars Nouveau tag scryers", "ars_nouveau")
                        .anchors(ClientScanPatcher.SCRY)
                        .patch("ArsTagScryerMixin", "stannum.arsTagScryers",
                                ClientScanPatcher::scryCompatible, n -> ClientScanPatcher.scry(n, true))
                        .build(),
                MixinModule.forMod("twilight_rain", "twilightforest", "Twilight Forest cloud rain", "twilightforest")
                        .anchors(ClientScanPatcher.CLOUDS)
                        .patch("TwilightCloudSamplesMixin", "stannum.twilightCloudSamples",
                                ClientScanPatcher::cloudsCompatible, n -> ClientScanPatcher.clouds(n, true))
                        .build(),
                MixinModule.forMod("epicfight_pose", "epicfight", "Epic Fight skeletal animation", "epicfight")
                        .anchors(EpicFightPatcher.POSE, EpicFightPatcher.TRANSFORM)
                        .patch("EpicFightPoseMixin", "stannum.epicFightPose",
                                EpicFightPatcher::poseCompatible, n -> EpicFightPatcher.pose(n, true))
                        .patch("EpicFightJointMatrixMixin", "stannum.epicFightJointMatrix",
                                EpicFightPatcher::matrixCompatible, n -> EpicFightPatcher.matrix(n, true))
                        .build(),
                MixinModule.forMod("caves_colors", "alexscaves", "Alex's Caves biome colors", "alexscaves")
                        .anchors(CavesFogPatcher.EVENTS)
                        .patch("CavesFogSamplerMixin", "stannum.cavesFogSampler",
                                p -> CavesFogPatcher.compatible(p, false), n -> CavesFogPatcher.edit(n, false, true))
                        .patch("CavesLightSamplerMixin", "stannum.cavesLightSampler",
                                p -> CavesFogPatcher.compatible(p, true), n -> CavesFogPatcher.edit(n, true, true))
                        .build(),
                MixinModule.forMod("mowzie_attributes", "mowziesmobs", "Mowzie's Mobs attribute factories", "mowziesmobs")
                        .anchors(AttributeFactoryPatcher.EVENTS)
                        .optInServerPatch("AttributeMapFactoryMixin", "stannum.attributeMapFactory",
                                p -> p.hasClass(AttributeFactoryPatcher.EVENTS)
                                        && AttributeFactoryPatcher.edit(p.findClass(AttributeFactoryPatcher.TARGET), false),
                                n -> AttributeFactoryPatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("ending_capabilities", "endinglib", "Ending Library capabilities", "ending_library")
                        .anchors(EndingLibraryPatcher.PROXY)
                        .serverPatch("EndingPlayerKeyMixin", "stannum.endingPlayerKey",
                                p -> EndingLibraryPatcher.compatible(p, true), n -> EndingLibraryPatcher.keys(n, true, true))
                        .serverPatch("EndingEntityKeyMixin", "stannum.endingEntityKey",
                                p -> EndingLibraryPatcher.compatible(p, false), n -> EndingLibraryPatcher.keys(n, false, true))
                        .build(),
                MixinModule.forMod("ending_text", "endinglib", "Ending Library text colors", "ending_library")
                        .anchors(EndingLibraryPatcher.COLOR)
                        .patch("EndingColorCharsMixin", "stannum.endingColorChars",
                                EndingLibraryPatcher::textCompatible, n -> EndingLibraryPatcher.colors(n, true))
                        .patch("EndingTextEntriesMixin", "stannum.endingTextEntries",
                                EndingLibraryPatcher::entriesCompatible, EndingLibraryPatcher::entries)
                        .build(),
                MixinModule.forMod("curios_modifiers", "curios", "Curios slot modifiers", "curios")
                        .anchors(GameplayCollectionPatcher.CURIOS)
                        .serverPatch("CuriosSlotModifiersMixin", "stannum.curiosLazySlotModifiers",
                                p -> GameplayCollectionPatcher.modifiers(p.findClass(GameplayCollectionPatcher.CURIOS), false),
                                n -> GameplayCollectionPatcher.modifiers(n, true))
                        .build(),
                MixinModule.forMod("flerovium_quads", "flerovium", "Flerovium item quads", "flerovium")
                        .anchors(GameplayCollectionPatcher.MODELS)
                        .patch("FleroviumEmptyQuadsMixin", "stannum.fleroviumEmptyQuads",
                                p -> p.hasClass("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter")
                                        && GameplayCollectionPatcher.quads(p.findClass(GameplayCollectionPatcher.MODELS), false),
                                n -> GameplayCollectionPatcher.quads(n, true))
                        .build(),
                MixinModule.forMod("maid_spawns", "touhoulittlemaid", "Touhou Little Maid spawn checks", "touhou_little_maid")
                        .anchors(GameplayCollectionPatcher.MAID)
                        .serverPatch("MaidSpawnCheckMixin", "stannum.maidSpawnCheck",
                                p -> GameplayCollectionPatcher.spawns(p.findClass(GameplayCollectionPatcher.MAID), false)
                                        && GameplayCollectionPatcher.regularGuava(p),
                                n -> GameplayCollectionPatcher.spawns(n, true))
                        .build(),
                MixinModule.forMod("aether_darts", "aether", "The Aether dart layer", "aether")
                        .anchors(GameplayCollectionPatcher.DART)
                        .patch("AetherDartSeedMixin", "stannum.aetherDartSeed",
                                p -> GameplayCollectionPatcher.dart(p.findClass(GameplayCollectionPatcher.DART), false)
                                        && GameplayCollectionPatcher.seededRandom(p),
                                n -> GameplayCollectionPatcher.dart(n, true))
                        .build(),
                MixinModule.forMod("subtle_tickers", "subtleeffects", "Subtle Effects entity tickers", "subtle_effects")
                        .anchors(TickerRemovalPatcher.OWNER)
                        .patch("SubtleTickerRemovalsMixin", "stannum.subtleTickerRemovals",
                                p -> TickerRemovalPatcher.edit(p.findClass(TickerRemovalPatcher.OWNER), false),
                                n -> TickerRemovalPatcher.edit(n, true))
                        .build(),
                MixinModule.forMod("tacz_holder", "tacz", "TacZ synced entity data", "tacz")
                        .anchors(TacZHolderPatcher.DATA)
                        .serverPatch("TacZOptionalMixin", "stannum.taczDirectHolder",
                                TacZHolderPatcher::compatible, TacZHolderPatcher::bridge)
                        .serverPatch("TacZHolderMixin", "stannum.taczDirectHolder",
                                TacZHolderPatcher::compatible, TacZHolderPatcher::patch)
                        .build(),
                MixinModule.forMod("mugging_tags", "mugging", "Mugging Villagers", "mugging_villagers_mod")
                        .anchors(ItemTagPatcher.MUGGING)
                        .serverPatch("MuggingWeaponTagsMixin", "stannum.muggingWeaponTags",
                                p -> ItemTagPatcher.compatible(p, ItemTagPatcher.MUGGING), ItemTagPatcher::patch)
                        .build(),
                MixinModule.forMod("butcher_weight", "butcher", "Butcher carry weight", "butcher")
                        .anchors(ItemTagPatcher.WEIGHT)
                        .serverPatch("ButcherWeightTagsMixin", "stannum.butcherWeightTags",
                                p -> ItemTagPatcher.compatible(p, ItemTagPatcher.WEIGHT), ItemTagPatcher::patch)
                        .build(),
                MixinModule.forMod("citadel_nodes", "citadel", "Citadel path nodes", "citadel")
                        .anchors(CitadelPathfindingCompat.PATH_JOB_CLASS)
                        .serverPatch("CitadelVisitedNodesMixin", "stannum.citadelVisitedNodes",
                                CitadelVisitedPatcher::compatible, CitadelVisitedPatcher::patch)
                        .build(),
                MixinModule.forMod("melodies_hands", "melodies", "Immersive Melodies", "immersive_melodies")
                        .anchors(MelodiesPatcher.ANIMATOR)
                        .patch("MelodiesPlayerSlotsMixin", "stannum.melodiesPlayerHands",
                                MelodiesPatcher::compatible, MelodiesPatcher::markPlayer)
                        .patch("MelodiesInstrumentMixin", "stannum.melodiesPlayerHands",
                                MelodiesPatcher::compatible, MelodiesPatcher::patch)
                        .build());
    }

    static MethodNode method(ClassNode owner, String name, String desc) {
        if (owner == null) return null;
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) return method;
        }
        return null;
    }

    static Predicate<AbstractInsnNode> type(int op, String name) {
        return node -> node instanceof TypeInsnNode t && t.getOpcode() == op && name.equals(t.desc);
    }
}
