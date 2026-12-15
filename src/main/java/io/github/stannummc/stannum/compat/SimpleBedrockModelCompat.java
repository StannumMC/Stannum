package io.github.stannummc.stannum.compat;

import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneDefinition;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Shared zero-allocation math and buffer helpers for SimpleBedrockModel v1 and v2
 * (used by Superb Warfare 0.8.9+ and TacZ 1.2.0+).
 */
public final class SimpleBedrockModelCompat {
    public static final int FULL_BRIGHT_LIGHT = LightTexture.m_109885_(15, 15);

    private static final Vector3f[] RENDER_NORMALS = createNormals();
    private static final ThreadLocal<Vector3f[]> WORKER_NORMALS =
            ThreadLocal.withInitial(SimpleBedrockModelCompat::createNormals);
    private static final ThreadLocal<int[]> ANCESTOR_STACK =
            ThreadLocal.withInitial(() -> new int[64]);

    private SimpleBedrockModelCompat() {}

    private static Vector3f[] createNormals() {
        Vector3f[] arr = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            arr[i] = new Vector3f();
        }
        return arr;
    }

    public static Vector3f[] borrowNormals(Matrix3f normal) {
        Vector3f[] normals = RenderSystem.isOnRenderThread() ? RENDER_NORMALS : WORKER_NORMALS.get();
        normals[0].set(-normal.m10, -normal.m11, -normal.m12);
        normals[1].set(normal.m10, normal.m11, normal.m12);
        normals[2].set(-normal.m20, -normal.m21, -normal.m22);
        normals[3].set(normal.m20, normal.m21, normal.m22);
        normals[4].set(-normal.m00, -normal.m01, -normal.m02);
        normals[5].set(normal.m00, normal.m01, normal.m02);
        return normals;
    }

    public static int[] borrowAncestorBuffer(int minCapacity) {
        int[] buf = ANCESTOR_STACK.get();
        if (buf.length < minCapacity) {
            buf = new int[Math.max(minCapacity, buf.length * 2)];
            ANCESTOR_STACK.set(buf);
        }
        return buf;
    }

    public static void pushPosePooled(PoseStack poseStack) {
        if (!PoseStackPool.tryPush(poseStack)) {
            poseStack.m_85836_();
        }
    }

    public static void popPosePooled(PoseStack poseStack) {
        PoseStackPool.pop(poseStack);
    }

    public static void applyBoneStateInto(BoneState bone, BoneDefinition def,
                                          Matrix4f matrix, Matrix3f normal) {
        if (def != null) {
            Matrix4f folded = def.foldedParentTransform();
            if (folded != null) {
                matrix.mul(folded);
                if (normal != null) {
                    Matrix3f foldedNormal = def.foldedParentNormalTransform();
                    if (foldedNormal != null) {
                        normal.mul(foldedNormal);
                    } else {
                        normal.mul(new Matrix3f(folded));
                    }
                }
            }
        }
        applySelfTransform(
                def,
                bone.x, bone.y, bone.z,
                bone.rotation,
                bone.xScale, bone.yScale, bone.zScale,
                matrix,
                normal);
    }

    public static void applySelfTransform(BoneDefinition def,
                                          float x, float y, float z,
                                          Quaternionf rot,
                                          float sx, float sy, float sz,
                                          Matrix4f matrix,
                                          Matrix3f normal) {
        if (x != 0.0F || y != 0.0F || z != 0.0F) {
            matrix.translate(x * 0.0625F, y * 0.0625F, z * 0.0625F);
        }
        boolean hasRot = rot != null
                && (rot.x != 0.0F || rot.y != 0.0F || rot.z != 0.0F || rot.w != 1.0F);
        boolean hasScale = (sx != 1.0F || sy != 1.0F || sz != 1.0F);
        if (!hasRot && !hasScale) {
            return;
        }
        if (def != null && def.rotateAroundPivot()) {
            float px = def.pivotX();
            float py = def.pivotY();
            float pz = def.pivotZ();
            boolean nonZeroPivot = (px != 0.0F || py != 0.0F || pz != 0.0F);
            if (nonZeroPivot) {
                matrix.translate(px, py, pz);
            }
            if (hasRot) {
                matrix.rotate(rot);
                if (normal != null) {
                    normal.rotate(rot);
                }
            }
            if (hasScale) {
                matrix.scale(sx, sy, sz);
                if (normal != null) {
                    normal.scale(sx, sy, sz);
                }
            }
            if (nonZeroPivot) {
                matrix.translate(-px, -py, -pz);
            }
        } else {
            if (hasRot) {
                matrix.rotate(rot);
                if (normal != null) {
                    normal.rotate(rot);
                }
            }
            if (hasScale) {
                matrix.scale(sx, sy, sz);
                if (normal != null) {
                    normal.scale(sx, sy, sz);
                }
            }
        }
    }
}
