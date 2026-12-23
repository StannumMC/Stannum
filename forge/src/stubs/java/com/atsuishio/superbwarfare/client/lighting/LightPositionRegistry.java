package com.atsuishio.superbwarfare.client.lighting;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
public final class LightPositionRegistry {
    private static Long2LongOpenHashMap sparks;
    private static LongOpenHashSet active;
    private static LongArrayList expiredBuf;
    private static long currentTick;
    public static void putSpark(long pos, int maxLevel, int minLevel, int duration) {}
    public static int getLevel(long pos) { return -1; }
    public static boolean isEmpty() { return true; }
    public static void removeSpark(long pos) {}
    public static void tick() {}
    public static void clear() {}
}
