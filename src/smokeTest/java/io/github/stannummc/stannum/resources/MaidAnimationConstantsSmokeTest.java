package io.github.stannummc.stannum.resources;

public final class MaidAnimationConstantsSmokeTest {
    public static void main(String[] args) {
        long[] cases = {
                0L,
                0x8000000000000000L,
                0x3ff0000000000000L,
                0x0000000000000001L,
                0x7ff0000000000000L,
                0xfff0000000000000L,
                0x7ff8000000000001L,
                0x7ff8000000000002L
        };
        for (long bits : cases) {
            double input = Double.longBitsToDouble(bits);
            var original = MaidAnimationConstants.get(input);
            if (Double.doubleToRawLongBits(original.value()) != bits
                    || original != MaidAnimationConstants.get(input)) {
                throw new AssertionError("Cache changed or recreated bits " + Long.toHexString(bits));
            }
        }
        // Deliberately drive more distinct values than the cache has slots.
        for (int i = -12000; i <= 12000; i++) {
            double value = i * 0.03125;
            if (Double.doubleToRawLongBits(value)
                    != Double.doubleToRawLongBits(MaidAnimationConstants.get(value).value())) {
                throw new AssertionError("Cache collision changed the evaluated value");
            }
        }
        System.out.println("PASS: constant reuse preserves raw numeric bits through cache collisions.");
    }
}
