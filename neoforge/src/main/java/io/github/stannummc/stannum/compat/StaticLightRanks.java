package io.github.stannummc.stannum.compat;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.function.ToDoubleFunction;

public final class StaticLightRanks {
    private record Light(int index, double distance) {}
    private static final Comparator<Light> ORDER = Comparator.comparingDouble(Light::distance).thenComparingInt(Light::index);

    private StaticLightRanks() {}

    public static <T> boolean select(List<T> lights, int limit, ToDoubleFunction<T> metric, Vec3 camera, Class<?> type) {
        if (lights == null || lights.getClass() != ArrayList.class || limit != 512 || lights.size() < 4 * limit
                || camera == null || camera.getClass() != Vec3.class || metric == null) return false;
        for (T light : lights) {
            if (!(light instanceof StaticLightPosition position) || light.getClass() != type
                    || !position.stannum$hasFixedPosition()) return false;
        }
        var nearest = new PriorityQueue<>(limit, ORDER.reversed());
        for (int i = 0; i < lights.size(); i++) {
            double distance = metric.applyAsDouble(lights.get(i));
            if (nearest.size() == limit) {
                if (Double.compare(distance, nearest.element().distance) >= 0) continue;
                nearest.remove();
            }
            nearest.add(new Light(i, distance));
        }
        // Restore the original stable order before replacing any part of the input list.
        var sorted = new ArrayList<T>(limit);
        while (!nearest.isEmpty()) sorted.add(lights.get(nearest.remove().index));
        for (int i = 0; i < limit; i++) lights.set(i, sorted.get(limit - 1 - i));
        lights.subList(limit, lights.size()).clear();
        return true;
    }
}
