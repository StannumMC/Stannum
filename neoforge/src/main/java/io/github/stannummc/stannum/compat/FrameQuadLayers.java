package io.github.stannummc.stannum.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FrameQuadLayers {
    private FrameQuadLayers() {}

    public static List<?> left(List<?> quads, boolean rightVisible) {
        return rightVisible ? quads : Collections.singletonList(quads);
    }

    public static List<?> right(List<?> left, List<?> right, boolean leftVisible) {
        if (!leftVisible) return Collections.singletonList(right);
        if (left != null && right != null) return List.of(left, right);
        var original = new ArrayList<List<?>>(2);
        original.add(left);
        original.add(right);
        return original;
    }

    public static boolean contains(Object[] faces, Object direction) {
        for (var face : faces) if (face == direction) return true;
        return false;
    }
}
