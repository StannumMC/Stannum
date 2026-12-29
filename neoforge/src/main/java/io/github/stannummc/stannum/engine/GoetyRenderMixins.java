package io.github.stannummc.stannum.engine;

import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

final class GoetyRenderMixins {
    static void register(MixinModule.Builder module) {
        String modelCacheProp = "stannum.goetyModelCache";
        String trackerProp = "stannum.goetyEntityTracker";

        module.group(List.of(
                        "GoetyRenderTallSkullMixin",
                        "GoetyRenderRedstoneGolemSkullMixin",
                        "GoetyRenderGraveGolemSkullMixin",
                        "GoetyRenderRedstoneMonstrosityHeadMixin",
                        "GoetyRenderPlushieMixin"
                ), modelCacheProp, p ->
                        p.methodCalls("com.Polarice3.Goety.client.render.block.TallSkullBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.RedstoneGolemSkullBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.GraveGolemSkullBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.RedstoneMonstrosityHeadBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.hasMethod("com.Polarice3.Goety.client.render.block.PlushieBlockEntityRenderer",
                                "getTexture",
                                "(Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/resources/ResourceLocation;"))
                .mixin("GoetyRenderGraveMonstrosityHeadMixin", modelCacheProp, p ->
                        p.methodCalls("com.Polarice3.Goety.client.render.block.GraveMonstrosityHeadBlockEntityRenderer",
                                "renderSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.methodCalls("com.Polarice3.Goety.client.render.block.GraveMonstrosityHeadBlockEntityRenderer",
                                "renderItemSkull", null,
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;"))
                .group(List.of("GoetyRenderWearMixin", "GoetyRenderCuriosTextureMixin"), modelCacheProp, p ->
                        p.hasClass("top.theillusivec4.curios.api.client.ICurioRenderer")
                                && p.methodCalls("com.Polarice3.Goety.client.render.WearRenderer",
                                "render",
                                "(Lnet/minecraft/world/item/ItemStack;Ltop/theillusivec4/curios/api/SlotContext;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/entity/RenderLayerParent;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;IFFFFFF)V",
                                "net/minecraft/client/model/geom/EntityModelSet", "bakeLayer",
                                "(Lnet/minecraft/client/model/geom/ModelLayerLocation;)Lnet/minecraft/client/model/geom/ModelPart;")
                                && p.hasMethod("com.Polarice3.Goety.client.render.CuriosRenderer",
                                "render", "(Ljava/lang/String;)Lnet/minecraft/resources/ResourceLocation;"))
                .mixin("GoetyRenderModIsterMixin", modelCacheProp, p ->
                        p.hasMethod("com.Polarice3.Goety.client.render.block.ModISTER", "renderByItem",
                                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V")
                                && p.hasClass("com.Polarice3.Goety.common.blocks.entities.CryptChestBlockEntity")
                                && p.hasClass("com.Polarice3.Goety.common.blocks.entities.LoftyChestBlockEntity")
                                && p.hasClass("com.Polarice3.Goety.common.blocks.entities.BlackCrystalBlockEntity"))
                .mixin("GoetyRenderBrewCauldronMixin", "stannum.goetyCauldronGate", p ->
                        p.methodCallsOnce("com.Polarice3.Goety.client.render.block.BrewCauldronRenderer",
                                "render",
                                "(Lcom/Polarice3/Goety/common/blocks/entities/BrewCauldronBlockEntity;F"
                                        + "Lcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/MultiBufferSource;II)V",
                                "net/minecraft/client/Minecraft", "isPaused", "()Z"))
                .group(List.of("GoetyClientEntityTrackerMixin", "GoetyClientWightLookupMixin", "GoetyClientEventsMixin"),
                        trackerProp, p ->
                                p.hasMethod("net.minecraft.world.entity.Entity", "onAddedToLevel", "()V")
                                        && p.hasMethod("net.minecraft.world.entity.Entity", "onRemovedFromLevel", "()V")
                                        && p.hasMethod("com.Polarice3.Goety.common.entities.hostile.Wight", "findWight",
                                        "(Lnet/minecraft/world/entity/Entity;Ljava/util/function/Predicate;)"
                                                + "Lcom/Polarice3/Goety/common/entities/hostile/Wight;")
                                        && p.hasClass("com.Polarice3.Goety.common.entities.util.CameraShake")
                                        && matchesBody(p, "com.Polarice3.Goety.client.events.ClientEvents", "onSetupCamera,renderArm,renderLichHUD,onEntityTick,RenderWorldLast",
                                        "d510da021ff944f2ca7304bfde2d80fb04a4d2b95b4b6baf41345edacb55c690"))
                .mixin("GoetyParticleLightningMixin", "stannum.goetyLightningIdle", p ->
                        p.hasField("com.Polarice3.Goety.client.particles.LightningEffect", "boltEmitters", "Ljava/util/List;")
                                && p.hasMethod("com.Polarice3.Goety.client.particles.LightningEffect", "onWorldRenderLast",
                                "(Lnet/minecraft/client/Camera;FLcom/mojang/blaze3d/vertex/PoseStack;"
                                        + "Lnet/minecraft/client/renderer/RenderBuffers;)V"))
                .group(List.of("GoetyParticleBatchMixin",
                        "vanilla.ParticleEngineGoetyBatchMixin"),
                        "stannum.goetyParticleBatch", p ->
                        p.methodCallsOnce("net.minecraft.client.particle.ParticleEngine", "render",
                                "(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;F"
                                        + "Lnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
                                "com.mojang.blaze3d.vertex.BufferBuilder", "build", "()Lcom/mojang/blaze3d/vertex/MeshData;")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.WindTrailParticle", "render",
                                        "ee60421e79890f25bc9408cdae8ac380929f323ffb0e5153c2b15553bb9464e3")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.WaterStreamParticle", "render",
                                        "92ab3560ae0e9ee57767b517028dfa7ee83f18cdefca2bc8e49b4e8b7d53e7c1")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.ShootIndicatorParticle", "render",
                                        "68539a158c3f1df82674eb1c28aef2d15e843f26cd4a86a37b7547e27761c79b")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.StretchedGodRayParticle", "render",
                                        "be2d6c06baa1ec8fe0eb4be9fed6ddbe7ade24cac9f1581c36df76151232e9a4"))
                .group(List.of("GoetyParticleSmashBatchMixin",
                        "GoetyParticleSlamMixin",
                        "GoetyParticleSphereExplodeMixin"),
                        "stannum.goetyParticleBatch", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.particles.SmashParticle", "render",
                                        "3708461ec930cfcc835dc56c882247bdc0802cd4802f2cb85750789380103689")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.SlamParticle", "render",
                                        "07315f7ab5ca424b5006ee8c609b86f2f85396c3dfeb1fd6a360f6ab4ba228a9")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.SphereExplodeParticle", "render",
                                        "326fb15bfbf70b938812f9917ff0fce0dc173922b5d666614f645fec9551cb56"))
                .group(List.of("GoetyParticleGroundCircleMixin",
                        "GoetyParticleGeometryMixin",
                        "GoetyRenderTrailMixin"),
                        "stannum.goetyFastParticleMath", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.particles.GroundCircleParticle", "renderRotatedParticle,makeCornerVertex",
                                        "5082729fc020f34b22395b8eba47084fa8bacb0a04df009aadbaa7e9639aa4e6")
                                && matchesBody(p, "com.Polarice3.Goety.client.particles.GeometricParticle$Geometries", "buildBillBoardGeometry,buildFlatGeometry",
                                        "6ec4e6fad0be2c31329b8f846b01815900141bfab45106da9c90707a56689a92")
                                && matchesBody(p, "com.Polarice3.Goety.client.render.visual.TrailRenderer", "render",
                                        "975d0c581190fcaeafd4329ba12d97da9f251ea1509bd7235220ade4f152f39c"))
                .group(List.of("GoetyRenderNecroBrazierMixin"),
                        "stannum.goetyFastParticleMath", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.block.NecroBrazierRenderer", "render",
                                        "f67d4bf952a400b1a1f4f74e32648f20d167ab2444c0734a1a11e1357038700e"))
                .group(List.of("GoetyRenderArcaMixin"),
                        "stannum.goetyFastParticleMath", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.block.ArcaRenderer", "render",
                                        "0640d42fe3fa6f9522188e90c386f3f47a11555cd2d65e8758f9beb6cd36ae9b"))
                .group(List.of("GoetyRenderDarkAltarMixin"),
                        "stannum.goetyFastParticleMath", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.block.DarkAltarRenderer", "shouldRender,render",
                                        "2ee53df288690df2f85c1186c69f5a1cd81183ebbc07a17e4b6dbfc2b08d4c27"))
                .group(List.of("GoetyRenderPedestalMixin"),
                        "stannum.goetyFastParticleMath", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.block.PedestalRenderer", "render",
                                        "4e632336063c0f93cf6051cded9b2fb6f3a815a08cc490298e25e737f0cb6ecb"))
                .group(List.of("GoetyClientWandFocusCacheMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        GoetyFocusCompatibility.canCacheHands(p)
                                && matchesBody(p, "com.Polarice3.Goety.utils.WandUtil", "findFocus,findWand",
                                        "89aae6079027479681d36807610ce823f84cfe4c8384d89696120f6c16a4e815"))
                .group(List.of("GoetyClientCommandHornCacheMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.common.items.magic.CommandHorn", "getEntities",
                                        "37ab4e55e74d4146bf540f705f86064fcbf6daa7dcd07f65d8fbeeaa63b3901d"))
                .group(List.of("GoetyRenderRGEmissiveLayerMixin"),
                        "stannum.fastModelPartReset", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.layer.RGEmissiveLayer", "onlyDrawSelectedParts,resetDrawForAllParts",
                                        "689b6b4530e23b6aaf202640879e530c39040f68f4b0dbbc13ddbf71312b69d6"))
                .group(List.of("GoetyRenderSarcophagusMixin"),
                        "stannum.fastModelPartReset", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.block.SarcophagusRenderer", "render",
                                        "a475ef13fbcd50d1b37856cebb1ec9efd5ae3fce165e31d904a6cd0802a5feb9"))
                .group(List.of("GoetyRenderEnchantSwirlMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.ModRenderType", "enchantSwirl,lambda$enchantSwirl$18",
                                        "4daf01c20d9963a27c869008762fa07dda745571e351707dbca589f826f9e2f4"))
                .group(List.of("GoetyRenderEnchantLayerMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.layer.EnchantLayer", "renderEyes",
                                        "7ac89d4cd4d585091cae6c54c9bcb4963fda5e5ecda2e9417e6ad6600620a063"))
                .group(List.of("GoetyGuiRadialMenuMixin"),
                        "stannum.goetyFastParticleMath", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.gui.radial.GenericRadialMenu", "drawPieArc",
                                        "76390a302532f3219d68239c84bb47fc1934c525a3beeeafe05044af7b06bf6a"))
                .group(List.of("GoetyGuiSoulEnergyMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.gui.overlay.SoulEnergyGui", "drawHUD",
                                        "ffb9f0d08b8891428540572d27506efac0c893a3c295aac0b8e14c683887e584"))
                .group(List.of("GoetyGuiCurrentFocusMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.gui.overlay.CurrentFocusGui", "drawHUD,shouldDisplayBar",
                                        "686540cc2af6302aabdccb5b77c36883f01a176eb1956f1a011d88e41fbf5182"))
                .group(List.of("GoetyRenderHierarchicalArmorLayerMixin"),
                        "stannum.goetyRenderFrameCache", p ->
                        matchesBody(p, "com.Polarice3.Goety.client.render.layer.HierarchicalArmorLayer", "render",
                                        "bdf9e540161db8a8308c6a86320d84c199f2471043f02619ca88593c9c8edc47"));
    }
}
