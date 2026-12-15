package io.github.stannummc.stannum.mixin.tacz;

import com.mojang.blaze3d.systems.RenderSystem;
import com.tacz.guns.api.client.animation.AnimationChannelContent;
import com.tacz.guns.api.client.animation.interpolator.CustomInterpolator;
import com.tacz.guns.util.math.MathUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = CustomInterpolator.class, remap = false)
abstract class TacZAnimationEndpointsMixin {
    @Unique
    private static final boolean FAST_ENDPOINTS = Boolean.parseBoolean(
            System.getProperty("stannum.taczFastEndpoints", "true"));
    @Unique private static final float[][] RENDER_THREE_AXIS = new float[4][3];
    @Unique private static int renderThreeAxisCursor;
    @Unique private static final float[][] RENDER_QUATERNIONS = new float[4][4];
    @Unique private static int renderQuaternionCursor;
    @Unique
    private static final ThreadLocal<float[][]> WORKER_THREE_AXIS =
            ThreadLocal.withInitial(() -> new float[4][3]);
    @Unique
    private static final ThreadLocal<float[][]> WORKER_QUATERNIONS =
            ThreadLocal.withInitial(() -> new float[4][4]);
    @Unique
    private static final ThreadLocal<int[]> WORKER_CURSORS =
            ThreadLocal.withInitial(() -> new int[2]);

    @Shadow private AnimationChannelContent content;

    @Shadow
    private float[] getValue(int frame, boolean post) {
        throw new AssertionError();
    }

    @Shadow
    private float[] getAsQuaternion(int frame, boolean post) {
        throw new AssertionError();
    }

    @Unique
    private static float[] stannum$copyThree(float[] source, int offset) {
        float[] slot;
        if (RenderSystem.isOnRenderThread()) {
            slot = RENDER_THREE_AXIS[renderThreeAxisCursor++ & 3];
        } else {
            int[] cursors = WORKER_CURSORS.get();
            slot = WORKER_THREE_AXIS.get()[cursors[0]++ & 3];
        }
        slot[0] = source[offset];
        slot[1] = source[offset + 1];
        slot[2] = source[offset + 2];
        return slot;
    }

    @Unique
    private static float[] stannum$copyFour(float[] source, int offset) {
        float[] slot;
        if (RenderSystem.isOnRenderThread()) {
            slot = RENDER_QUATERNIONS[renderQuaternionCursor++ & 3];
        } else {
            int[] cursors = WORKER_CURSORS.get();
            slot = WORKER_QUATERNIONS.get()[cursors[1]++ & 3];
        }
        slot[0] = source[offset];
        slot[1] = source[offset + 1];
        slot[2] = source[offset + 2];
        slot[3] = source[offset + 3];
        return slot;
    }

    @Redirect(method = "getAsThreeAxis", at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/api/client/animation/interpolator/CustomInterpolator;getValue(IZ)[F"))
    private float[] stannum$readThreeAxes(CustomInterpolator owner, int frame, boolean post) {
        if (!FAST_ENDPOINTS) {
            return getValue(frame, post);
        }
        // Only private multi-frame interpolation routines read this array. Public results keep their own storage.
        float[] values = content.values[frame];
        return switch (values.length) {
            case 3, 4 -> values;
            case 6 -> stannum$copyThree(values, post ? 3 : 0);
            case 8 -> stannum$copyFour(values, post ? 4 : 0);
            default -> getValue(frame, post);
        };
    }

    @Redirect(method = {"doSphericalLinear", "doSphericalSquad"}, at = @At(value = "INVOKE",
            target = "Lcom/tacz/guns/api/client/animation/interpolator/CustomInterpolator;getAsQuaternion(IZ)[F"))
    private float[] stannum$readQuaternion(CustomInterpolator owner, int frame, boolean post) {
        if (!FAST_ENDPOINTS || content.values.length <= 1) {
            // A single frame can be returned directly to a caller, so retain the upstream copy there.
            return getAsQuaternion(frame, post);
        }
        float[] values = content.values[frame];
        return switch (values.length) {
            case 4 -> values;
            case 8 -> stannum$copyFour(values, post ? 4 : 0);
            case 3 -> MathUtil.toQuaternion(values[0], values[1], values[2]);
            case 6 -> {
                int base = post ? 3 : 0;
                yield MathUtil.toQuaternion(values[base], values[base + 1], values[base + 2]);
            }
            default -> getAsQuaternion(frame, post);
        };
    }
}
