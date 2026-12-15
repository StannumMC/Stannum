package io.github.stannummc.stannum.mixin.simplebedrockmodel;

import com.github.mcmodderanchor.simplebedrockmodel.v1.client.compat.acceleratedrendering.AcceleratedRenderingCompat;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockCube;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockMesh;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.PoseStackPool;
import io.github.stannummc.stannum.compat.SimpleBedrockModelCompat;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(value = BedrockBone.class, remap = false)
public abstract class SbmV1BedrockBoneMixin {
    @Shadow(remap = false)
    @Final
    public ObjectList<BedrockCube> cubes;

    @Shadow(remap = false)
    @Final
    public ObjectList<BedrockMesh> meshes;

    @Shadow(remap = false)
    @Final
    private ObjectList<BedrockBone> children;

    @Shadow(remap = false)
    public float x;

    @Shadow(remap = false)
    public float y;

    @Shadow(remap = false)
    public float z;

    @Shadow(remap = false)
    public Quaternionf rotation;

    @Shadow(remap = false)
    public float xScale;

    @Shadow(remap = false)
    public float yScale;

    @Shadow(remap = false)
    public float zScale;

    @Shadow(remap = false)
    public boolean visible;

    @Shadow(remap = false)
    public boolean illuminated;

    @Shadow(remap = false)
    private boolean hasGeometryInTree(boolean meshPass) {
        return false;
    }

    @Shadow(remap = false)
    private boolean isScaleTooSmallToRender() {
        return false;
    }

    @Overwrite(remap = false)
    public void translateAndRotateAndScale(PoseStack poseStack) {
        if (this.x != 0.0F || this.y != 0.0F || this.z != 0.0F) {
            poseStack.m_252880_(this.x * 0.0625F, this.y * 0.0625F, this.z * 0.0625F);
        }
        Quaternionf rot = this.rotation;
        if (rot != null && (rot.x != 0.0F || rot.y != 0.0F || rot.z != 0.0F || rot.w != 1.0F)) {
            PoseStack.Pose last = poseStack.m_85850_();
            last.m_252922_().rotate(rot);
            last.m_252943_().rotate(rot);
        }
        float sx = this.xScale;
        float sy = this.yScale;
        float sz = this.zScale;
        // Upstream checked (sx != 0 || sy != 0 || sz != 0), causing every default (1, 1, 1) bone to execute
        // both Matrix4f.scale(1,1,1) and Matrix3f.scale(1,1,1) every frame.
        if ((sx != 1.0F || sy != 1.0F || sz != 1.0F) && (sx != 0.0F || sy != 0.0F || sz != 0.0F)) {
            PoseStack.Pose last = poseStack.m_85850_();
            last.m_252922_().scale(sx, sy, sz);
            last.m_252943_().scale(sx, sy, sz);
        }
    }

    @Overwrite(remap = false)
    private void renderGeometryPass(PoseStack poseStack, VertexConsumer consumer,
                                    int packedLight, int packedOverlay,
                                    float r, float g, float b, float a,
                                    boolean meshPass) {
        if (!hasGeometryInTree(meshPass) || !this.visible || isScaleTooSmallToRender()) {
            return;
        }
        int light = this.illuminated ? SimpleBedrockModelCompat.FULL_BRIGHT_LIGHT : packedLight;
        boolean pooled = PoseStackPool.tryPush(poseStack);
        if (!pooled) {
            poseStack.m_85836_();
        }
        try {
            translateAndRotateAndScale(poseStack);
            PoseStack.Pose last = poseStack.m_85850_();
            BedrockBone self = (BedrockBone) (Object) this;
            if (meshPass) {
                if (!this.meshes.isEmpty()
                        && !AcceleratedRenderingCompat.renderMeshes(self, last, consumer, light, packedOverlay, r, g, b, a)) {
                    compileMeshes(last, consumer, light, packedOverlay, r, g, b, a);
                }
            } else {
                if (!this.cubes.isEmpty()
                        && !AcceleratedRenderingCompat.renderCubes(self, last, consumer, light, packedOverlay, r, g, b, a)) {
                    compile(last, consumer, light, packedOverlay, r, g, b, a);
                }
            }

            ObjectList<BedrockBone> childList = this.children;
            for (int i = 0, size = childList.size(); i < size; i++) {
                BedrockBone child = childList.get(i);
                if (meshPass ? child.hasMeshesInTree() : child.hasCubesInTree()) {
                    ((SbmV1BedrockBoneMixin) (Object) child).renderGeometryPass(
                            poseStack, consumer, light, packedOverlay, r, g, b, a, meshPass);
                }
            }
        } finally {
            PoseStackPool.pop(poseStack, pooled);
        }
    }

    @Overwrite(remap = false)
    private void compile(PoseStack.Pose pose, VertexConsumer consumer,
                         int light, int overlay, float r, float g, float b, float a) {
        Vector3f[] normals = SimpleBedrockModelCompat.borrowNormals(pose.m_252943_());
        ObjectList<BedrockCube> cubeList = this.cubes;
        for (int i = 0, size = cubeList.size(); i < size; i++) {
            cubeList.get(i).compile(pose, normals, consumer, light, overlay, r, g, b, a);
        }
    }

    @Overwrite(remap = false)
    private void compileMeshes(PoseStack.Pose pose, VertexConsumer consumer,
                               int light, int overlay, float r, float g, float b, float a) {
        ObjectList<BedrockMesh> meshList = this.meshes;
        for (int i = 0, size = meshList.size(); i < size; i++) {
            meshList.get(i).compileTriangles(pose, consumer, light, overlay, r, g, b, a);
        }
    }
}
