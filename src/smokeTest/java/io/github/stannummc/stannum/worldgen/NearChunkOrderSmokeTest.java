package io.github.stannummc.stannum.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;

public final class NearChunkOrderSmokeTest {
    private static final long PLAYER = pos(-20, -80);

    public static void main(String[] args) {
        var order = new NearChunkOrder();
        long oldest = pos(-9, -80);
        long near = pos(-19, -80);
        long equalDistance = pos(-21, -80);
        var queue = bucket(oldest, pos(30, 10), near, equalDistance);
        check(next(order, queue, ChunkWorkFocus.NO_PLAYER, 24), oldest);
        check(next(order, queue, PLAYER, 0), oldest);
        check(next(order, queue, PLAYER, 1), oldest);
        check(next(order, queue, PLAYER, 2), near);
        check(next(order, queue, PLAYER, 48), near);
        check(next(order, queue, PLAYER, 48), near);
        check(next(order, queue, PLAYER, 48), oldest);
        check(queue.firstLongKey(), oldest);

        queue = bucket(oldest, pos(0, 30), pos(1, 30), PLAYER);
        check(next(order, queue, PLAYER, 1), PLAYER);
        queue.getAndMoveToFirst(PLAYER);
        check(queue.removeFirst(), PLAYER);
        check(queue.firstLongKey(), oldest);

        check(next(order, bucket(pos(-20, -79), PLAYER), PLAYER, 48), pos(-20, -79));
        check(next(order, bucket(oldest, pos(-13, -80)), PLAYER, 48), oldest);
        check(next(order, bucket(pos(7, -80), near), pos(8, -80), 48), pos(7, -80));
        check(next(order, bucket(pos(Integer.MAX_VALUE, Integer.MAX_VALUE), near), PLAYER, 48), near);
        check(next(order, bucket(oldest), PLAYER, 48), oldest);
        System.out.println("Chunk ordering preserves FIFO ties, bounded search, and periodic FIFO progress.");
    }

    private static long next(NearChunkOrder order, Long2ObjectLinkedOpenHashMap<Long> bucket, long focus, int lookahead) {
        return order.first(bucket, bucket.firstLongKey(), focus, lookahead);
    }

    private static Long2ObjectLinkedOpenHashMap<Long> bucket(long... positions) {
        var bucket = new Long2ObjectLinkedOpenHashMap<Long>();
        for (long position : positions) {
            bucket.put(position, Long.valueOf(position));
        }
        return bucket;
    }

    private static long pos(int x, int z) {
        return (x & 0xffffffffL) | ((long) z << 32);
    }

    private static void check(long actual, long expected) {
        if (actual != expected) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }
}
