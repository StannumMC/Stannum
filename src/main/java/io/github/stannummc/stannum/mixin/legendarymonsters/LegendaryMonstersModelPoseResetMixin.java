package io.github.stannummc.stannum.mixin.legendarymonsters;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "net.miauczel.legendary_monsters.entity.client.AmbusherModel",
        "net.miauczel.legendary_monsters.entity.client.Ancient_GuardianModel",
        "net.miauczel.legendary_monsters.entity.client.BigCannonModel",
        "net.miauczel.legendary_monsters.entity.client.BomberModel",
        "net.miauczel.legendary_monsters.entity.client.ChoruslingModel",
        "net.miauczel.legendary_monsters.entity.client.Cloud_GolemModel",
        "net.miauczel.legendary_monsters.entity.client.DarkCloud_GolemModel",
        "net.miauczel.legendary_monsters.entity.client.EndersentModel",
        "net.miauczel.legendary_monsters.entity.client.FHauntedGuardModel",
        "net.miauczel.legendary_monsters.entity.client.FLivingArmorModel",
        "net.miauczel.legendary_monsters.entity.client.Frostbitten_GolemModel",
        "net.miauczel.legendary_monsters.entity.client.HauntedGuardModel",
        "net.miauczel.legendary_monsters.entity.client.HoveringHurricaneModel",
        "net.miauczel.legendary_monsters.entity.client.IceSpikeModel",
        "net.miauczel.legendary_monsters.entity.client.Lava_eaterModel",
        "net.miauczel.legendary_monsters.entity.client.LivingArmorModel",
        "net.miauczel.legendary_monsters.entity.client.MiniSkeletosaurusModel",
        "net.miauczel.legendary_monsters.entity.client.MossyGolemModel",
        "net.miauczel.legendary_monsters.entity.client.NewPossessedPaladinModel",
        "net.miauczel.legendary_monsters.entity.client.Overgrown_colossusModel",
        "net.miauczel.legendary_monsters.entity.client.PosessedPaladinModel",
        "net.miauczel.legendary_monsters.entity.client.Shulker_MimicModel",
        "net.miauczel.legendary_monsters.entity.client.Shulker_MimicOldModel",
        "net.miauczel.legendary_monsters.entity.client.SkeletosaurusModel",
        "net.miauczel.legendary_monsters.entity.client.SoulBladeFallingModel",
        "net.miauczel.legendary_monsters.entity.client.SoulBladeUndergroundModel",
        "net.miauczel.legendary_monsters.entity.client.SoulHandModel",
        "net.miauczel.legendary_monsters.entity.client.SpikebugModel",
        "net.miauczel.legendary_monsters.entity.client.StratlingModel",
        "net.miauczel.legendary_monsters.entity.client.TheWarpedOneDuplicateModel",
        "net.miauczel.legendary_monsters.entity.client.TheWarpedOneModel",
        "net.miauczel.legendary_monsters.entity.client.TornadoModel",
        "net.miauczel.legendary_monsters.entity.client.Warped_FungussusModel",
        "net.miauczel.legendary_monsters.entity.client.Withered_AbominationModel"
}, remap = false)
abstract class LegendaryMonstersModelPoseResetMixin {}
