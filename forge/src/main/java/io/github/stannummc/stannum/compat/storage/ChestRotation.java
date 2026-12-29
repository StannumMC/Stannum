package io.github.stannummc.stannum.compat.storage;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import org.joml.Quaternionf;

public final class ChestRotation {
    private ChestRotation() {}

    public static Quaternionf rotation(Axis axis, float angle, PoseStack poses, float previous, Quaternionf last) {
        if (last != null && poses.getClass() == PoseStack.class && axis == Axis.f_252436_
                && Float.floatToRawIntBits(angle) == Float.floatToRawIntBits(previous)) return last;
        return axis.m_252977_(angle);
    }
}
