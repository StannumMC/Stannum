package io.github.stannummc.stannum.compat;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

public final class SnowQuads {
    public interface PlainQuad {}

    private SnowQuads() {}

    /** Invoked after the original filtering and stable sort. A rejected list is untouched. */
    public static float[] bounds(ArrayList<?> sorted, int position, int stride) {
        if (position != 0 || stride != 8 || sorted.getClass() != ArrayList.class) return null;
        int n = sorted.size();
        if (n < 8 || n > 4096) return null;
        float[] bounds = new float[n * 6];
        for (int i = 0; i < n; i++) {
            Object value = sorted.get(i);
            if (!(value instanceof PlainQuad) || value.getClass() != BakedQuad.class) return null;
            int[] data = ((BakedQuad) value).m_111303_();
            if (data == null || data.length != 32) return null;
            for (int axis = 0; axis < 3; axis++) {
                float min = 1, max = -1;
                for (int index = axis; index < 32; index += 8) {
                    float f = Float.intBitsToFloat(data[index]);
                    if (f < min) min = f;
                    if (f > max) max = f;
                }
                int at = i * 6 + 2 * axis;
                bounds[at] = Math.abs(min) < 1.0e-7f ? 0f : min;
                bounds[at + 1] = max;
            }
        }
        return bounds;
    }

    public static boolean covers(BakedQuad upper, BakedQuad lower, float[] bounds, int first, int second) {
        int a = first * 6, b = second * 6;
        float x = bounds[a], maxX = bounds[a + 1], y = bounds[a + 2], maxY = bounds[a + 3];
        float z = bounds[a + 4], maxZ = bounds[a + 5];
        if ((x == maxX ? 1 : 0) + (y == maxY ? 1 : 0) + (z == maxZ ? 1 : 0) >= 2) return false;
        float x2 = bounds[b], maxX2 = bounds[b + 1], maxY2 = bounds[b + 3];
        float z2 = bounds[b + 4], maxZ2 = bounds[b + 5];
        if (upper.m_111306_() == Direction.UP) {
            return y > maxY2 && maxX >= maxX2 && x <= x2 && maxZ >= maxZ2 && z <= z2;
        }
        if (upper.m_111306_() != lower.m_111306_()) return false;
        if (x == maxX && x2 == maxX2 && x == x2) return z <= z2 && maxZ >= maxZ2 && maxY > maxY2;
        return z == maxZ && z2 == maxZ2 && z == z2 && x <= x2 && maxX >= maxX2 && maxY > maxY2;
    }

    /** Only for the private ArrayList copy constructed immediately before cancelTop's loop. */
    public static boolean compact(List<BakedQuad> copy) {
        int size = copy.size();
        if (size < 8) return false;
        int write = 0;
        for (int read = 0; read < size; read++) {
            BakedQuad quad = copy.get(read);
            if (quad.m_111306_() == Direction.UP) continue;
            if (write != read) copy.set(write, quad);
            write++;
        }
        while (size > write) copy.remove(--size);
        return true;
    }
}
