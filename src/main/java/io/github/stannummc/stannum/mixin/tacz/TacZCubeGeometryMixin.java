package io.github.stannummc.stannum.mixin.tacz;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockCubePerFace;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import io.github.stannummc.stannum.compat.tacz.TacZDirectVertices;
import io.github.stannummc.stannum.resources.PackedTacZGeometry;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = {BedrockCubeBox.class, BedrockCubePerFace.class}, remap = false)
abstract class TacZCubeGeometryMixin implements PackedTacZGeometry.Holder {
    @Shadow(remap = false) @Final @Mutable private BedrockPolygon[] polygons;
    @Unique private float[] stannum$geometry;

    @Override
    public float[] stannum$packedGeometry() {
        return stannum$useOriginalPolygons(false) ? null : stannum$geometry;
    }

    // The engine wires this to Arcana's actual surface state when its mixin was merged.
    @Unique
    private boolean stannum$useOriginalPolygons(boolean binding) {
        return false;
    }

    @Inject(method = "<init>*", at = @At("RETURN"), require = 0)
    private void stannum$packGeometry(CallbackInfo callback) {
        // TacZ 1.2.0+ adds overloaded <init>(..., Matrix4fc) on BedrockCubeBox & BedrockCubePerFace;
        // "<init>*" injects all constructors and guards idempotently when 10/12-arg chains to 11/13-arg.
        if (!PackedTacZGeometry.ENABLED || stannum$geometry != null || polygons == null) {
            return;
        }
        stannum$geometry = PackedTacZGeometry.pack(polygons);
        if (stannum$geometry != null && !stannum$useOriginalPolygons(true)
                && !TacZDirectVertices.isAcceleratedRenderingInstalled()) {
            polygons = null;
        }
    }

    @Inject(method = "compile(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$renderPacked(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                                      float red, float green, float blue, float alpha, CallbackInfo callback) {
        float[] geometry = stannum$packedGeometry();
        if (geometry != null && TacZDirectVertices.canUsePackedConsumer(consumer)) {
            PackedTacZGeometry.render(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
            callback.cancel();
        }
    }
}
