package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The order here is also the order used for compatibility checks and Mixin registration. */
public final class MixinModules {
    static final String MOD_METADATA = "META-INF/mods.toml";

    private MixinModules() {}

    private static final List<MixinModule> BASE = List.of(
            PlatformMixinModules.minecraft(),
            PlatformMixinModules.forge(),
            RenderMixinModules.embeddium(),
            RenderMixinModules.embeddiumPlus(),
            RenderMixinModules.oculus(),
            PlatformMixinModules.modernfix(),
            TacZMixinModules.tacz(),
            TacZMixinModules.arcana(),
            TacZMixinModules.rulebreaker(),
            RenderMixinModules.ysm(),
            VehicleMixinModules.superbWarfare(),
            VehicleMixinModules.simpleBedrockModel(),
            CreatureMixinModules.citadel(),
            CreatureMixinModules.lionfishApi(),
            CreatureMixinModules.cataclysm(),
            CreatureMixinModules.legendaryMonsters(),
            CreatureMixinModules.iceAndFire(),
            CreatureMixinModules.iafDragonFix(),
            ClientMixinModules.xaero(),
            ClientMixinModules.xaeroMinimap(),
            ContentMixinModules.maid(),
            CreatureMixinModules.alexsCaves(),
            ContentMixinModules.butchery(),
            ContentMixinModules.ironsSpellbooks(),
            ContentMixinModules.mru(),
            RenderMixinModules.cullLessLeaves(),
            ClientMixinModules.eclipticSeasons(),
            ClientMixinModules.shoulderSurfing(),
            RenderMixinModules.flerovium(),
            ContentMixinModules.timeSlow(),
            ContentMixinModules.refinedStorage(),
            GoetyMixinModules.goety(),
            GoetyMixinModules.goetyRevelation(),
            GoetyMixinModules.revelationFix(),
            GoetyMixinModules.goetyCataclysm(),
            GoetyMixinModules.goetyDarGui(),
            GoetyMixinModules.goetyFix(),
            ContentMixinModules.potsAndMimics(),
            ContentMixinModules.slashBlade(),
            ContentMixinModules.shetiphianCore(),
            ContentMixinModules.relics(),
            TacZMixinModules.lrtactical(),
            CreatureMixinModules.alexsMobs(),
            ContentMixinModules.flib(),
            CreatureMixinModules.mowziesMobs(),
            ContentMixinModules.polymorph(),
            CreatureMixinModules.bossesOfMassDestruction(),
            ContentMixinModules.ironFurnaces(),
            ContentMixinModules.zetter(),
            ContentMixinModules.spiceOfLife(),
            ContentMixinModules.cerbonsApi(),
            ContentMixinModules.pathfinder(),
            CreatureMixinModules.champions(),
            ClientMixinModules.meteorShower(),
            ContentMixinModules.mineTreasure(),
            ContentMixinModules.aBelatedGift(),
            CreatureMixinModules.cagedMobs(),
            RenderMixinModules.emf(),
            RenderMixinModules.etf(),
            RenderMixinModules.subtleEffects(),
            RenderMixinModules.geckolib(),
            PlatformMixinModules.noiseBoost(),
            ClientMixinModules.compassHud("explorerscompass", "Explorer's Compass", "ExplorersCompassHudMixin"),
            ClientMixinModules.compassHud("naturescompass", "Nature's Compass", "NaturesCompassHudMixin")
    );

    private static final List<MixinModule> ALL = MixinModule.combine(BASE, LibraryMixinModules.all(),
            GameplayMixinModules.all(), RenderWorkModules.all(), StorageMixinModules.all(),
            CombatGeometryMixinModules.all(),
            List.of(SnapshotPatcher.recipes(true), YsmExpressionPatcher.expressions(false),
                    SpringStepPatcher.module(), ChickenTags.module()));
    static final Map<String, Predicate<ClassNode>> PATCHES = MixinModule.patches(ALL);

    public static List<MixinModule> all() {
        return ALL;
    }
}
