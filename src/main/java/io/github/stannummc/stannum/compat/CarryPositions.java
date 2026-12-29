package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;

/** On the first failed placement, complete the original stable sort against the saved origin. */
public final class CarryPositions implements Iterator<BlockPos> {
    public interface Coordinates {}
    public interface Center {}

    private final BlockPos origin;
    private final double x, y, z;
    private boolean first = true;
    private Iterator<BlockPos> remaining;

    private CarryPositions(BlockPos origin, double x, double y, double z) {
        this.origin = origin;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static Iterator<BlockPos> start(ServerPlayer player) {
        if (!(player instanceof Coordinates) || player.getClass() != ServerPlayer.class || !standard()) return null;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.m_18695_()) return null;
        var origin = player.m_20183_();
        if (!(origin instanceof Center) || origin.getClass() != BlockPos.class) return null;
        return create(origin, player.m_20185_(), player.m_20186_(), player.m_20189_());
    }

    private static boolean standard() {
        try {
            return ServerPlayer.class.getMethod("m_20183_").getDeclaringClass() == Entity.class
                    && ServerPlayer.class.getMethod("m_20238_", Vec3.class).getDeclaringClass() == Entity.class;
        } catch (NoSuchMethodException | SecurityException ignored) {
            return false;
        }
    }

    static Iterator<BlockPos> create(BlockPos p, double x, double y, double z) {
        if (!inside(p.m_123341_(), x) || !inside(p.m_123342_(), y) || !inside(p.m_123343_(), z)) return null;
        return new CarryPositions(p, x, y, z);
    }

    private static boolean inside(int n, double value) {
        return n >= -30_000_000 && n <= 30_000_000 && value >= n && value < n + 1.0;
    }

    @Override
    public boolean hasNext() {
        return first || remaining == null || remaining.hasNext();
    }

    @Override
    public BlockPos next() {
        if (first) {
            first = false;
            // The first generated cell is nearest on each axis and wins ties in the stable sort.
            return new BlockPos(origin.m_123341_(), origin.m_123342_(), origin.m_123343_());
        }
        if (remaining == null) {
            var all = new ArrayList<BlockPos>(27000);
            for (int dy = 0; dy < 30; dy++) {
                for (int dx = 0; dx < 30; dx++) {
                    for (int dz = 0; dz < 30; dz++) {
                        all.add(new BlockPos(origin.m_123341_() + offset(dx), origin.m_123342_() + offset(dy),
                                origin.m_123343_() + offset(dz)));
                    }
                }
            }
            all.sort(Comparator.comparingDouble(this::distance));
            remaining = all.iterator();
            remaining.next();
        }
        return remaining.next();
    }

    // The original order is 0, 0, +1, -1, +2, -2, ... . Do not deduplicate the center.
    private static int offset(int i) {
        return (i & 1) == 0 ? i / 2 : -(i / 2);
    }

    private double distance(BlockPos position) {
        var center = position.m_252807_();
        double dx = x - center.f_82479_, dy = y - center.f_82480_, dz = z - center.f_82481_;
        return dx * dx + dy * dy + dz * dz;
    }
}
