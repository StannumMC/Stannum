package io.github.stannummc.stannum.mixin.mowziesmobs;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.ilexiconn.llibrary.client.model.tools.BasicModelRenderer", remap = false)
abstract class LlibraryBasicModelRendererMixin {
    @Shadow @Final public ObjectList<?> cubeList;
    @Unique private PackedCitadelGeometry stannum$geometry;

    @Inject(method = "doRender", at = @At("HEAD"), cancellable = true)
    private void stannum$drawBoxes(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int color,
                                   CallbackInfo callback) {
        if (cubeList.isEmpty()) return;
        if (stannum$geometry == null) stannum$geometry = new PackedCitadelGeometry();
        if (stannum$geometry.draw(cubeList, pose, consumer, light, overlay, color, false)) callback.cancel();
    }
}
