package io.github.stannummc.stannum.mixin.citadel;

import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.github.alexthe666.citadel.client.model.ITabulaModelAnimator;
import com.github.alexthe666.citadel.client.model.TabulaModel;
import com.github.alexthe666.citadel.client.model.basic.BasicModelPart;
import com.github.alexthe666.citadel.client.model.container.TabulaModelContainer;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@Pseudo
@Mixin(value = TabulaModel.class, remap = false)
abstract class CitadelTabulaModelMixin {
    @Unique
    private static final boolean FAST_TABULA_LOOKUP = Boolean.parseBoolean(
            System.getProperty("stannum.citadelFastTabulaLookup", "true"));

    @Shadow(remap = false) protected Map<String, AdvancedModelBox> cubes;
    @Shadow(remap = false) protected Map<String, AdvancedModelBox> identifierMap;
    @Shadow(remap = false) protected List<AdvancedModelBox> rootBoxes;

    @Unique private List<BasicModelPart> stannum$partsView;

    @Inject(method = "<init>(Lcom/github/alexthe666/citadel/client/model/container/TabulaModelContainer;"
            + "Lcom/github/alexthe666/citadel/client/model/ITabulaModelAnimator;)V",
            at = @At("RETURN"))
    private void stannum$optimizeMaps(TabulaModelContainer container, ITabulaModelAnimator animator, CallbackInfo ci) {
        if (!FAST_TABULA_LOOKUP) {
            return;
        }
        if (this.cubes != null && !this.cubes.isEmpty()) {
            this.cubes = new Object2ObjectOpenHashMap<>(this.cubes, 0.5f);
        }
        if (this.identifierMap != null && !this.identifierMap.isEmpty()) {
            this.identifierMap = new Object2ObjectOpenHashMap<>(this.identifierMap, 0.5f);
        }
        if (this.rootBoxes != null) {
            @SuppressWarnings("unchecked")
            List<BasicModelPart> view = Collections.unmodifiableList((List<? extends BasicModelPart>) this.rootBoxes);
            this.stannum$partsView = view;
        }
    }

    @Inject(method = "parts()Ljava/lang/Iterable;", at = @At("HEAD"), cancellable = true)
    private void stannum$fastParts(CallbackInfoReturnable<Iterable<BasicModelPart>> cir) {
        List<BasicModelPart> view = this.stannum$partsView;
        if (view != null) {
            cir.setReturnValue(view);
        }
    }
}
