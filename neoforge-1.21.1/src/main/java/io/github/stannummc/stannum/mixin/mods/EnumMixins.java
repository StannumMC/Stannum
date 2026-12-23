package io.github.stannummc.stannum.mixin.mods;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = {
        "top.theillusivec4.champions.common.command.ChampionCommand",
        "top.theillusivec4.champions.common.command.EntitySelectorArgumentType"
}, remap = false, priority = 1800)
abstract class ChampionsEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.github.alexthe666.citadel.server.tick.modifier.TickRateModifierType"
}, remap = false, priority = 1800)
abstract class CitadelEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.teamtea.eclipticseasons.common.core.crop.GreenHouseAir",
        "com.teamtea.eclipticseasons.common.game.AnimalHooks"
}, remap = false, priority = 1800)
abstract class SeasonEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "org.embeddedt.embeddium.api.vertex.attributes.CommonVertexAttribute",
        "org.embeddedt.embeddium.impl.render.vertex.serializers.generated.VertexSerializerFactory"
}, remap = false, priority = 1800)
abstract class EmbeddiumEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "traben.entity_model_features.models.animation.EMFAttachment$Type"
}, remap = false, priority = 1800)
abstract class EmfEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "traben.entity_texture_features.config.screens.skin.ETFConfigScreenSkinTool$NoseType"
}, remap = false, priority = 1800)
abstract class EtfEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.chaosthedude.explorerscompass.util.CompassState"
}, remap = false, priority = 1800)
abstract class ExplorerEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.moepus.flerovium.functions.BlockBreaking.BlockBreakingRenderer",
        "com.moepus.flerovium.functions.FastSimpleBakedModelRenderer"
}, remap = false, priority = 1800)
abstract class FleroviumEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.lothrazar.library.render.RenderResizableCuboid",
        "com.lothrazar.library.util.LevelWorldUtil",
        "com.lothrazar.library.util.PlayerClickBlockfaceUtil",
        "com.lothrazar.library.util.RenderBlockUtils"
}, remap = false, priority = 1800)
abstract class FlibEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "software.bernie.geckolib.renderer.layer.ItemArmorGeoLayer"
}, remap = false, priority = 1800)
abstract class GeckolibEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.Polarice3.Goety.common.blocks.entities.AnimatorBlockEntity",
        "com.Polarice3.Goety.common.entities.neutral.AbstractHauntedArmor",
        "com.Polarice3.Goety.utils.BlockFinder"
}, remap = false, priority = 1800)
abstract class GoetyEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase"
}, remap = false, priority = 1800)
abstract class FurnaceEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "io.redspace.ironsspellbooks.entity.mobs.keeper.KeeperAnimatedWarlockAttackGoal",
        "io.redspace.ironsspellbooks.spells.evocation.FirecrackerSpell",
        "io.redspace.ironsspellbooks.spells.evocation.WololoSpell"
}, remap = false, priority = 1800)
abstract class SpellEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "me.xjqsh.lrtactical.client.particle.SmokeCloudParticle",
        "me.xjqsh.lrtactical.item.melee.CombatData$Deserializer",
        "me.xjqsh.lrtactical.item.melee.MeleeWeaponData"
}, remap = false, priority = 1800)
abstract class LrtacticalEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.bobmowzie.mowziesmobs.server.ability.abilities.player.geomancy.SpawnBoulderAbility",
        "com.bobmowzie.mowziesmobs.server.entity.effects.geomancy.EntityBoulderSculptor",
        "com.bobmowzie.mowziesmobs.server.entity.umvuthana.MaskType"
}, remap = false, priority = 1800)
abstract class MowzieEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.chaosthedude.naturescompass.util.CompassState"
}, remap = false, priority = 1800)
abstract class NatureEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.refinedmods.refinedstorage.common.autocrafting.autocrafter.AutocrafterBlockEntity",
        "com.refinedmods.refinedstorage.common.autocrafting.autocrafter.AutocrafterConnectionStrategy",
        "com.refinedmods.refinedstorage.common.detector.DetectorConnectionStrategy",
        "com.refinedmods.refinedstorage.common.support.network.SimpleConnectionStrategy"
}, remap = false, priority = 1800)
abstract class StorageEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "shetiphian.core.common.DyeHelper",
        "shetiphian.core.common.tileentity.TileEntityExtendedRedstone"
}, remap = false, priority = 1800)
abstract class ShetiPhianEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.github.exopandora.shouldersurfing.api.client.Perspective",
        "com.github.exopandora.shouldersurfing.api.model.Perspective"
}, remap = false, priority = 1800)
abstract class ShoulderEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.BedrockGeometryBaker",
        "com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.tree.TreeBedrockModelBaker"
}, remap = false, priority = 1800)
abstract class BedrockEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "mods.flammpfeil.slashblade.entity.BladeStandEntity",
        "mods.flammpfeil.slashblade.entity.EntityDrive",
        "mods.flammpfeil.slashblade.entity.EntitySlashEffect"
}, remap = false, priority = 1800)
abstract class SlashbladeEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "einstein.subtle_effects.particle.SheepFluffParticle",
        "einstein.subtle_effects.ticking.GeyserManager"
}, remap = false, priority = 1800)
abstract class Subtle_effectsEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.atsuishio.superbwarfare.data.gun.Ammo"
}, remap = false, priority = 1800)
abstract class WarfareEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.tacz.guns.api.client.animation.gltf.ElementType",
        "com.tacz.guns.api.client.animation.statemachine.AnimationStateContext",
        "com.tacz.guns.client.model.BedrockGunModel",
        "com.tacz.guns.client.renderer.block.DisplayGunGeometry",
        "com.tacz.guns.client.renderer.external.ExternalGunAppearance",
        "com.tacz.guns.compat.jei.entry.AttachmentQueryData",
        "com.tacz.guns.item.ModernKineticGunItem",
        "com.tacz.guns.util.AttachmentDataUtils"
}, remap = false, priority = 1800)
abstract class TaCZEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.github.tartaricacid.touhoulittlemaid.block.properties.GomokuPart",
        "com.github.tartaricacid.touhoulittlemaid.client.animation.gecko.condition.ConditionArmor",
        "com.github.tartaricacid.touhoulittlemaid.client.entity.GeckoMaidEntity",
        "com.github.tartaricacid.touhoulittlemaid.entity.monster.EntityFairy",
        "com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuColor",
        "com.github.tartaricacid.touhoulittlemaid.entity.projectile.DanmakuType",
        "com.github.tartaricacid.touhoulittlemaid.util.EntityCacheUtil"
}, remap = false, priority = 1800)
abstract class MaidEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "xaero.common.minimap.waypoints.Waypoint",
        "xaero.common.minimap.write.MinimapWriter",
        "xaero.hud.minimap.compass.render.CompassRenderer",
        "xaero.hud.minimap.radar.color.RadarColor",
        "xaero.hud.minimap.waypoint.WaypointColor"
}, remap = false, priority = 1800)
abstract class XaeroEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "com.elfmcys.yesstevemodel.O000000OoooO0Ooooooo0000",
        "com.elfmcys.yesstevemodel.OO0ooo00oooOOo00o0O0OO0o",
        "com.elfmcys.yesstevemodel.Oo0OOO00o00oOOo0O0o000O0"
}, remap = false, priority = 1800)
abstract class YsmEnumsMixin {}

@Pseudo
@Mixin(targets = {
        "me.dantaeusb.zetter.network.packet.CCanvasRequestViewPacket",
        "me.dantaeusb.zetter.storage.CanvasData$CanvasCanvasDataBuilder",
        "me.dantaeusb.zetter.storage.PaintingData$PaintingDataBuilder"
}, remap = false, priority = 1800)
abstract class ZetterEnumsMixin {}
