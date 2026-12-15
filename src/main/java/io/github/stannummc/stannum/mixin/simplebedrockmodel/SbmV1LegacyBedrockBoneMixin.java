package io.github.stannummc.stannum.mixin.simplebedrockmodel;

import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockBone;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.model.BedrockCube;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.PoseStackPool;
import io.github.stannummc.stannum.compat.SimpleBedrockModelCompat;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Legacy SimpleBedrockModel v1 (2.0.0–2.3.x, e.g. 2.2.2 bundled in TacZ 1.1.8-hotfix2) adapter
 * when {@link SbmV1BedrockBoneMixin} is not active:
 * <ul>
 *   <li>Fixes upstream's {@code xScale != 0 || yScale != 0 || zScale != 0} check in
 *       {@code translateAndRotateAndScale(PoseStack)} so identity {@code (1, 1, 1)} bones skip redundant
 *       {@code Matrix4f.scale(1,1,1)} and {@code Matrix3f.scale(1,1,1)} calls, and skips zero translation
 *       and identity quaternion rotation.</li>
 *   <li>On pre-mesh 2.0.0–2.2.2 bones (without {@code renderGeometryPass}), pools {@link PoseStack} push/pop
 *       in {@code render(PoseStack, VertexConsumer, int, int, float, float, float, float)} with {@code finally}
 *       stack restoration while preserving {@code AcceleratedRendering} compatibility.</li>
 * </ul>
 */
@Pseudo
@Mixin(value = BedrockBone.class, priority = 1100, remap = false)
public abstract class SbmV1LegacyBedrockBoneMixin {
    @Unique
    private static final boolean STANNUM_ACCELERATED_RENDERING = stannum$detectAcceleratedRendering();

    @Unique
    private static final boolean STANNUM_HAS_GEOMETRY_PASS = stannum$detectGeometryPass();

    @Shadow(remap = false)
    @Final
    public ObjectList<BedrockCube> cubes;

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
    public abstract void translateAndRotateAndScale(PoseStack poseStack);

    @Shadow(remap = false)
    public abstract void render(PoseStack poseStack, VertexConsumer consumer,
                                int packedLight, int packedOverlay,
                                float r, float g, float b, float a);

    @Shadow(remap = false)
    private void compile(PoseStack.Pose pose, VertexConsumer consumer,
                         int light, int overlay, float r, float g, float b, float a) {
    }

    @Inject(
            method = "translateAndRotateAndScale(Lcom/mojang/blaze3d/vertex/PoseStack;)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void stannum$translateAndRotateAndScale(PoseStack poseStack, CallbackInfo ci) {
        if (ci.isCancelled()) {
            return;
        }
        stannum$applyLegacyBoneTransform(
                poseStack,
                this.x, this.y, this.z,
                this.rotation,
                this.xScale, this.yScale, this.zScale);
        ci.cancel();
    }

    @Inject(
            method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private void stannum$renderLegacyBone(PoseStack poseStack, VertexConsumer consumer,
                                          int packedLight, int packedOverlay,
                                          float r, float g, float b, float a,
                                          CallbackInfo ci) {
        if (STANNUM_HAS_GEOMETRY_PASS || ci.isCancelled()) {
            return;
        }
        ci.cancel();
        if (!this.visible || stannum$isScaleTooSmall(this.xScale, this.yScale, this.zScale)) {
            return;
        }
        ObjectList<BedrockCube> cubeList = this.cubes;
        ObjectList<BedrockBone> childList = this.children;
        boolean hasCubes = !cubeList.isEmpty();
        int childCount = childList.size();
        if (!hasCubes && childCount == 0) {
            return;
        }
        int light = this.illuminated ? SimpleBedrockModelCompat.FULL_BRIGHT_LIGHT : packedLight;
        boolean pooled = PoseStackPool.tryPush(poseStack);
        if (!pooled) {
            poseStack.m_85836_();
        }
        try {
            translateAndRotateAndScale(poseStack);
            if (hasCubes) {
                PoseStack.Pose last = poseStack.m_85850_();
                if (STANNUM_ACCELERATED_RENDERING) {
                    compile(last, consumer, light, packedOverlay, r, g, b, a);
                } else {
                    Vector3f[] normals = SimpleBedrockModelCompat.borrowNormals(last.m_252943_());
                    for (int i = 0, size = cubeList.size(); i < size; i++) {
                        cubeList.get(i).compile(last, normals, consumer, light, packedOverlay, r, g, b, a);
                    }
                }
            }
            for (int i = 0; i < childCount; i++) {
                ((SbmV1LegacyBedrockBoneMixin) (Object) childList.get(i)).render(
                        poseStack, consumer, light, packedOverlay, r, g, b, a);
            }
        } finally {
            PoseStackPool.pop(poseStack, pooled);
        }
    }

    @Unique
    private static void stannum$applyLegacyBoneTransform(PoseStack poseStack,
                                                         float x, float y, float z,
                                                         Quaternionf rot,
                                                         float sx, float sy, float sz) {
        if (x != 0.0F || y != 0.0F || z != 0.0F) {
            poseStack.m_252880_(x * 0.0625F, y * 0.0625F, z * 0.0625F);
        }
        if (rot != null && (rot.x != 0.0F || rot.y != 0.0F || rot.z != 0.0F || rot.w != 1.0F)) {
            PoseStack.Pose last = poseStack.m_85850_();
            last.m_252922_().rotate(rot);
            last.m_252943_().rotate(rot);
        }
        // Upstream checked (sx != 0 || sy != 0 || sz != 0), causing every default (1, 1, 1) bone to execute
        // both Matrix4f.scale(1,1,1) and Matrix3f.scale(1,1,1) every frame.
        if ((sx != 1.0F || sy != 1.0F || sz != 1.0F) && (sx != 0.0F || sy != 0.0F || sz != 0.0F)) {
            PoseStack.Pose last = poseStack.m_85850_();
            last.m_252922_().scale(sx, sy, sz);
            last.m_252943_().scale(sx, sy, sz);
        }
    }

    @Unique
    private static boolean stannum$isScaleTooSmall(float sx, float sy, float sz) {
        boolean xSmall = -1.0E-5F < sx && sx < 1.0E-5F;
        boolean ySmall = -1.0E-5F < sy && sy < 1.0E-5F;
        boolean zSmall = -1.0E-5F < sz && sz < 1.0E-5F;
        return (xSmall && ySmall) || (xSmall && zSmall) || (ySmall && zSmall);
    }

    @Unique
    private static boolean stannum$detectAcceleratedRendering() {
        try {
            ModList modList = ModList.get();
            if (modList != null && modList.isLoaded("acceleratedrendering")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            LoadingModList loading = FMLLoader.getLoadingModList();
            if (loading != null && loading.getModFileById("acceleratedrendering") != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        ClassLoader cl = SimpleBedrockModelCompat.class.getClassLoader();
        return cl != null && cl.getResource(
                "com/github/argon4w/acceleratedrendering/AcceleratedRenderingModEntry.class") != null;
    }

    @Unique
    private static boolean stannum$detectGeometryPass() {
        try {
            BedrockBone.class.getDeclaredMethod(
                    "renderGeometryPass",
                    PoseStack.class, VertexConsumer.class,
                    int.class, int.class,
                    float.class, float.class, float.class, float.class,
                    boolean.class);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
