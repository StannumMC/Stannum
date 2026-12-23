package io.github.stannummc.stannum.engine;

final class GoetyMixinModules {
    static final String SOUL_ENERGY_HELPER = "com.Polarice3.Goety.utils.SEHelper";

    private GoetyMixinModules() {}

    static MixinModule goety() {
        MixinModule.Builder module = MixinModule.forMod("goety", "goety", "Goety", "goety")
                .anchors("com.Polarice3.Goety.Goety", SOUL_ENERGY_HELPER);
        GoetyRenderMixins.register(module);
        GoetyEventMixins.register(module);
        GoetyEntityMixins.register(module);
        return module.build();
    }

    static MixinModule goetyCataclysm() {
        String enderSkullRenderer = "com.Polarice3.goety_cataclysm.client.render.block.EnderGolemSkullBlockEntityRenderer";
        String nmHeadRenderer = "com.Polarice3.goety_cataclysm.client.render.block.NMHeadBlockEntityRenderer";
        String nmHeadModel = "com.Polarice3.goety_cataclysm.client.render.model.NMHeadModel";
        String gcBlockLayer = "com.Polarice3.goety_cataclysm.client.render.block.GCBlockLayer";
        String witherMissile = "com.Polarice3.goety_cataclysm.common.entities.projectiles.WitherHomingMissile";
        String monstrosity = "com.Polarice3.goety_cataclysm.common.entities.ally.golem.NetheriteMonstrosityServant";
        String abyssOrb = "com.Polarice3.goety_cataclysm.common.entities.projectiles.AbyssOrb";
        String stormSerpent = "com.Polarice3.goety_cataclysm.common.entities.projectiles.StormSerpent";
        String abyssMark = "com.Polarice3.goety_cataclysm.common.entities.util.AbyssMark";
        String voidVortex = "com.Polarice3.goety_cataclysm.common.entities.projectiles.VoidVortex";
        String abyssPortal = "com.Polarice3.goety_cataclysm.common.entities.util.AbyssPortal";
        String dimensionalRift = "com.Polarice3.goety_cataclysm.common.entities.util.DimensionalRift";

        String renderSkullDesc = "(Lnet/minecraft/core/Direction;FLcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V";
        String renderItemSkullDesc = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;F"
                + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V";

        return MixinModule.forMod("goety_cataclysm", "goetycataclysm", "Goety Cataclysm", "goety_cataclysm")
                .anchors("com.Polarice3.goety_cataclysm.GoetyCataclysm", witherMissile)
                .mixin("GoetyCataclysmEnderSkullRendererMixin", "stannum.goetyCataclysmSkullCache", p ->
                        p.hasField(enderSkullRenderer, "TEXTURE", "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod(enderSkullRenderer, "renderSkull", renderSkullDesc)
                                && p.hasMethod(enderSkullRenderer, "renderItemSkull", renderItemSkullDesc)
                                && p.hasClass("com.Polarice3.Goety.client.render.model.RedstoneGolemSkullModel")
                                && p.hasField("com.Polarice3.Goety.client.render.block.ModBlockLayer",
                                "REDSTONE_GOLEM_SKULL", "Lnet/minecraft/client/model/geom/ModelLayerLocation;"))
                .mixin("GoetyCataclysmNmHeadRendererMixin", "stannum.goetyCataclysmSkullCache", p ->
                        p.hasField(nmHeadRenderer, "ORIGINAL", "Lnet/minecraft/resources/ResourceLocation;")
                                && p.hasMethod(nmHeadRenderer, "renderSkull", renderSkullDesc)
                                && p.hasMethod(nmHeadRenderer, "renderItemSkull", renderItemSkullDesc)
                                && p.hasMethod(nmHeadModel, "<init>", "(Lnet/minecraft/client/model/geom/ModelPart;)V")
                                && p.hasField(gcBlockLayer, "NM_HEAD",
                                "Lnet/minecraft/client/model/geom/ModelLayerLocation;"))
                .mixin("GoetyCataclysmWitherMissileMixin", "stannum.goetyCataclysmWitherMissile", p ->
                        p.hasField(witherMissile, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(witherMissile, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(witherMissile, "tick", "()V")
                                && p.hasMethod(witherMissile, "canHitEntity", "(Lnet/minecraft/world/entity/Entity;)Z"))
                .mixin("GoetyCataclysmMonstrosityPacketMixin", "stannum.goetyCataclysmMonstrosityPackets", p ->
                        p.hasMethod(monstrosity, "tick", "()V")
                                && p.hasMethod(monstrosity, "handleEntityEvent", "(B)V"))
                .mixin("GoetyCataclysmAbyssOrbMixin", "stannum.goetyCataclysmProjectileScans", p ->
                        p.hasField(abyssOrb, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(abyssOrb, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(abyssOrb, "tick", "()V"))
                .mixin("GoetyCataclysmStormSerpentMixin", "stannum.goetyCataclysmProjectileScans", p ->
                        p.hasField(stormSerpent, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(stormSerpent, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(stormSerpent, "tick", "()V"))
                .mixin("GoetyCataclysmAbyssMarkMixin", "stannum.goetyCataclysmProjectileScans", p ->
                        p.hasField(abyssMark, "finalTarget", "Lnet/minecraft/world/entity/Entity;")
                                && p.hasField(abyssMark, "targetId", "Ljava/util/UUID;")
                                && p.hasMethod(abyssMark, "tick", "()V")
                                && p.hasMethod(abyssMark, "getLifespan", "()I")
                                && p.hasMethod(abyssMark, "setLifespan", "(I)V"))
                .mixin("GoetyCataclysmLifespanSyncMixin", "stannum.goetyCataclysmLifespanSync", p ->
                        p.hasMethod(voidVortex, "getLifespan", "()I")
                                && p.hasMethod(voidVortex, "setLifespan", "(I)V")
                                && p.hasMethod(abyssPortal, "getLifespan", "()I")
                                && p.hasMethod(abyssPortal, "setLifespan", "(I)V"))
                .mixin("GoetyCataclysmDimensionalRiftMixin", "stannum.goetyCataclysmLifespanSync", p ->
                        p.hasMethod(dimensionalRift, "getLifespan", "()I")
                                && p.hasMethod(dimensionalRift, "setLifespan", "(I)V"))
                .build();
    }
}
