package io.github.stannummc.stannum.compat;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

public record FrameStatistics(double average, double low, double pointOneLow, double smooth) {
    public interface Sample {
        long timestamp();
        long deltaNanos();
    }

    /** Called inside FrameCounter.onFrame, after expiring old samples and advancing its clock. */
    public static FrameStatistics compute(Deque<?> samples, long now) {
        if (samples.getClass() != ArrayDeque.class) return null;
        int n = samples.size();
        if (n == 0 || n > 65536) return null;
        long[] durations = new long[n];
        long total = 0, recent = 0;
        int count = 0, used = 0;
        for (Object value : samples) {
            if (!(value instanceof Sample sample) || used == n) return null;
            long delta = sample.deltaNanos();
            durations[used++] = delta;
            total += delta;
            if (now - sample.timestamp() <= 500_000_000L) {
                recent += delta;
                count++;
            }
        }
        if (used != n) return null;
        Arrays.sort(durations);
        return new FrameStatistics((double) (n * 1_000_000_000L) / total, percentile(durations, 1.0),
                percentile(durations, 0.1), count == 0 ? 0 : 1.0e9 / (recent / (double) count));
    }

    private static double percentile(long[] sorted, double percent) {
        int count = Math.max(1, (int) Math.ceil(sorted.length * (percent / 100.0)));
        long total = 0;
        for (int i = sorted.length - count; i < sorted.length; i++) total += sorted[i];
        return 1.0e9 / (total / (double) count);
    }
}
