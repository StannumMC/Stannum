package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.guard.PortContracts;

import org.objectweb.asm.tree.ClassNode;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** The order here is also the order used for compatibility checks and Mixin registration. */
public final class MixinModules {
    static final String MOD_METADATA = "META-INF/neoforge.mods.toml";

    private MixinModules() {}

    private static final List<MixinModule> BASE = List.of(
            PlatformMixinModules.minecraft(),
            GoetyMixinModules.goety(),
            GoetyMixinModules.goetyCataclysm(),
            CreatureMixinModules.cataclysm(),
            RenderMixinModules.etf(),
            ContentMixinModules.refinedStorage(),
            ContentMixinModules.meteorShower(),
            CreatureMixinModules.bossesOfMassDestruction(),
            ContentMixinModules.slashBlade(),
            ContentMixinModules.shetiphian(),
            RenderMixinModules.physicsMod(),
            ContentMixinModules.lrTactical(),
            ContentMixinModules.flib(),
            ContentMixinModules.ironsCauldron(),
            ContentMixinModules.mineTreasure(),
            ContentMixinModules.relics(),
            RenderMixinModules.irisTerrain(),
            PlatformMixinModules.modernfix(),
            PlatformMixinModules.noiseBoost(),
            RenderMixinModules.embeddium(),
            RenderMixinModules.geckolib(),
            ClientMixinModules.xaero(),
            ClientMixinModules.shoulderSurfing(),
            ClientMixinModules.eclipticSeasons(),
            VehicleMixinModules.superbWarfare(),
            ClientMixinModules.xaeroMinimap(),
            CreatureMixinModules.citadel(),
            CreatureMixinModules.mowziesMobs(),
            CreatureMixinModules.lionfishApi(),
            ContentMixinModules.ironFurnaces(),
            ContentMixinModules.butchery(),
            ContentMixinModules.zetter(),
            ContentMixinModules.aBelatedGift(),
            ContentMixinModules.maid(),
            TacZMixinModules.tacz(),
            VehicleMixinModules.simpleBedrockModel()
    );

    private static final List<MixinModule> ALL = MixinModule.combine(BASE, LibraryMixinModules.all(),
            RenderWorkModules.all(), StorageMixinModules.all(), EquipmentMixinModules.all(),
            CombatGeometryMixinModules.all(), SodiumAddonModules.all(),
            List.of(SnapshotPatcher.recipes(false), YsmExpressionPatcher.expressions(true),
                    SpringStepPatcher.module(), TwilightWeather.module()));
    static final Map<String, Predicate<ClassNode>> PATCHES = MixinModule.patches(ALL);

    public static List<MixinModule> all() {
        return ALL;
    }

    static boolean matchesBody(BytecodeProbe probe, String name, String methods, String expected) {
        var node = probe.findClass(name);
        if (node == null) return false;
        var contract = new PortContracts.Contract(name, methods, "");
        return probe.checked(expected.equals(PortContracts.fingerprint(contract, node)), name + "." + methods);
    }
}
