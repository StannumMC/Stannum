package io.github.stannummc.stannum.mixin.citadel;

import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils;
import com.github.alexthe666.citadel.client.model.basic.BasicModelPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = AdvancedModelBox.class, remap = false)
abstract class CitadelAdvancedModelBoxMixin extends BasicModelPart {
    @Shadow(remap = false) public float scaleX;
    @Shadow(remap = false) public float scaleY;
    @Shadow(remap = false) public float scaleZ;
    @Shadow(remap = false) public boolean scaleChildren;
    @Shadow(remap = false) public ObjectList<TabulaModelRenderUtils.ModelBox> cubeList;
    @Shadow(remap = false) public ObjectList<BasicModelPart> childModels;

    protected CitadelAdvancedModelBoxMixin() {
        super(null);
    }

    @Shadow(remap = false)
    public abstract void translateAndRotate(PoseStack matrixStackIn);

    @Shadow(remap = false)
    private void doRender(PoseStack.Pose matrixEntryIn, VertexConsumer bufferIn,
                          int packedLightIn, int packedOverlayIn,
                          float red, float green, float blue, float alpha) {
        throw new AssertionError();
    }

    @Inject(method = "translateAndRotate(Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("HEAD"), cancellable = true)
    private void stannum$fastTranslateAndRotate(PoseStack poseStack, CallbackInfo callback) {
        if (!PackedCitadelGeometry.ENABLED) {
            return;
        }
        PackedCitadelGeometry.translateAndRotateFast(poseStack,
                this.rotationPointX, this.rotationPointY, this.rotationPointZ,
                this.rotateAngleX, this.rotateAngleY, this.rotateAngleZ,
                this.scaleX, this.scaleY, this.scaleZ);
        callback.cancel();
    }

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void stannum$fastRender(PoseStack poseStack, VertexConsumer consumer,
                                    int light, int overlay,
                                    float red, float green, float blue, float alpha,
                                    CallbackInfo callback) {
        if (!PackedCitadelGeometry.ENABLED) {
            return;
        }
        callback.cancel();
        if (!this.showModel) {
            return;
        }
        ObjectList<TabulaModelRenderUtils.ModelBox> cubes = this.cubeList;
        ObjectList<BasicModelPart> children = this.childModels;
        boolean hasCubes = !cubes.isEmpty();
        int childCount = children.size();
        if (!hasCubes && childCount == 0) {
            return;
        }
        PoseStack.Pose borrowed = PackedCitadelGeometry.tryPushPose(poseStack);
        if (borrowed == null) {
            poseStack.m_85836_();
        }
        boolean completed = false;
        try {
            this.translateAndRotate(poseStack);
            if (hasCubes) {
                PoseStack.Pose pose = poseStack.m_85850_();
                if (!PackedCitadelGeometry.renderCubes(cubes, pose, consumer, light, overlay,
                        red, green, blue, alpha)) {
                    this.doRender(pose, consumer, light, overlay, red, green, blue, alpha);
                }
            }
            if (childCount > 0) {
                PackedCitadelGeometry.unscaleForChildren(poseStack, this.scaleChildren,
                        this.scaleX, this.scaleY, this.scaleZ);
                for (int i = 0; i < childCount; i++) {
                    children.get(i).render(poseStack, consumer, light, overlay, red, green, blue, alpha);
                }
            }
            completed = true;
        } finally {
            if (borrowed != null) {
                PackedCitadelGeometry.popPose(poseStack, borrowed, completed);
            } else if (completed) {
                poseStack.m_85849_();
            }
        }
    }
}
