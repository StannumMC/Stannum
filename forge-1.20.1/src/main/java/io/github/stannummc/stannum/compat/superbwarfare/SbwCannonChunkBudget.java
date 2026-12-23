package io.github.stannummc.stannum.compat.superbwarfare;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.Map;
import java.util.WeakHashMap;

/** Admits temporary cannon tickets on the server thread without waiting on chunk futures. */
public final class SbwCannonChunkBudget {
    public static final int MAX_WAIT_TICKS = 60;
    private static final int NEW_TICKETS_PER_TICK = 2;
    private static final int MAX_ACTIVE_TICKETS = 24;
    private static final int TICKET_LIFETIME = 20;
    // Level 31 at the ticket center allows the projectile itself to continue ticking.
    private static final int ENTITY_TICKING_RADIUS = 2;
    private static final int MAX_PATH_STEPS = 8;
    private static final TicketType<Long> TICKET =
            TicketType.m_9465_("stannum_cannon_shell", Long::compare, TICKET_LIFETIME);
    private static final Map<ServerLevel, Budget> BUDGETS = new WeakHashMap<>();

    public interface GuardedShell {
        boolean stannum$replacesCannonTickets();
    }

    public enum Result {
        UNSUPPORTED, READY, WAITING
    }

    private SbwCannonChunkBudget() {}

    public static boolean upstreamChunkLoadingEnabled() {
        if (UpstreamConfig.LEGACY) {
            return true;
        }
        try {
            return UpstreamConfig.VALUE != null && UpstreamConfig.VALUE.get();
        } catch (IllegalStateException unavailable) {
            return false;
        }
    }

    private static final class UpstreamConfig {
        private static final boolean LEGACY;
        private static final ForgeConfigSpec.BooleanValue VALUE;

        static {
            boolean legacy = false;
            ForgeConfigSpec.BooleanValue value = null;
            try {
                Class<?> config = Class.forName("com.atsuishio.superbwarfare.config.server.ProjectileConfig");
                try {
                    Object field = config.getField("PROJECTILE_CHUNK_LOADING").get(null);
                    if (field instanceof ForgeConfigSpec.BooleanValue enabled) {
                        value = enabled;
                    }
                } catch (NoSuchFieldException missingSwitch) {
                    // 0.8.8 has only this field and always loads chunks for cannon shells.
                    legacy = config.getField("ALLOW_PROJECTILE_DESTROY_BLOCKS").getType()
                            == ForgeConfigSpec.BooleanValue.class;
                }
            } catch (ReflectiveOperationException | SecurityException | LinkageError unavailable) {
                // Leave the upstream behavior in control if its configuration cannot be read.
            }
            LEGACY = legacy;
            VALUE = value;
        }
    }

    public static Result prepare(ServerLevel level, Vec3 from, Vec3 velocity) {
        if (from.f_82480_ < level.m_141937_() || from.f_82480_ >= level.m_151558_()) {
            return Result.UNSUPPORTED;
        }
        ServerChunkCache cache = level.m_7726_();
        Result result = visitPath(from.f_82479_, from.f_82481_, from.f_82479_ + velocity.f_82479_,
                from.f_82481_ + velocity.f_82481_, (x, z, destination) -> {
                    long key = ChunkPos.m_45589_(x, z);
                    // A loaded or block-ticking chunk can still freeze entities. Use the level's entity gate.
                    if (cache.m_7131_(x, z) != null
                            && (!destination || level.m_143340_(new BlockPos(x << 4, 0, z << 4)))) {
                        return true;
                    }
                    request(level, cache, x, z, key);
                    return false;
                });
        if (result == Result.WAITING) {
            int x = chunkCoordinate(from.f_82479_);
            int z = chunkCoordinate(from.f_82481_);
            // Keep a remote shell ticking at the boundary while its destination is being prepared.
            request(level, cache, x, z, ChunkPos.m_45589_(x, z));
        }
        return result;
    }

    static Result visitPath(double x0, double z0, double x1, double z1, ChunkCheck check) {
        if (!validCoordinate(x0) || !validCoordinate(z0) || !validCoordinate(x1) || !validCoordinate(z1)) {
            return Result.UNSUPPORTED;
        }
        int x = chunkCoordinate(x0);
        int z = chunkCoordinate(z0);
        int endX = chunkCoordinate(x1);
        int endZ = chunkCoordinate(z1);
        if (Math.abs(endX - x) + Math.abs(endZ - z) > MAX_PATH_STEPS) {
            return Result.UNSUPPORTED;
        }
        int stepX = Integer.compare(endX, x);
        int stepZ = Integer.compare(endZ, z);
        double dx = x1 - x0;
        double dz = z1 - z0;
        double nextX = stepX == 0 ? Double.POSITIVE_INFINITY : ((x + (stepX > 0 ? 1 : 0)) * 16 - x0) / dx;
        double nextZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((z + (stepZ > 0 ? 1 : 0)) * 16 - z0) / dz;
        double strideX = stepX == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dx);
        double strideZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dz);
        boolean ready = true;
        while (x != endX || z != endZ) {
            ready &= check.test(x, z, false);
            if (x != endX && (z == endZ || nextX < nextZ)) {
                x += stepX;
                nextX += strideX;
            } else {
                z += stepZ;
                nextZ += strideZ;
            }
        }
        ready &= check.test(endX, endZ, true);
        return ready ? Result.READY : Result.WAITING;
    }

    @FunctionalInterface
    interface ChunkCheck {
        boolean test(int x, int z, boolean destination);
    }

    private static boolean validCoordinate(double coordinate) {
        return Double.isFinite(coordinate) && Math.abs(coordinate) <= 30_000_000;
    }

    private static int chunkCoordinate(double coordinate) {
        return (int) Math.floor(coordinate) >> 4;
    }

    private static void request(ServerLevel level, ServerChunkCache cache, int x, int z, long key) {
        Budget budget;
        synchronized (BUDGETS) {
            budget = BUDGETS.computeIfAbsent(level, unused -> new Budget());
        }
        if (budget.admit(level.m_46467_(), key)) {
            cache.m_8387_(TICKET, new ChunkPos(x, z), ENTITY_TICKING_RADIUS, key);
        }
    }

    static final class Budget {
        private final Long2LongOpenHashMap expiry = new Long2LongOpenHashMap();
        private long tick = Long.MIN_VALUE;
        private int admitted;

        boolean admit(long now, long key) {
            if (now != tick) {
                tick = now;
                admitted = 0;
                var iterator = expiry.long2LongEntrySet().fastIterator();
                while (iterator.hasNext()) {
                    if (iterator.next().getLongValue() < now) {
                        iterator.remove();
                    }
                }
            }
            if (expiry.containsKey(key)) {
                if (expiry.get(key) - now > 4) {
                    return false;
                }
            } else {
                if (admitted >= NEW_TICKETS_PER_TICK || expiry.size() >= MAX_ACTIVE_TICKETS) {
                    return false;
                }
                admitted++;
            }
            expiry.put(key, now + TICKET_LIFETIME);
            return true;
        }
    }
}
