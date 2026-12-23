package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.FluidRenderTypeEventBytecodePatcher;
import io.github.stannummc.stannum.compat.CitadelPathfindingCompat;
import io.github.stannummc.stannum.engine.worldgen.FastNoiseColumnPatcher;

import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

final class CreatureMixinModules {
    private CreatureMixinModules() {}

    static MixinModule citadel() {
        String proxy = "com.github.alexthe666.citadel.ClientProxy";
        String advBox = "com.github.alexthe666.citadel.client.model.AdvancedModelBox";
        String tabula = "com.github.alexthe666.citadel.client.model.TabulaModel";

        return MixinModule.forMod("citadel", "citadel", "Citadel", "citadel")
                .anchors(proxy, advBox, tabula)
                .mixin("CitadelWorldOpenMixin", p ->
                        p.methodCalls(proxy, "onOpenGui",
                                "(Lnet/neoforged/neoforge/client/event/ScreenEvent$Opening;)V",
                                "it/unimi/dsi/fastutil/booleans/BooleanConsumer", "accept", "(Z)V"))
                .mixin("CitadelTabulaModelMixin", "stannum.citadelFastTabulaLookup", p ->
                        p.hasField(tabula, "cubes", "Ljava/util/Map;")
                                && p.hasField(tabula, "identifierMap", "Ljava/util/Map;")
                                && p.hasField(tabula, "rootBoxes", "Ljava/util/List;")
                                && p.hasMethod(tabula, "<init>",
                                "(Lcom/github/alexthe666/citadel/client/model/container/TabulaModelContainer;"
                                        + "Lcom/github/alexthe666/citadel/client/model/ITabulaModelAnimator;)V")
                                && p.hasMethod(tabula, "parts", "()Ljava/lang/Iterable;"))
                .mixin("CitadelPathJobAllocMixin", "stannum.citadelFastPathfinding",
                        CitadelPathfindingCompat::isCompatible)
                .group(List.of("CitadelModelBoxMixin",
                        "CitadelAdvancedModelBoxMixin",
                        "CitadelBasicModelPartMixin"),
                        "stannum.citadelFastBoxes", p ->
                        matchesBody(p, "com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils$ModelBox", "<init>",
                                        "fa6fd54a2750b2fc8f00f327bc6fa7b7f619eff6cb74dedb534c0f0f70ad0dde")
                                && matchesBody(p, "com.github.alexthe666.citadel.client.model.AdvancedModelBox", "doRender",
                                        "e16e16b221f52ff43418bfc4676c04955dafc30cf72b6d618296379b479244df")
                                && matchesBody(p, "com.github.alexthe666.citadel.client.model.basic.BasicModelPart$ModelBox", "<init>",
                                        "d7ba2e76e7ca6648f179adb479580660e734d2baa2535349a9810831ef9af5d7")
                                && matchesBody(p, "com.github.alexthe666.citadel.client.model.basic.BasicModelPart", "doRender",
                                        "f9e06f5c56f2cf5c5515f994edbd5c9e73b24ce99a29036ab82e16fd6806f1ac")
                                && matchesBody(p, "com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils$TexturedQuad", "<init>",
                                        "6634f2479fe5b609bdd02f9b7c24a9c46b3b870f9175e63a3cfd3a1afcdebbc1")
                                && matchesBody(p, "com.github.alexthe666.citadel.client.model.basic.BasicModelPart$TexturedQuad", "<init>",
                                        "3872907c1d2b0cd325ec8c99ce2cd662e039e0265a3bba7c57cfe7756ab75727"))
                .mixin("CitadelFluidRenderTypeHookMixin", FluidRenderTypeEventBytecodePatcher.PROPERTY,
                        FluidRenderTypeEventBytecodePatcher::isCitadelCompatible)
                .build();
    }

    static MixinModule mowziesMobs() {
        return MixinModule.forMod("mowziesmobs", "mowziesmobs", "Mowzie's Mobs", "mowziesmobs")
                .anchors(FastNoiseColumnPatcher.TARGET, TamedAvoidGoalPatcher.TARGET)
                .serverGroup(List.of("WroughtnautColumnMixin"), "stannum.mowzieNoiseColumns", FastNoiseColumnPatcher::matches)
                .serverGroup(List.of("TamedAvoidGoalMixin"), "stannum.mowzieTamedAvoidGoal", TamedAvoidGoalPatcher::matches)
                .group(List.of("LlibraryModelBoxMixin",
                        "LlibraryAdvancedModelRendererMixin",
                        "LlibraryBasicModelRendererMixin"),
                        "stannum.llibraryFastBoxes", p ->
                        matchesBody(p, "com.ilexiconn.llibrary.client.model.tools.AdvancedModelRenderer$ModelBox", "<init>,render",
                                        "ab2829b7982d33f2b1acf618b648b31409a7adf08c31cae4bc98f693d306ad9d")
                                && matchesBody(p, "com.ilexiconn.llibrary.client.model.tools.AdvancedModelRenderer", "doRender",
                                        "9692d07eedff8c1b0cd5c3282b8b96aa56cea95341f6d71393e1de65a4f6baf2")
                                && matchesBody(p, "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer$ModelBox", "<init>",
                                        "140ad8629a4d9906b20c618d8c4cbdb4ebbe25c1e5d6abf40edfc2e39339f0f2")
                                && matchesBody(p, "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer", "doRender",
                                        "40f5123bb05cdbad6ebdf0ef8882fd60ef12a9c046f003881e61af43b61f2cba")
                                && matchesBody(p, "com.ilexiconn.llibrary.client.model.tools.AdvancedModelRenderer$TexturedQuad", "<init>",
                                        "f5e2c1be13636f11675684cfc4b37e05636d53f540ea0d388437c3a1474405ad")
                                && matchesBody(p, "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer$TexturedQuad", "<init>",
                                        "52a6447cc0f2b1f8c6b21453ac0b8ce10a0044e6ee2e62ebe3d766ae5ec8a1ea"))
                .build();
    }

    static MixinModule lionfishApi() {
        String basicPart = "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart";
        String advBox = "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox";
        String entityMixin = "com.github.L_Ender.lionfishapi.mixin.EntityMixin";

        return MixinModule.forMod("lionfishapi", "lionfishapi", "LionfishAPI", "lionfishapi")
                .anchors(advBox, basicPart, entityMixin)
                .mixin("LionfishEntityFluidMixin", "stannum.lionfishFastFluid", p ->
                        p.hasClass("com.github.L_Ender.lionfishapi.server.event.StandOnFluidEvent")
                                && p.hasMethod(entityMixin, "fluidCollision",
                                "(Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;"))
                .group(List.of("LionfishModelBoxMixin",
                        "LionfishAdvancedModelBoxMixin",
                        "LionfishBasicModelPartMixin"),
                        "stannum.lionfishFastBoxes", p ->
                        matchesBody(p, "com.github.L_Ender.lionfishapi.client.model.tools.LionfishModelRenderUtils$ModelBox", "<init>",
                                        "a86631ea780ec1b3a074100dc53b114414288f39d8db6a46f3b5115bd5b53949")
                                && matchesBody(p, "com.github.L_Ender.lionfishapi.client.model.tools.AdvancedModelBox", "doRender",
                                        "4205826e3cca754b6ea976a7e7b9e418aceb3bb9c2bfbf69b7412a3e3e99c5b4")
                                && matchesBody(p, "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart$ModelBox", "<init>",
                                        "6648c9cc6615286dca2233b62ef9127d2565c78460d0b818236dca002c5fc39a")
                                && matchesBody(p, "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart", "doRender",
                                        "2855419d51144d607ce1e8d55deb27a10e6757e69628678afb7e622ced2ffc90")
                                && matchesBody(p, "com.github.L_Ender.lionfishapi.client.model.tools.LionfishModelRenderUtils$TexturedQuad", "<init>",
                                        "f4c664757445528d088a6a5f4bc9c454b5d40cf4d486d8fca9acd96ff144b6cd")
                                && matchesBody(p, "com.github.L_Ender.lionfishapi.client.model.tools.BasicModelPart$TexturedQuad", "<init>",
                                        "975bd83dfe3b9fc4e78977ca4c890342d54ee9c0b6a58332be38af9e70e19b0d"))
                .mixin("LionfishFluidRenderTypeHookMixin", FluidRenderTypeEventBytecodePatcher.PROPERTY,
                        FluidRenderTypeEventBytecodePatcher::isLionfishCompatible)
                .build();
    }

    static MixinModule cataclysm() {
        return MixinModule.forMod("cataclysm", "cataclysm", "L'Ender's Cataclysm", "cataclysm")
                .anchors("com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity")
                .group(List.of("CataclysmVoidForgeMixin"),
                        "stannum.cataclysmFastVoidForge", p ->
                        matchesBody(p, "com.github.L_Ender.cataclysm.items.Void_forge", "spawnFangs,useOn",
                                        "90d42c8f728d6994978d76f6fd26a0b841abe780c13e29f9ff6f9a4941b8dfed"))
                .group(List.of("CataclysmVoidRuneMixin"),
                        "stannum.cataclysmFastVoidRune", p ->
                        matchesBody(p, "com.github.L_Ender.cataclysm.entity.projectile.Void_Rune_Entity", "tick,handleEntityEvent,damage",
                                        "7647b470b1b43d05d6d06dfa447b44b4acf4273dabb81a9db50ef09042a79624"))
                .group(List.of("CataclysmScreenShakeTrackerMixin",
                        "CataclysmScreenShakeCameraMixin"),
                        "stannum.cataclysmScreenShakeIndex", p ->
                        p.hasMethod("net.minecraft.world.entity.Entity", "onAddedToLevel", "()V")
                                && p.hasMethod("net.minecraft.world.entity.Entity", "onRemovedFromLevel", "()V")
                                && matchesBody(p, "com.github.L_Ender.cataclysm.client.event.ClientEvent", "onCameraSetup",
                                        "9a279203b7611cd441f1c250faa3a2b6b63872e943b4cac473b934739e01d974")
                                && matchesBody(p, "com.github.L_Ender.cataclysm.entity.effect.ScreenShake_Entity", "getShakeAmount",
                                        "5fd0509143ed020ce5c8b94e8cd9a8c1196728ebb59a6170f184942d0966d9cd"))
                .group(List.of("CataclysmRenderPropertiesMixin"),
                        "stannum.cataclysmFastItemRenderer", p ->
                        matchesBody(p, "com.github.L_Ender.cataclysm.client.render.item.CMItemRenderProperties", "getCustomRenderer",
                                        "c66d8a4b6358b8fcddfd37d381dbe7f1f8a5b838b36e9c9eb64a26ba503cf416")
                                && matchesBody(p, "com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer", "<init>",
                                        "d7fab7baba6fe2d7669baa6126603187b8f6f519e78c76c0cae799d4b5149ae0"))
                .group(List.of("CataclysmItemRendererMixin"),
                        "stannum.cataclysmFastItemRenderer", p ->
                        matchesBody(p, "com.github.L_Ender.cataclysm.client.render.CMItemstackRenderer", "renderByItem",
                                        "e2dd76c7554e46df2b7814454ce46b283dab9c2b0730da5a0af2b90d562c2efa"))
                .build();
    }

    static MixinModule bossesOfMassDestruction() {
        return MixinModule.forMod("bosses_of_mass_destruction", "bomd", "Bosses of Mass Destruction", "bosses_of_mass_destruction")
                .anchors("com.cerbon.bosses_of_mass_destruction.block.custom.MobWardBlock")
                .serverGroup(List.of("BmdChunkBlockCacheMixin",
                        "BmdMobWardMixin"),
                        "stannum.bmdMobWardScan", p ->
                        BmdMobWardPatcher.matches(p)
                                && matchesBody(p, "com.cerbon.bosses_of_mass_destruction.capability.ChunkBlockCache", "getBlocksFromChunk",
                                        "e98f443750541caf3e9ca5172247f6a05cbead16100318786b82752f389bd1c2")
                                && matchesBody(p, "com.cerbon.bosses_of_mass_destruction.block.custom.MobWardBlock", "lambda$canSpawn$1",
                                        "f3dbd6b5699d764e33c9e55d8a6ee027587efdb2faa59abae1fd953404294d03"))
                .build();
    }
}
