package io.github.stannummc.stannum.mixin.tacz;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockCubePerFace;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import io.github.stannummc.stannum.compat.EntityBatch;
import io.github.stannummc.stannum.compat.tacz.CubeGeometry;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.util.FastColor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = BedrockPart.class, remap = false)
abstract class TacZPartPoseMixin {
    @Shadow @Final public ObjectList<BedrockCube> cubes;
    @Unique private EntityBatch stannum$batch;

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void stannum$compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                                 float red, float green, float blue, float alpha, CallbackInfo callback) {
        EntityBatch batch = EntityBatch.begin(stannum$batch, consumer, cubes.size());
        if (batch == null) return;
        stannum$batch = batch;
        for (int i = 0; i < cubes.size(); i++) {
            var cube = cubes.get(i);
            if (!(cube instanceof CubeGeometry geometry)
                    || (cube.getClass() != BedrockCubeBox.class && cube.getClass() != BedrockCubePerFace.class)) return;
            var polygons = geometry.stannum$polygons();
            if (polygons == null || polygons.length > 6) return;
            for (var polygon : polygons) {
                if (polygon == null) continue;
                if (polygon.vertices.length != 4) return;
                batch.normal(polygon.normal);
                for (var vertex : polygon.vertices) {
                    batch.vertex(vertex.pos, 1.0f / 16.0f, vertex.u, vertex.v);
                }
            }
        }
        int color = FastColor.ARGB32.colorFromFloat(alpha, red, green, blue);
        if (batch.draw(pose, consumer, light, overlay, color)) callback.cancel();
    }
}
