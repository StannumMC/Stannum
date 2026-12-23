package io.github.stannummc.stannum.worldgen;

import java.util.EnumSet;
import net.minecraft.world.level.levelgen.Heightmap;

/** Immutable enumeration of one heightmap type set. Nested writes can traverse the same nodes independently. */
public final class HeightmapTypeCursor {
    public final Heightmap.Types value;
    public final HeightmapTypeCursor next;
    private record Snapshot(EnumSet<Heightmap.Types> types, HeightmapTypeCursor head) {}
    private static volatile Snapshot recent, previous;

    private HeightmapTypeCursor(Heightmap.Types value, HeightmapTypeCursor next) {
        this.value = value;
        this.next = next;
    }

    public static HeightmapTypeCursor snapshot(EnumSet<Heightmap.Types> types) {
        Snapshot first = recent;
        if (first != null && first.types.equals(types)) return first.head;
        Snapshot second = previous;
        if (second != null && second.types.equals(types)) return second.head;
        var frozen = types.clone();
        var ordered = frozen.toArray(Heightmap.Types[]::new);
        HeightmapTypeCursor head = null;
        for (int i = ordered.length - 1; i >= 0; i--) head = new HeightmapTypeCursor(ordered[i], head);
        previous = first;
        recent = new Snapshot(frozen, head);
        return head;
    }
}
