package io.github.stannummc.stannum.worldgen;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;

public final class NearChunkOrder {
    public static final int FAST_LANE_RADIUS = 1;
    public static final int FAST_LANE_EXTRA_SLOTS = 1;
    public static final int FAST_LANE_MIN_CAPACITY = 4;
    public static final int TICKET_NEAR_RADIUS = 4;
    public static final int TICKET_REORDER_MIN_SIZE = 16;

    private static final int NEAR_RADIUS = 6;
    private static final int MAX_LOOKAHEAD = 48;
    private static final int MAX_OVERTAKES = 3;
    private int overtakes;

    public long first(Long2ObjectLinkedOpenHashMap<?> bucket, long first, long player, int lookahead) {
        if (overtakes == MAX_OVERTAKES || player == ChunkWorkFocus.NO_PLAYER || lookahead <= 0 || bucket.size() == 1) {
            overtakes = 0;
            return first;
        }

        long firstDistance = distance(first, player);
        if (firstDistance <= 1) {
            overtakes = 0;
            return first;
        }
        if (bucket.containsKey(player)) {
            overtakes++;
            return player;
        }

        long best = first;
        long bestDistance = Math.min(firstDistance, NEAR_RADIUS + 1L);
        var positions = bucket.keySet().iterator();
        positions.nextLong();
        int limit = Math.min(lookahead, MAX_LOOKAHEAD);
        for (int i = 0; i < limit && positions.hasNext(); i++) {
            long position = positions.nextLong();
            long distance = distance(position, player);
            if (distance < bestDistance) {
                best = position;
                bestDistance = distance;
                if (distance == 1) {
                    break;
                }
            }
        }
        overtakes = best == first ? 0 : overtakes + 1;
        return best;
    }

    /**
     * Finds the closest chunk within {@code maxDistance} (Chebyshev) of {@code player} in {@code bucket},
     * scanning at most {@code lookahead} entries, or returns {@link ChunkWorkFocus#NO_PLAYER} if none qualifies.
     * Preserves FIFO tie-breaking when two candidates have equal Chebyshev distance.
     */
    public long findFastLaneNear(Long2ObjectLinkedOpenHashMap<?> bucket, long player, int lookahead, int maxDistance) {
        if (player == ChunkWorkFocus.NO_PLAYER || lookahead <= 0 || maxDistance < 0 || bucket.isEmpty()) {
            return ChunkWorkFocus.NO_PLAYER;
        }
        long first = bucket.firstLongKey();
        long firstDistance = distance(first, player);
        if (firstDistance == 0) {
            return first;
        }
        if (bucket.containsKey(player)) {
            return player;
        }
        if (firstDistance == 1 && maxDistance >= 1) {
            return first;
        }

        long best = firstDistance <= maxDistance ? first : ChunkWorkFocus.NO_PLAYER;
        long bestDistance = firstDistance <= maxDistance ? firstDistance : maxDistance + 1L;
        if (bucket.size() == 1) {
            return best;
        }

        var positions = bucket.keySet().iterator();
        positions.nextLong();
        int limit = Math.min(lookahead, MAX_LOOKAHEAD);
        for (int i = 0; i < limit && positions.hasNext(); i++) {
            long position = positions.nextLong();
            long dist = distance(position, player);
            if (dist < bestDistance) {
                best = position;
                bestDistance = dist;
                if (dist <= 1) {
                    break;
                }
            }
        }
        return best;
    }

    /**
     * Partitions {@code toUpdate} into {@code out[0..count)} with chunks within {@code maxNearDistance}
     * of {@code player} ordered by ascending Chebyshev distance (stable FIFO ties), followed by all
     * remaining chunks in their original iteration order.
     */
    public static int partitionNearFirst(LongSet toUpdate, long player, int maxNearDistance, long[] out) {
        int size = toUpdate.size();
        if (size <= 0 || out.length < size) {
            return 0;
        }
        int nearEnd = 0;
        int farStart = size;
        LongIterator raw = toUpdate.iterator();
        while (raw.hasNext() && nearEnd < farStart) {
            long pos = raw.nextLong();
            if (distance(pos, player) <= maxNearDistance) {
                out[nearEnd++] = pos;
            } else {
                out[--farStart] = pos;
            }
        }
        int actualCount = nearEnd + (size - farStart);
        if (farStart > nearEnd) {
            System.arraycopy(out, farStart, out, nearEnd, size - farStart);
        }
        // Reverse the far segment in-place so distant chunks retain exact original iteration order.
        for (int lo = nearEnd, hi = actualCount - 1; lo < hi; lo++, hi--) {
            long tmp = out[lo];
            out[lo] = out[hi];
            out[hi] = tmp;
        }
        // Stable insertion sort on near chunks (at most (2 * 4 + 1)^2 = 81 entries).
        for (int i = 1; i < nearEnd; i++) {
            long candidate = out[i];
            long candidateDist = distance(candidate, player);
            int j = i - 1;
            while (j >= 0 && distance(out[j], player) > candidateDist) {
                out[j + 1] = out[j];
                j--;
            }
            out[j + 1] = candidate;
        }
        return actualCount;
    }

    public static long distance(long a, long b) {
        long dx = (long) (int) a - (int) b;
        long dz = (a >> 32) - (b >> 32);
        return Math.max(Math.abs(dx), Math.abs(dz));
    }
}
