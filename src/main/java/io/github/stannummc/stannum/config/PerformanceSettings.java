package io.github.stannummc.stannum.config;

/** Runtime budgets derived from the JVM heap and processor count. */
public final class PerformanceSettings {
    public static final String PROFILE_PROPERTY = "stannum.profile";
    public static final String STARTUP_MODE_PROPERTY = "stannum.startupMode";
    public static final String LEGACY_TIER_PROPERTY = "stannum.tier";
    public static final int LOW_MEMORY_HEAP_MIB = 3600;
    public static final int TIGHT_MEMORY_HEAP_MIB = 3200;
    public static final int LOW_CORE_THREADS = 6;

    private static final Profile ACTIVE = resolveCurrentRuntime();

    private PerformanceSettings() {}

    public record Profile(
            boolean autoDetected,
            boolean lowMemory,
            boolean lowCores,
            int detectedMaxHeapMiB,
            int detectedProcessors,
            int audioCacheMiB,
            boolean parallelModels,
            int nearChunkLookahead,
            int regionReservePercent,
            int clonedSectionCacheLimit
    ) {}

    public static Profile active() {
        return ACTIVE;
    }

    private static Profile resolveCurrentRuntime() {
        String override = System.getProperty(PROFILE_PROPERTY);
        if (override == null || override.isBlank()) {
            override = System.getProperty(STARTUP_MODE_PROPERTY);
        }
        if (override == null || override.isBlank()) {
            override = System.getProperty(LEGACY_TIER_PROPERTY);
        }
        Runtime runtime = Runtime.getRuntime();
        return resolve(runtime.maxMemory(), runtime.availableProcessors(), override);
    }

    public static Profile resolve(long maxMemoryBytes, int availableProcessors, String overrideMode) {
        int heapMiB = maxMemoryBytes <= 0 || maxMemoryBytes == Long.MAX_VALUE
                ? 4096
                : (int) Math.min(65536L, Math.round(maxMemoryBytes / (1024.0 * 1024.0)));
        int processors = Math.max(1, availableProcessors);
        String mode = overrideMode == null ? "" : overrideMode.strip();
        boolean performanceOverride = "performance".equalsIgnoreCase(mode) || "high".equalsIgnoreCase(mode);
        boolean lowMemory = !performanceOverride && heapMiB <= LOW_MEMORY_HEAP_MIB;
        boolean lowCores = processors <= LOW_CORE_THREADS;
        int audioCacheMiB = !lowMemory ? 20 : (heapMiB <= TIGHT_MEMORY_HEAP_MIB ? 6 : 10);
        return new Profile(
                !performanceOverride,
                lowMemory,
                lowCores,
                heapMiB,
                processors,
                audioCacheMiB,
                !lowMemory && !lowCores,
                lowCores ? 24 : 48,
                lowMemory ? 50 : 100,
                lowMemory ? 512 : 1536
        );
    }
}
