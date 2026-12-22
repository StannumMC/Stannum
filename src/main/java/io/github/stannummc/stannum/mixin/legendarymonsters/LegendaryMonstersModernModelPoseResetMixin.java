package io.github.stannummc.stannum.mixin.legendarymonsters;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** 2.2.4's relocated models. The live traversal extension still verifies each method before rewriting. */
@Pseudo
@Mixin(targets = {
        "net.miauczel.legendary_monsters.entity.client.Model.AmbusherModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Ancient_GuardianModel",
        "net.miauczel.legendary_monsters.entity.client.Model.AnnihilationPursuerModel",
        "net.miauczel.legendary_monsters.entity.client.Model.BeheadedKnightModel",
        "net.miauczel.legendary_monsters.entity.client.Model.BlockEntity.SomberTrapdoorModel",
        "net.miauczel.legendary_monsters.entity.client.Model.BomberModel",
        "net.miauczel.legendary_monsters.entity.client.Model.ChoruslingModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Cloud_GolemModel",
        "net.miauczel.legendary_monsters.entity.client.Model.DuneSentinelModel",
        "net.miauczel.legendary_monsters.entity.client.Model.EndersentModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FHauntedGuardModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FLivingArmorModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FlameDrifterModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FlamebornGuardModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FlamebornWarriorModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FracturedApostleModel",
        "net.miauczel.legendary_monsters.entity.client.Model.FracturedModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Frostbitten_GolemModel",
        "net.miauczel.legendary_monsters.entity.client.Model.HauntedGuardModel",
        "net.miauczel.legendary_monsters.entity.client.Model.HoveringHurricaneModel",
        "net.miauczel.legendary_monsters.entity.client.Model.IceSpikeModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Lava_eaterModel",
        "net.miauczel.legendary_monsters.entity.client.Model.LivingArmorModel",
        "net.miauczel.legendary_monsters.entity.client.Model.MossyGolemModel",
        "net.miauczel.legendary_monsters.entity.client.Model.NewPossessedPaladinModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Overgrown_colossusModel",
        "net.miauczel.legendary_monsters.entity.client.Model.PosessedPaladinModel",
        "net.miauczel.legendary_monsters.entity.client.Model.ResurrectedKnightModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Shulker_MimicModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Shulker_MimicOldModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SkeletosaurusModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SkeloraptorModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SoulBladeFallingModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SoulBladeUndergroundModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SoulBladeUndergroundModelOld",
        "net.miauczel.legendary_monsters.entity.client.Model.SoulHandModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SoulShieldModel",
        "net.miauczel.legendary_monsters.entity.client.Model.SpikebugModel",
        "net.miauczel.legendary_monsters.entity.client.Model.StratlingModel",
        "net.miauczel.legendary_monsters.entity.client.Model.TheObliteratorArmedCloneModel",
        "net.miauczel.legendary_monsters.entity.client.Model.TheObliteratorCloneModel",
        "net.miauczel.legendary_monsters.entity.client.Model.TheObliteratorModel",
        "net.miauczel.legendary_monsters.entity.client.Model.TornadoModel",
        "net.miauczel.legendary_monsters.entity.client.Model.WanderingEyeModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Warped_FungussusModel",
        "net.miauczel.legendary_monsters.entity.client.Model.Withered_AbominationModel"
}, remap = false)
abstract class LegendaryMonstersModernModelPoseResetMixin {}
