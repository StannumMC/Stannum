package io.github.stannummc.stannum.engine;

import java.util.List;
import static io.github.stannummc.stannum.engine.MixinModules.matchesBody;

final class TacZMixinModules {
    private TacZMixinModules() {}

    static MixinModule tacz() {
        String deserializer = "com.tacz.guns.client.resource.pojo.model.CubesItem$Deserializer";
        String interpolator = "com.tacz.guns.api.client.animation.interpolator.CustomInterpolator";
        String gunItem = "com.tacz.guns.item.ModernKineticGunItem";
        String gunModel = "com.tacz.guns.client.model.BedrockGunModel";
        String taczAnchor = "com.tacz.guns.client.resource.ClientAssetsManager";
        String jsonMgr = "com.tacz.guns.resource.manager.JsonDataManager";

        String geomProp = "stannum.module.tacz_geometry";
        String reloadProp = "stannum.module.tacz_legacy_reload";

        return MixinModule.forMod("tacz", "tacz", "Timeless and Classics Zero", "tacz")
                .anchors(gunItem, gunModel, taczAnchor)
                .group(List.of("TacZCubeGeometryMixin", "TacZPartPoseMixin"),
                        List.of(geomProp, "stannum.native", "stannum.nativeEntityArena",
                                "stannum.taczPackedGeometry", "stannum.taczNativeArena"), p -> {
                    String prefix = "com.tacz.guns.client.model.bedrock.";
                    String faces = "[Lcom/tacz/guns/client/model/bedrock/BedrockPolygon;";
                    String compile = "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                            + "Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V";
                    return p.hasField(prefix + "BedrockCubeBox", "polygons", faces)
                            && p.hasField(prefix + "BedrockCubePerFace", "polygons", faces)
                            && p.hasField(prefix + "BedrockPart", "cubes", "Lit/unimi/dsi/fastutil/objects/ObjectList;")
                            && p.methodCallsOnce(prefix + "BedrockPart", "compile", compile,
                            prefix + "BedrockCube", "compile", compile)
                            && p.methodCallsOnce(prefix + "BedrockCubeBox", "compile", compile,
                            "com.mojang.blaze3d.vertex.VertexConsumer", "addVertex", "(FFFIFFIIFFF)V")
                            && p.methodCallsOnce(prefix + "BedrockCubePerFace", "compile", compile,
                            "com.mojang.blaze3d.vertex.VertexConsumer", "addVertex", "(FFFIFFIIFFF)V");
                })
                .mixin("TacZCubeDeserializerMixin", geomProp, p ->
                        p.hasMethod(deserializer, "deserialize",
                                "(Lcom/google/gson/JsonElement;Ljava/lang/reflect/Type;"
                                        + "Lcom/google/gson/JsonDeserializationContext;)"
                                        + "Lcom/tacz/guns/client/resource/pojo/model/CubesItem;"))
                .mixin("TacZAnimationEndpointsMixin", List.of(geomProp, "stannum.taczFastEndpoints"), p ->
                        p.hasField(interpolator, "content",
                                "Lcom/tacz/guns/api/client/animation/AnimationChannelContent;")
                                && p.hasMethod(interpolator, "getValue", "(IZ)[F")
                                && p.hasMethod(interpolator, "getAsQuaternion", "(IZ)[F")
                                && p.hasMethod(interpolator, "getAsThreeAxis", null)
                                && p.hasMethod(interpolator, "doSphericalLinear", null)
                                && p.hasMethod(interpolator, "doSphericalSquad", null))
                .mixin("TacZModelReloadMixin", List.of(reloadProp, "stannum.taczStreamModels"), p ->
                        p.hasClass(taczAnchor)
                                && p.hasClass("com.tacz.guns.client.resource.pojo.model.BedrockModelPOJO")
                                && p.hasClass("com.tacz.guns.client.resource.pojo.animation.bedrock.BedrockAnimationFile")
                                && p.hasField(jsonMgr, "dataClass", "Ljava/lang/Class;")
                                && p.hasField(jsonMgr, "gson", "Lcom/google/gson/Gson;")
                                && p.hasField(jsonMgr, "fileToIdConverter",
                                "Lnet/minecraft/resources/FileToIdConverter;")
                                && p.hasField(jsonMgr, "dataMap", "Ljava/util/Map;")
                                && p.hasMethod(jsonMgr, "parseJson", "(Lcom/google/gson/JsonElement;)Ljava/lang/Object;")
                                && p.hasMethod(jsonMgr, "prepare",
                                "(Lnet/minecraft/server/packs/resources/ResourceManager;"
                                        + "Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/lang/Object;")
                                && p.hasMethod(jsonMgr, "apply",
                                "(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;"
                                        + "Lnet/minecraft/util/profiling/ProfilerFiller;)V"))
                .group(List.of("TacZGunDataAccessorMixin",
                        "TacZAttachmentDataAccessorMixin"),
                        "stannum.module.tacz_render_cache", p ->
                        matchesBody(p, "com.tacz.guns.api.item.nbt.GunItemDataAccessor", "getGunId,getGunDisplayId,getAttachmentTag,getAttachmentId",
                                        "2b51acfde3acf6091d52d7266dadabff2533261d364c854a486a7fc9f219c55d")
                                && matchesBody(p, "com.tacz.guns.api.item.nbt.AttachmentItemDataAccessor", "getAttachmentId,getAttachmentIdFromTag,getSkinId,getLaserColor",
                                        "611124e8e87b84dd860461ec9b738f581f9482619d6aaba45e27969fc9795ee3")
                                && matchesBody(p, "com.tacz.guns.item.ModernKineticGunItem", "<init>",
                                        "2f9d8b8254fefbe7a112993beaa5c096755ced29c161895d613e5944d96f0cac")
                                && matchesBody(p, "com.tacz.guns.item.AttachmentItem", "<init>",
                                        "4d19ae4477c8013cf87d3f6bd92c48ff5c3f247c4001bce86adf98d2025dbc6e"))
                .group(List.of("TacZGunModelRenderMixin",
                        "TacZStencilHelperMixin"),
                        "stannum.module.tacz_render_cache", p ->
                        matchesBody(p, "com.tacz.guns.client.model.BedrockGunModel", "render,lambda$render$28",
                                        "ad52975abb12abca3afad7bbaf9dcf4bcb5e337dbf59b09c34e6e1a9dd62074d")
                                && matchesBody(p, "com.tacz.guns.util.RenderHelper", "enableItemEntityStencilTest,disableItemEntityStencilTest",
                                        "2dc002ae09004c73ae649f5278e9c650daa4c954623ebfef26944acc8aa31bb4")
                                && matchesBody(p, "com.tacz.guns.api.item.attachment.AttachmentType", "<clinit>",
                                        "acb6902a6ef630a7a866796a15edc1f38386b6494eddad08a4ab2e58cb650b19")
                                && matchesBody(p, "com.tacz.guns.api.item.nbt.GunItemDataAccessor", "getAttachment",
                                        "3eace17dd81c7c14c8115d654c02b59b286a8d9759b3289829e2fd0f4e0e528a"))
                .group(List.of("TacZHotbarPrewarmMixin"),
                        "stannum.module.tacz_render_cache", p ->
                        p.hasMethod("com.tacz.guns.client.resource.index.ClientAttachmentIndex", "warmUp", "()V")
                                && matchesBody(p, "com.tacz.guns.client.event.TickAnimationEvent", "tickAnimation",
                                        "e4095efa3d90ce7b36d03c38e65e07718df7c0780966c92c1596350c8306400a")
                                && matchesBody(p, "com.tacz.guns.client.resource.GunDisplayInstance", "warmUpModel,warmUpLod,warmUpRuntime",
                                        "387d9f00c166ce4b47128d2b30ec31a7508397e2913598668d95303320987510"))
                .group(List.of("TacZPartTraversalMixin",
                        "TacZFirstPersonBufferMixin"),
                        geomProp, p ->
                        matchesBody(p, "com.tacz.guns.client.renderer.item.GunItemRendererWrapper", "renderFirstPerson",
                                        "b29564af3e9a63a9724d9a6264f65d96757e5b725e0c419804faf721882f72b0")
                                && matchesBody(p, "com.tacz.guns.client.model.bedrock.BedrockPart", "render,translateAndRotateAndScale",
                                        "226282737f1f318d85720fa22d6ccc6e8f57be0a2b4b7de55fe57faa03a82225")
                                && matchesBody(p, "com.tacz.guns.client.model.FunctionalBedrockPart", "render",
                                        "6c77ceb0644840c0521c142fe59459c5fc0a91cd31ccb1738cbb49a1af67ddac"))
                .group(List.of("TacZDisplayAccess",
                        "TacZSoundManagerAccess",
                        "TacZSoundEngineAccess"),
                        List.of("stannum.module.tacz_render_cache", "stannum.taczHotbarPrewarm", "stannum.taczLazyAudio"), p ->
                        p.hasField("net.minecraft.client.sounds.SoundManager", "soundEngine", "Lnet/minecraft/client/sounds/SoundEngine;")
                                && p.hasField("net.minecraft.client.sounds.SoundEngine", "soundBuffers", "Lnet/minecraft/client/sounds/SoundBufferLibrary;")
                                && p.hasMethod("net.minecraft.client.sounds.SoundBufferLibrary", "getCompleteBuffer",
                                        "(Lnet/minecraft/resources/ResourceLocation;)Ljava/util/concurrent/CompletableFuture;")
                                && matchesBody(p, "com.tacz.guns.client.sound.GunSoundInstance", "resolve",
                                        "0fe5b40887db8f8728c73bab6341eab8ddfe254edc99d2392d500435b19cfd88")
                                && matchesBody(p, "com.tacz.guns.client.resource.GunDisplayInstance", "getSounds",
                                        "7305b6d878ee71541a7545f886807d152145ca1b52ebbf266651f226a6f5ebd0")
                                && matchesBody(p, "com.tacz.guns.client.resource.index.ClientAttachmentIndex", "getSounds",
                                        "a9cae99d205c6d6b8cebc48af8318b4f6ddf1ac541c408ae7927b8104ac53172"))
                .build();
    }
}
