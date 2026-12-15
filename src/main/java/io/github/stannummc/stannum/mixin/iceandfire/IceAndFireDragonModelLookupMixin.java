package io.github.stannummc.stannum.mixin.iceandfire;

import com.github.alexthe666.citadel.client.model.TabulaModel;
import io.github.stannummc.stannum.resources.DragonModelLookupCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.github.alexthe666.iceandfire.client.model.util.DragonAnimationsLibrary", remap = false)
abstract class IceAndFireDragonModelLookupMixin {
    @Inject(method = "getModel(Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonPoses;"
            + "Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonModelTypes;)"
            + "Lcom/github/alexthe666/citadel/client/model/TabulaModel;",
            at = @At("HEAD"), cancellable = true, require = 0)
    private static void stannum$getCachedModel(@Coerce Object pose, @Coerce Object modelType,
                                               CallbackInfoReturnable<TabulaModel> cir) {
        if (!DragonModelLookupCache.ENABLED) {
            return;
        }
        TabulaModel cached = DragonModelLookupCache.get(pose, modelType);
        if (cached != null) {
            cir.setReturnValue(cached);
        }
    }

    @Inject(method = "getModel(Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonPoses;"
            + "Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonModelTypes;)"
            + "Lcom/github/alexthe666/citadel/client/model/TabulaModel;",
            at = @At("RETURN"), require = 0)
    private static void stannum$storeCachedModel(@Coerce Object pose, @Coerce Object modelType,
                                                 CallbackInfoReturnable<TabulaModel> cir) {
        if (DragonModelLookupCache.ENABLED) {
            TabulaModel model = cir.getReturnValue();
            if (model != null) {
                DragonModelLookupCache.put(pose, modelType, model);
            }
        }
    }

    @Inject(method = {
            "registerSingle(Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonPoses;"
                    + "Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonModelTypes;"
                    + "Ljava/lang/String;)V",
            "registerReference(Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonPoses;"
                    + "Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonModelTypes;"
                    + "Lcom/github/alexthe666/iceandfire/client/model/util/IEnumDragonModelTypes;)V"
    }, at = @At("RETURN"), require = 0)
    private static void stannum$invalidateOnRegister(CallbackInfo ci) {
        DragonModelLookupCache.clear();
    }
}
