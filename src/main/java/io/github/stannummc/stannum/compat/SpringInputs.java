package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.phys.Vec3;

public final class SpringInputs {
    private SpringInputs() {}

    public static boolean valid(Vec3[] position, Vec3[] last, Vec3[] original, Vec3[] acceleration,
                                float[] masses, float[] lengths, float gravity, float damping, float strength,
                                float falloff, int steps, float delta) {
        if (steps < 2 || steps > 32 || !(delta >= 0 && delta <= 2048) || !(gravity >= 0 && gravity <= 4)
                || !(damping >= 0 && damping <= 1) || !(strength >= 0 && strength <= 4)
                || !(falloff >= 0 && falloff <= 4) || !RenderSystem.isOnRenderThread()) return false;
        if (position == null || last == null || original == null || acceleration == null
                || masses == null || lengths == null || masses == lengths
                || position == last || position == acceleration || position == original
                || last == acceleration || last == original || acceleration == original) return false;
        int size = position.length;
        if (size < 2 || size > 32 || last.length != size || original.length != size
                || acceleration.length != size || masses.length != size || lengths.length != size
                || position.getClass() != Vec3[].class || last.getClass() != Vec3[].class
                || original.getClass() != Vec3[].class || acceleration.getClass() != Vec3[].class) return false;
        for (int i = 0; i < size; i++) {
            if (masses[i] != 1 || !(lengths[i] >= 0 && lengths[i] <= 64)
                    || !point(position[i]) || !point(last[i]) || !point(original[i])) return false;
        }
        return true;
    }

    private static boolean point(Vec3 v) {
        return v != null && v.getClass() == Vec3.class && Math.abs(v.f_82479_) < 4.0e7
                && Math.abs(v.f_82480_) < 4.0e7 && Math.abs(v.f_82481_) < 4.0e7;
    }
}
