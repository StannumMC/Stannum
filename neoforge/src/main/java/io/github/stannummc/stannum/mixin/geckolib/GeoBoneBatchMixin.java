package io.github.stannummc.stannum.mixin.geckolib;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector3f;
import org.joml.Matrix4f;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.EntityBatch;
import io.github.stannummc.stannum.compat.GeoBoneBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

@Pseudo
@Mixin(value = GeoBone.class, remap = false)
abstract class GeoBoneBatchMixin implements GeoBoneBatch {
    @Unique private EntityBatch stannum$batch;

    @Unique private Vector3f stannum$position;
    @Unique private Vector3f stannum$normal;
    @Unique private Matrix4f stannum$matrix;
    @Unique private boolean stannum$rendering;

    @Override
    public boolean stannum$draw(PoseStack poses, VertexConsumer consumer, int light, int overlay, int color) {
        GeoBone bone = (GeoBone) (Object) this;
        if (bone.getClass() != GeoBone.class || bone.isHidden()) return false;
        if (stannum$rendering || !RenderSystem.isOnRenderThread()) return false;
        stannum$rendering = true;
        try {
            if (stannum$native(bone, poses, consumer, light, overlay, color)) return true;
            stannum$drawTransformed(bone, poses, consumer, light, overlay, color);
            return true;
        } finally {
            stannum$rendering = false;
        }
    }

    @Unique
    private boolean stannum$native(GeoBone bone, PoseStack poses, VertexConsumer consumer,
                                     int light, int overlay, int color) {
        var cubes = bone.getCubes();
        EntityBatch batch = EntityBatch.begin(stannum$batch, consumer, cubes.size());
        if (batch == null) return false;
        stannum$batch = batch;
        for (int i = 0; i < cubes.size(); i++) {
            var cube = cubes.get(i);
            var rotation = cube.rotation();
            if (rotation.x != 0 || rotation.y != 0 || rotation.z != 0 || cube.quads().length > 6) return false;
            for (var quad : cube.quads()) {
                if (quad == null) continue;
                if (quad.vertices().length != 4 || RenderUtil.isFlatQuad(cube, quad)) return false;
                batch.normal(quad.normal());
                for (var vertex : quad.vertices()) {
                    batch.vertex(vertex.position(), 1.0f, vertex.texU(), vertex.texV());
                }
            }
        }
        return batch.draw(poses.last(), consumer, light, overlay, color);
    }

    // Rotated cubes use their own pose. Flat quads may flip the normal after the camera transform.
    @Unique
    private void stannum$drawTransformed(GeoBone bone, PoseStack poses, VertexConsumer consumer,
                                        int light, int overlay, int color) {
        if (stannum$position == null) {
            stannum$position = new Vector3f();
            stannum$normal = new Vector3f();
            stannum$matrix = new Matrix4f();
        }
        var cubes = bone.getCubes();
        for (int i = 0; i < cubes.size(); i++) {
            var cube = cubes.get(i);
            poses.pushPose();
            try {
                var rotation = cube.rotation();
                if (rotation.x != 0 || rotation.y != 0 || rotation.z != 0) {
                    RenderUtil.translateToPivotPoint(poses, cube);
                    RenderUtil.rotateMatrixAroundCube(poses, cube);
                    RenderUtil.translateAwayFromPivotPoint(poses, cube);
                }
                var matrix = stannum$matrix.set(poses.last().pose());
                var normals = poses.last().normal();
                for (var quad : cube.quads()) {
                    if (quad == null) continue;
                    var normal = normals.transform(quad.normal(), stannum$normal);
                    if (RenderUtil.isFlatQuad(cube, quad) && !RenderUtil.isFacingCamera(normal,
                            matrix.transformPosition(quad.vertices()[0].position(), stannum$position))) normal.negate();
                    for (var vertex : quad.vertices()) {
                        var pos = matrix.transformPosition(vertex.position(), stannum$position);
                        consumer.addVertex(pos.x, pos.y, pos.z, color, vertex.texU(), vertex.texV(),
                                overlay, light, normal.x, normal.y, normal.z);
                    }
                }
            } finally {
                poses.popPose();
            }
        }
    }
}
