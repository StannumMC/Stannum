package io.github.stannummc.stannum.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

public final class QuarkInputs {
    public interface WorldRead {}
    public interface ChunkRead {}

    private QuarkInputs() {}

    public static BlockPos.MutableBlockPos cursor(Level level) {
        if (level == null || level.getClass() != ServerLevel.class || !(level instanceof WorldRead)
                || !ChunkRead.class.isAssignableFrom(LevelChunk.class)) return null;
        return new BlockPos.MutableBlockPos();
    }

    public static BlockPos position(BlockPos.MutableBlockPos cursor, int x, int y, int z) {
        return cursor == null ? new BlockPos(x, y, z) : cursor.m_122178_(x, y, z);
    }

    public static boolean outOfRange(double x, double y, double z, double tx, double ty, double tz, double limit) {
        double dx = tx - x, dy = ty - y, dz = tz - z;
        // Do not compare squared distances: sqrt can round a just-outside point back to the exact threshold.
        return Math.sqrt(dx * dx + dy * dy + dz * dz) > limit;
    }

    public static boolean wire(String original) {
        return original.equals("wiresegal") || original.equals("wirebeegal");
    }

    public static String beePath(String variant, String state) {
        return "textures/model/entity/variants/bees/" + variant + "/" + state + ".png";
    }
}
