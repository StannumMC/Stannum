package io.github.stannummc.stannum.worldgen;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;

import java.util.ArrayList;
import java.util.Optional;

public final class UniformPalettePacking {
    private static volatile boolean enabled = true;

    private UniformPalettePacking() {}

    public static <T> PalettedContainerRO.PackedData<T> tryPack(PalettedContainer<T> container,
                                                                 PalettedContainer.Strategy strategy) {
        if (!enabled || (strategy != PalettedContainer.Strategy.f_188137_ && strategy != PalettedContainer.Strategy.f_188138_)) {
            return null;
        }

        Throwable failure;
        container.m_63084_();
        try {
            T value = container.m_63087_(0, 0, 0);
            // A palette can retain unused entries. That only makes this test fall back to vanilla packing.
            if (value == null || container.m_63109_(entry -> entry != value)) {
                return null;
            }
            var entries = new ArrayList<T>(1);
            entries.add(value);
            return new PalettedContainerRO.PackedData<>(entries, Optional.empty());
        } catch (RuntimeException | LinkageError unavailable) {
            enabled = false;
            failure = unavailable;
        } finally {
            container.m_63120_();
        }
        OptimizationWarnings.fallback("uniformPalettePacking", container.getClass().getName(), failure);
        return null;
    }
}
