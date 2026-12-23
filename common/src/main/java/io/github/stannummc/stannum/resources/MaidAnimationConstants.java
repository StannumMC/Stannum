package io.github.stannummc.stannum.resources;

import com.github.tartaricacid.touhoulittlemaid.geckolib3.core.molang.value.DoubleValue;

import java.util.concurrent.atomic.AtomicReferenceArray;

public final class MaidAnimationConstants {
    private static final AtomicReferenceArray<DoubleValue> CONSTANTS = new AtomicReferenceArray<>(4096);

    private MaidAnimationConstants() {}

    public static DoubleValue get(double value) {
        long bits = Double.doubleToRawLongBits(value);
        if (bits == 0L) {
            return DoubleValue.ZERO;
        }
        if (value == 1.0) {
            return DoubleValue.ONE;
        }
        long hash = (bits ^ (bits >>> 33)) * 0xff51afd7ed558ccdL;
        int index = (int) (hash ^ (hash >>> 33)) & (CONSTANTS.length() - 1);
        DoubleValue constant = CONSTANTS.get(index);
        // Signed zeros and distinct NaN payloads are different cache keys.
        if (constant == null || Double.doubleToRawLongBits(constant.value()) != bits) {
            constant = new DoubleValue(value);
            CONSTANTS.set(index, constant);
        }
        return constant;
    }
}
