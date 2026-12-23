package io.github.stannummc.stannum.compat.goety.entity;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.level.LevelEvent;

import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class GoetyOwnerCrownCache {
    public static final int BIT_FROST_CROWN = 0;
    public static final int BIT_WIND_CROWN = 1;
    public static final int BIT_STORM_CROWN = 2;
    public static final int BIT_WILD_CROWN = 3;
    public static final int BIT_AMETHYST_NECKLACE = 4;
    public static final int BIT_NETHER_CROWN = 5;
    public static final int BIT_ABYSS_CROWN = 6;
    public static final int BIT_VOID_CROWN = 7;
    public static final int BIT_UNDEAD_CROWN = 8;
    public static final int BIT_NECRO_CROWN = 9;
    public static final int BIT_NAMELESS_CROWN = 10;
    public static final int BIT_ABYSS_ROBES = 11;
    public static final int BIT_WILD_ROBE = 12;
    public static final int BIT_GEO_ROBE = 13;
    public static final int BIT_FROST_ROBES = 14;
    public static final int BIT_WIND_ROBES = 15;
    public static final int BIT_WINDY_ROBES = 16;
    public static final int BIT_STORM_ROBES = 17;
    public static final int BIT_NETHER_ROBE = 18;
    public static final int BIT_VOID_ROBE = 19;
    public static final int BIT_UNDEAD_CAPE = 20;
    public static final int BIT_NECRO_CAPE = 21;
    public static final int BIT_NAMELESS_CAPE = 22;
    public static final int BIT_UNHOLY_HAT = 23;
    public static final int BIT_UNHOLY_ROBE = 24;
    public static final int BIT_DARK_ROBE = 25;
    public static final int BIT_MAGIC_HAT = 26;
    public static final int BIT_ILLUSION_ROBE = 27;
    public static final int BIT_WITCH_HAT = 28;
    public static final int BIT_WITCH_ROBE = 29;
    public static final int BIT_WARLOCK_ROBE = 30;

    private static final int UNKNOWN = -1;
    private static final AtomicInteger CLEAR_EPOCH = new AtomicInteger();
    private static final ThreadLocal<ThreadCache> THREAD_CACHE = ThreadLocal.withInitial(ThreadCache::new);

    private GoetyOwnerCrownCache() {
    }

    public static void onLevelUnload(LevelEvent.Unload event) {
        CLEAR_EPOCH.incrementAndGet();
        THREAD_CACHE.get().map.clear();
    }

    /**
     * Returns 1 for cached true, 0 for cached false, or -1 if not yet evaluated in this player tick.
     */
    public static int getCached(Player player, int bit) {
        Level level = player.level();
        if (level == null) {
            return UNKNOWN;
        }
        Stamp stamp = getOrResetStamp(player, level, false);
        if (stamp == null) {
            return UNKNOWN;
        }
        long mask = 1L << bit;
        if ((stamp.knownMask & mask) == 0L) {
            return UNKNOWN;
        }
        return (stamp.valueMask & mask) != 0L ? 1 : 0;
    }

    public static void putCached(Player player, int bit, boolean value) {
        Level level = player.level();
        if (level == null) {
            return;
        }
        Stamp stamp = getOrResetStamp(player, level, true);
        long mask = 1L << bit;
        stamp.knownMask |= mask;
        if (value) {
            stamp.valueMask |= mask;
        } else {
            stamp.valueMask &= ~mask;
        }
    }

    private static Stamp getOrResetStamp(Player player, Level level, boolean createIfAbsent) {
        ThreadCache tc = THREAD_CACHE.get();
        int epoch = CLEAR_EPOCH.get();
        if (tc.epoch != epoch) {
            tc.map.clear();
            tc.epoch = epoch;
        }
        int tick = player.tickCount;
        long gameTime = level.getGameTime();
        Stamp stamp = tc.map.get(player);
        if (stamp == null) {
            if (!createIfAbsent) {
                return null;
            }
            if (tc.map.size() > 64) {
                tc.map.clear();
            }
            stamp = new Stamp(tick, gameTime);
            tc.map.put(player, stamp);
            return stamp;
        }
        if (stamp.tickCount != tick || stamp.gameTime != gameTime) {
            stamp.tickCount = tick;
            stamp.gameTime = gameTime;
            stamp.knownMask = 0L;
            stamp.valueMask = 0L;
        }
        return stamp;
    }

    private static final class ThreadCache {
        int epoch = CLEAR_EPOCH.get();
        final WeakHashMap<Player, Stamp> map = new WeakHashMap<>(8);
    }

    private static final class Stamp {
        int tickCount;
        long gameTime;
        long knownMask;
        long valueMask;

        Stamp(int tickCount, long gameTime) {
            this.tickCount = tickCount;
            this.gameTime = gameTime;
        }
    }
}
