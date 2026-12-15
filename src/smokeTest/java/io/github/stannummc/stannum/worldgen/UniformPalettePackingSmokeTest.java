package io.github.stannummc.stannum.worldgen;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import net.minecraft.core.IdMapper;
import net.minecraft.world.level.chunk.PalettedContainer;

public final class UniformPalettePackingSmokeTest {
    public static void main(String[] args) {
        var registry = new IdMapper<Object>();
        Object first = new Object();
        Object second = new Object();
        registry.m_122667_(first);
        registry.m_122667_(second);
        for (var strategy : new PalettedContainer.Strategy[]{PalettedContainer.Strategy.f_188137_,
                                                             PalettedContainer.Strategy.f_188138_}) {
            var container = new PalettedContainer<>(registry, first, strategy);
            var vanilla = container.m_188064_(registry, strategy);
            var packed = UniformPalettePacking.tryPack(container, strategy);
            check(packed != null && vanilla.equals(packed), "Uniform encoding differs from vanilla");
            packed.f_238184_().add(second);
            check(vanilla.f_238184_().size() == 1, "Packed palette is not an independent list");

            container.m_156470_(1, 1, 1, second);
            check(container.m_188064_(registry, strategy).f_238179_().isPresent(), "Test input is not mixed");
            check(UniformPalettePacking.tryPack(container, strategy) == null, "Mixed palette entered uniform path");
            container.m_156470_(1, 1, 1, first);
            check(UniformPalettePacking.tryPack(container, strategy) == null, "Stale palette entries did not fall back");
        }
        var strategy = PalettedContainer.Strategy.f_188137_;
        var broken = new PalettedContainer<>(registry, first, strategy) {
            @Override
            public Object m_63087_(int x, int y, int z) {
                throw new IllegalStateException("Test palette read failure");
            }
        };
        var before = OptimizationWarnings.snapshot();
        check(UniformPalettePacking.tryPack(broken, strategy) == null, "Failed optimization must allow vanilla packing");
        var packed = broken.m_188064_(registry, strategy);
        check(packed.f_238184_().size() == 1 && packed.f_238184_().get(0) == first,
                "Vanilla packing did not retain the existing value");
        check(UniformPalettePacking.tryPack(broken, strategy) == null, "Failed probe was retried");
        OptimizationWarnings.fallback("uniformPalettePacking", "duplicate", new NoClassDefFoundError("duplicate"));
        var after = OptimizationWarnings.snapshot();
        check(before.isEmpty() && after.size() == 1
                        && after.get(0).optimization().equals("uniformPalettePacking")
                        && after.get(0).errorType().equals("IllegalStateException"),
                "The first matching notice must be retained once");
        System.out.println("PASS: uniform palette packing matches vanilla for blocks and biomes; mixed and stale palettes fall back.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
