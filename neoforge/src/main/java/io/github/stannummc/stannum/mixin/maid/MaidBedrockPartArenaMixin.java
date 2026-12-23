package io.github.stannummc.stannum.mixin.maid;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCube;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.EntityBatch;
import io.github.stannummc.stannum.resources.MaidChessGeometry;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.util.FastColor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart", remap = false)
abstract class MaidBedrockPartArenaMixin {
    @Shadow @Final public ObjectList<BedrockCube> cubes;
    @Unique private EntityBatch stannum$batch;
    @Unique private BedrockCube[] stannum$cubes;
    @Unique private float[] stannum$geometry;

    @Unique
    private boolean stannum$unchanged() {
        if (stannum$cubes == null || stannum$cubes.length != cubes.size()) return false;
        for (int i = 0; i < stannum$cubes.length; i++) {
            if (stannum$cubes[i] != cubes.get(i)) return false;
        }
        return true;
    }

    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void stannum$compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                                  float r, float g, float b, float a, CallbackInfo callback) {
        EntityBatch batch = EntityBatch.begin(stannum$batch, consumer, cubes.size());
        if (batch == null) return;
        stannum$batch = batch;
        if (!stannum$unchanged()) {
            stannum$geometry = MaidChessGeometry.captureCubes(cubes);
            stannum$cubes = cubes.toArray(BedrockCube[]::new);
        }
        if (stannum$geometry.length == 0) return;
        batch.append(stannum$geometry);
        if (batch.draw(pose, consumer, light, overlay, FastColor.ARGB32.colorFromFloat(a, r, g, b))) callback.cancel();
    }
}
