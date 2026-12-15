package io.github.stannummc.stannum.mixin.cataclysm;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "com.github.L_Ender.cataclysm.client.model.entity.Ancient_Remnant_Rework_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Aptrgangr_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Ceraunus_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Cindaria_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Clawdian_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Draugr_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Elemental_Spear_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Elite_Draugr_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Hippocamtus_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Ignited_Berserker_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Kobolediator_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Maledictus_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Netherite_Ministrosity_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Netherite_Monstrosity_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Royal_Draugr_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Scylla_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Storm_Serpent_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Symbiocto_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.The_Prowler_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Urchinkin_Model",
        "com.github.L_Ender.cataclysm.client.model.entity.Wave_Model"
}, remap = false)
abstract class ModelPoseResetCataclysmMixin {}
