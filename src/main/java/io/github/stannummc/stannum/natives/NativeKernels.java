package io.github.stannummc.stannum.natives;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.lang.ref.Cleaner;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class NativeKernels {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/Native");
    public static final int ABI_VERSION = 8;
    public static final int FEATURE_AVX2_FMA = 1;
    static final int OK = 0;
    static final int SKIP = 1;
    static final int POOL_FULL = -3;
    static final int SKIP_BATCH = -4;

    private static final String WINDOWS_LIB = "velox.dll";
    private static final String WINDOWS_RESOURCE = "/META-INF/stannum/native/windows-x86_64/" + WINDOWS_LIB;
    private static final String LINUX_LIB = "libvelox.so";
    private static final String LINUX_RESOURCE = "/META-INF/stannum/native/linux-x86_64/" + LINUX_LIB;

    private static final boolean ENABLED = Boolean.parseBoolean(System.getProperty("stannum.native", "true"));
    private static final boolean TRACE = Boolean.getBoolean("stannum.nativeTrace");
    private static final AtomicInteger FAILED = new AtomicInteger();
    private static final AtomicBoolean DIRECT_OOM_REPORTED = new AtomicBoolean();
    private static volatile boolean libraryInitStarted;

    enum Kernel {
        // Active ABI 7 kernels (default enabled)
        ENTITY("nativeTacZ", "entity", true),
        FOIL_ENTITY("nativeTacZFoil", "foilEntity", true),
        ENTITY_ARENA("nativeEntityArena", "entityArena", true),
        NOISE_BATCH("nativeNoiseBatch", "noiseBatch", true),
        XHFP_TERRAIN("nativeXhfpTerrain", "xhfpTerrain", true),
        SORT_DIRECT("nativeSortDirect", "sortDirect", true),
        MESH("nativeMeshUnpack", "meshUnpack", true),
        SORT("nativeQuadSort", "quadSort", true),
        IMMEDIATE_SORT("nativeImmediateQuadSort", "immediateQuadSort", true),
        // Retired / regressive kernels (default disabled; can still be toggled explicitly)
        PERLIN("nativePerlin", "perlin", false),
        DENSE_MESH("nativeDenseMesh", "denseMesh", false),
        WEATHER("nativeWeather", "weather", false);

        final String property;
        final int bit;
        final boolean enabled;
        volatile boolean reported;

        Kernel(String legacyProperty, String nativeShort, boolean defaultEnabled) {
            this.property = legacyProperty;
            this.bit = 1 << ordinal();
            String oldProp = System.getProperty("stannum." + legacyProperty);
            String newProp = System.getProperty("stannum.native." + nativeShort);
            boolean value = defaultEnabled;
            if (oldProp != null) {
                value = Boolean.parseBoolean(oldProp);
            }
            if (newProp != null) {
                value = Boolean.parseBoolean(newProp);
            }
            this.enabled = value;
        }
    }

    private NativeKernels() {}

    private static final class Library {
        static final LoadResult RESULT = hasBundledNativeLibrary() ? load() : new LoadResult(false, 0, 0, "");
        static final boolean LOADED = RESULT.loaded;
        static final int ABI = RESULT.abi;
        static final int CPU_FEATURES = RESULT.cpuFeatures;
        static final String LIB_NAME = RESULT.libName;
    }

    private static final class BundledProbe {
        static final boolean PRESENT = probeBundledResource();
    }

    private static final class HandleCleaner {
        static final Cleaner INSTANCE = Cleaner.create();
    }

    static Cleaner.Cleanable registerHandle(Object handle, Runnable cleanup) {
        return HandleCleaner.INSTANCE.register(handle, cleanup);
    }

    record LoadResult(boolean loaded, int abi, int cpuFeatures, String libName) {}

    /**
     * Fast, zero-side-effect check for whether a native library is configured via {@code -Dstannum.nativeLibrary}
     * or bundled in the JAR for this platform. Safe to call during Mixin plugin initialization: never triggers
     * {@code Library.<clinit>}, extraction, or {@link System#load(String)}.
     */
    public static boolean hasBundledNativeLibrary() {
        if (!ENABLED) {
            return false;
        }
        try {
            String override = System.getProperty("stannum.nativeLibrary", "");
            if (!override.isEmpty()) {
                return true;
            }
        } catch (SecurityException ignored) {
            // Fall through to bundled resource probe.
        }
        return BundledProbe.PRESENT;
    }

    static boolean isLibraryInitStarted() {
        return libraryInitStarted;
    }

    private static boolean probeBundledResource() {
        try {
            String resourcePath = platformResourcePath();
            return resourcePath != null && NativeKernels.class.getResource(resourcePath) != null;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static String platformResourcePath() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (!(arch.equals("amd64") || arch.equals("x86_64"))) {
            return null;
        }
        if (os.startsWith("windows")) {
            return WINDOWS_RESOURCE;
        }
        if (os.contains("linux")) {
            return LINUX_RESOURCE;
        }
        return null;
    }

    public static boolean isAvailable() {
        return ENABLED && Library.LOADED;
    }

    public static int getAbiVersion() {
        return Library.LOADED ? Library.ABI : 0;
    }

    public static int getCpuFeatures() {
        return Library.LOADED ? Library.CPU_FEATURES : 0;
    }

    public static boolean hasAvx2Fma() {
        return (getCpuFeatures() & FEATURE_AVX2_FMA) != 0;
    }

    static boolean available(Kernel kernel) {
        return ENABLED && kernel.enabled && (FAILED.get() & kernel.bit) == 0 && Library.LOADED;
    }

    /**
     * Allocates a little-endian direct {@link ByteBuffer}, returning {@code null} on negative sizes or
     * {@link OutOfMemoryError} so callers degrade cleanly to pure Java under tight {@code -XX:MaxDirectMemorySize}.
     */
    public static ByteBuffer tryAllocateDirect(int bytes) {
        if (bytes < 0) {
            return null;
        }
        try {
            return ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        } catch (OutOfMemoryError oom) {
            if (DIRECT_OOM_REPORTED.compareAndSet(false, true)) {
                OptimizationWarnings.fallback("nativeDirectMemory", "DirectByteBuffer", oom);
            }
            return null;
        }
    }

    static ByteBuffer buffer(int bytes) {
        return tryAllocateDirect(bytes);
    }

    static long directAddress(ByteBuffer buffer) {
        return buffer != null && buffer.isDirect() ? MemoryUtil.memAddress0(buffer) : 0L;
    }

    static int directCapacity(ByteBuffer buffer) {
        return buffer != null && buffer.isDirect() ? buffer.capacity() : -1;
    }

    // ============================= ENTITY ARENA & LEGACY ENTITY =============================

    static long allocGeometryHandle(long srcPtr, int byteLen) {
        try {
            long result = allocGeometry(srcPtr, byteLen);
            if (result > 0L) {
                markUsed(Kernel.ENTITY_ARENA);
                return result;
            }
            if (result != POOL_FULL) {
                fail(Kernel.ENTITY_ARENA, new IllegalStateException("allocGeometry failed with status " + result));
            }
            return 0L;
        } catch (LinkageError failure) {
            fail(Kernel.ENTITY_ARENA, failure);
            return 0L;
        }
    }

    static void freeGeometryHandle(long handle) {
        if (handle <= 0L || !Library.LOADED) {
            return;
        }
        try {
            freeGeometry(handle);
        } catch (LinkageError ignored) {
            // Shutdown or unloaded library
        }
    }

    static int queryGeometryVertices(long handle) {
        try {
            return geometryVertices(handle);
        } catch (LinkageError failure) {
            fail(Kernel.ENTITY_ARENA, failure);
            return -1;
        }
    }

    static boolean writePart56(long handle,
                               float m00, float m10, float m20, float m30,
                               float m01, float m11, float m21, float m31,
                               float m02, float m12, float m22, float m32,
                               long outPtr, int outCapBytes, long foilPtr, int foilCapBytes,
                               int color, int overlay, int light, int entityIds, short item,
                               int formatFlags) {
        try {
            return completed(Kernel.ENTITY_ARENA, writeEntityPart56(
                    handle, m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                    outPtr, outCapBytes, foilPtr, foilCapBytes, color, overlay, light, entityIds, item, formatFlags));
        } catch (LinkageError failure) {
            fail(Kernel.ENTITY_ARENA, failure);
            return false;
        }
    }

    static boolean writePart36(long handle,
                               float m00, float m10, float m20, float m30,
                               float m01, float m11, float m21, float m31,
                               float m02, float m12, float m22, float m32,
                               float n00, float n10, float n20,
                               float n01, float n11, float n21,
                               float n02, float n12, float n22,
                               long outPtr, int outCapBytes, long foilPtr, int foilCapBytes,
                               int color, int overlay, int light, int formatFlags) {
        try {
            return completed(Kernel.ENTITY_ARENA, writeEntityPart36(
                    handle, m00, m10, m20, m30, m01, m11, m21, m31, m02, m12, m22, m32,
                    n00, n10, n20, n01, n11, n21, n02, n12, n22,
                    outPtr, outCapBytes, foilPtr, foilCapBytes, color, overlay, light, formatFlags));
        } catch (LinkageError failure) {
            fail(Kernel.ENTITY_ARENA, failure);
            return false;
        }
    }

    static int writeBatch(long cmdPtr, int cmdCount, long outPtr, int outCapBytes,
                          long foilPtr, int foilCapBytes, int formatFlags) {
        try {
            int result = writeEntityBatch(cmdPtr, cmdCount, outPtr, outCapBytes, foilPtr, foilCapBytes, formatFlags);
            if (result >= 0) {
                markUsed(Kernel.ENTITY_ARENA);
                return result;
            }
            if (result != SKIP_BATCH) {
                fail(Kernel.ENTITY_ARENA, new IllegalStateException("writeEntityBatch failed with status " + result));
            }
            return -1;
        } catch (LinkageError failure) {
            fail(Kernel.ENTITY_ARENA, failure);
            return -1;
        }
    }

    static boolean entity(Kernel kernel, ByteBuffer source, int floats, long destination, long positionTex,
                          int vertices, boolean fused,
                          int color, int overlay, int light, int entityIds, short item) {
        try {
            return completed(kernel, writeEntityRaw(directAddress(source), directCapacity(source), floats,
                    destination, positionTex, vertices, fused, color, overlay, light, entityIds, item));
        } catch (LinkageError failure) {
            fail(kernel, failure);
            return false;
        }
    }

    // ============================= BATCH NOISE & LEGACY PERLIN =============================

    static long registerPerlinHandle(long octavesPtr, int byteLen, int octaveCount) {
        try {
            long result = registerPerlin(octavesPtr, byteLen, octaveCount);
            if (result > 0L) {
                markUsed(Kernel.NOISE_BATCH);
                return result;
            }
            if (result != POOL_FULL) {
                fail(Kernel.NOISE_BATCH, new IllegalStateException("registerPerlin failed with status " + result));
            }
            return 0L;
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return 0L;
        }
    }

    static long registerBlendedHandle(long octavesPtr, int byteLen, long presentMask,
                                      double xzMultiplier, double yMultiplier,
                                      double xzFactor, double yFactor, double smearScaleMultiplier) {
        try {
            long result = registerBlended(octavesPtr, byteLen, presentMask,
                    xzMultiplier, yMultiplier, xzFactor, yFactor, smearScaleMultiplier);
            if (result > 0L) {
                markUsed(Kernel.NOISE_BATCH);
                return result;
            }
            if (result != POOL_FULL) {
                fail(Kernel.NOISE_BATCH, new IllegalStateException("registerBlended failed with status " + result));
            }
            return 0L;
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return 0L;
        }
    }

    static long registerNormalNoiseHandle(long octavesPtr, int byteLen, int firstCount, int secondCount,
                                          double overallValueFactor) {
        try {
            long result = registerNormalNoise(octavesPtr, byteLen, firstCount, secondCount, overallValueFactor);
            if (result > 0L) {
                markUsed(Kernel.NOISE_BATCH);
                return result;
            }
            if (result != POOL_FULL) {
                fail(Kernel.NOISE_BATCH, new IllegalStateException("registerNormalNoise failed with status " + result));
            }
            return 0L;
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return 0L;
        }
    }

    static boolean evalNormalCoordsRaw(long handle, long xPtr, long yPtr, long zPtr, long outPtr, int count) {
        try {
            return completed(Kernel.NOISE_BATCH, evalNormalCoords(handle, xPtr, yPtr, zPtr, outPtr, count));
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return false;
        }
    }

    static boolean evalNormalGridRaw(long handle, double x0, double dx, int nx,
                                     double y0, double dy, int ny, double z0, double dz, int nz,
                                     int order, long outPtr, int outCapBytes) {
        try {
            return completed(Kernel.NOISE_BATCH,
                    evalNormalGrid(handle, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, outPtr, outCapBytes));
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return false;
        }
    }

    static void freeNoiseHandle(long handle) {
        if (handle <= 0L || !Library.LOADED) {
            return;
        }
        try {
            freeNoise(handle);
        } catch (LinkageError ignored) {
            // Shutdown or unloaded library
        }
    }

    static boolean evalPerlinCoordsRaw(long handle, long xPtr, long yPtr, long zPtr, long outPtr, int count,
                                       double yScale, double yLimit, boolean useOrigin) {
        try {
            return completed(Kernel.NOISE_BATCH,
                    evalPerlinCoords(handle, xPtr, yPtr, zPtr, outPtr, count, yScale, yLimit, useOrigin));
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return false;
        }
    }

    static boolean evalPerlinGridRaw(long handle, double x0, double dx, int nx,
                                     double y0, double dy, int ny, double z0, double dz, int nz,
                                     int order, double yScale, double yLimit, boolean useOrigin,
                                     long outPtr, int outCapBytes) {
        try {
            return completed(Kernel.NOISE_BATCH,
                    evalPerlinGrid(handle, x0, dx, nx, y0, dy, ny, z0, dz, nz,
                            order, yScale, yLimit, useOrigin, outPtr, outCapBytes));
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return false;
        }
    }

    static boolean evalBlendedCoordsRaw(long handle, long xPtr, long yPtr, long zPtr, long outPtr, int count) {
        try {
            return completed(Kernel.NOISE_BATCH, evalBlendedCoords(handle, xPtr, yPtr, zPtr, outPtr, count));
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return false;
        }
    }

    static boolean evalBlendedGridRaw(long handle, int x0, int dx, int nx,
                                      int y0, int dy, int ny, int z0, int dz, int nz,
                                      int order, long outPtr, int outCapBytes) {
        try {
            return completed(Kernel.NOISE_BATCH,
                    evalBlendedGrid(handle, x0, dx, nx, y0, dy, ny, z0, dz, nz, order, outPtr, outCapBytes));
        } catch (LinkageError failure) {
            fail(Kernel.NOISE_BATCH, failure);
            return false;
        }
    }

    static boolean perlin(ByteBuffer data, ByteBuffer output, int count, double x, double y, double z,
                          double yScale, double yLimit, boolean useOrigin, boolean weighted) {
        try {
            return completed(Kernel.PERLIN, sampleOctavesRaw(
                    directAddress(data), directCapacity(data),
                    directAddress(output), directCapacity(output),
                    count, x, y, z, yScale, yLimit, useOrigin, weighted));
        } catch (LinkageError failure) {
            fail(Kernel.PERLIN, failure);
            return false;
        }
    }

    // ============================= TERRAIN (XHFP S2 + DIRECT SORT A1 + RUNS) =============================

    static boolean finalizeXhfp(long bufPtr, int bufCapBytes, int startByte, int quadCount) {
        try {
            return completed(Kernel.XHFP_TERRAIN,
                    finalizeXhfTerrainQuads(bufPtr, bufCapBytes, startByte, quadCount));
        } catch (LinkageError failure) {
            fail(Kernel.XHFP_TERRAIN, failure);
            return false;
        }
    }

    static boolean sortDirect(long vertPtr, int vertStartByte, int vertexStride, int quadCount,
                              float camX, float camY, float camZ, int sortMode,
                              long outCentersPtr, long outIndexPtr, int outIndexCapBytes, boolean indexU32) {
        try {
            return completed(Kernel.SORT_DIRECT, sortQuadsDirect(
                    vertPtr, vertStartByte, vertexStride, quadCount,
                    camX, camY, camZ, sortMode, outCentersPtr, outIndexPtr, outIndexCapBytes, indexU32));
        } catch (LinkageError failure) {
            fail(Kernel.SORT_DIRECT, failure);
            return false;
        }
    }

    static boolean sortCentersDirect(long centersPtr, int quadCount,
                                     float camX, float camY, float camZ, int sortMode,
                                     long outIndexPtr, int outIndexCapBytes, boolean indexU32) {
        try {
            return completed(Kernel.SORT_DIRECT, sortQuadCentersDirect(
                    centersPtr, quadCount, camX, camY, camZ, sortMode, outIndexPtr, outIndexCapBytes, indexU32));
        } catch (LinkageError failure) {
            fail(Kernel.SORT_DIRECT, failure);
            return false;
        }
    }

    static boolean unpack(ByteBuffer input, ByteBuffer output, int bits) {
        try {
            return completed(Kernel.MESH, unpackSectionRunsRaw(
                    directAddress(input), directCapacity(input),
                    directAddress(output), directCapacity(output), bits));
        } catch (LinkageError failure) {
            fail(Kernel.MESH, failure);
            return false;
        }
    }

    static boolean unpackDense(ByteBuffer input, ByteBuffer output, int bits) {
        try {
            return completed(Kernel.DENSE_MESH, unpackSectionDenseRaw(
                    directAddress(input), directCapacity(input),
                    directAddress(output), directCapacity(output), bits));
        } catch (LinkageError failure) {
            fail(Kernel.DENSE_MESH, failure);
            return false;
        }
    }

    static boolean sort(ByteBuffer workspace, int count, boolean primitive) {
        Kernel kernel = primitive ? Kernel.IMMEDIATE_SORT : Kernel.SORT;
        try {
            return completed(kernel, sortQuadsRaw(
                    directAddress(workspace), directCapacity(workspace), count, primitive));
        } catch (LinkageError failure) {
            fail(kernel, failure);
            return false;
        }
    }

    static boolean weather(ByteBuffer output, int minX, int minZ, boolean snow) {
        try {
            return completed(Kernel.WEATHER, fillWeatherColumnsRaw(
                    directAddress(output), directCapacity(output), minX, minZ, snow));
        } catch (LinkageError failure) {
            fail(Kernel.WEATHER, failure);
            return false;
        }
    }

    static void rejectWeatherSamples() {
        fail(Kernel.WEATHER, new IllegalStateException("Weather batch differed from the active Java RandomSource"));
    }

    private static boolean completed(Kernel kernel, int status) {
        if (status == OK) {
            markUsed(kernel);
            return true;
        }
        if (status != SKIP) {
            String detail = switch (status) {
                case -1 -> "invalid buffer or layout";
                case -2 -> "caught a Rust panic";
                case -3 -> "native pool full";
                default -> "unexpected status " + status;
            };
            fail(kernel, new IllegalStateException(detail));
        }
        return false;
    }

    private static void markUsed(Kernel kernel) {
        if (TRACE && !kernel.reported) {
            reportFirstCall(kernel);
        }
    }

    private static synchronized void reportFirstCall(Kernel kernel) {
        if (!kernel.reported) {
            kernel.reported = true;
            LOGGER.info("Velox Rust kernel used: {}", kernel.property);
        }
    }

    private static void fail(Kernel kernel, Throwable failure) {
        int previous = FAILED.getAndUpdate(flags -> flags | kernel.bit);
        if ((previous & kernel.bit) == 0) {
            OptimizationWarnings.fallback(kernel.property, Library.LIB_NAME, failure);
        }
    }

    private static LoadResult load() {
        libraryInitStarted = true;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        if (!(arch.equals("amd64") || arch.equals("x86_64"))) {
            return new LoadResult(false, 0, 0, WINDOWS_LIB);
        }
        final String libName;
        final String resourcePath;
        final String platformLabel;
        final String tempSuffix;
        if (os.startsWith("windows")) {
            libName = WINDOWS_LIB;
            resourcePath = WINDOWS_RESOURCE;
            platformLabel = "Windows x64";
            tempSuffix = ".dll";
        } else if (os.contains("linux")) {
            libName = LINUX_LIB;
            resourcePath = LINUX_RESOURCE;
            platformLabel = "Linux x64";
            tempSuffix = ".so";
        } else {
            return new LoadResult(false, 0, 0, WINDOWS_LIB);
        }
        return loadFrom(System.getProperty("stannum.nativeLibrary", ""), resourcePath, libName, platformLabel, tempSuffix);
    }

    static LoadResult loadFrom(String override, String resourcePath, String libName, String platformLabel, String tempSuffix) {
        try {
            Path path = override == null || override.isEmpty()
                    ? extract(resourcePath, libName, tempSuffix)
                    : Path.of(override).toAbsolutePath();
            if (path == null) {
                LOGGER.debug("No bundled Velox Rust native library ({}) in this build", libName);
                return new LoadResult(false, 0, 0, libName);
            }
            System.load(path.toString());
            int actualAbi = abiVersion();
            if (actualAbi != ABI_VERSION) {
                throw new UnsatisfiedLinkError("Expected native ABI " + ABI_VERSION + ", found " + actualAbi);
            }
            int features = cpuFeatures();
            String simdLabel = (features & FEATURE_AVX2_FMA) != 0 ? "AVX2+FMA" : "SSE2";
            LOGGER.info("Velox Rust kernels loaded (ABI {}, {}, SIMD={})", actualAbi, platformLabel, simdLabel);
            return new LoadResult(true, actualAbi, features, libName);
        } catch (Exception | LinkageError | OutOfMemoryError failure) {
            if (isApplicationControlBlocked(failure)) {
                OptimizationWarnings.fallback(
                        "nativeLibrary",
                        libName,
                        failure,
                        NATIVE_POLICY_BLOCKED_HINT,
                        "Native library was blocked by Windows Application Control (Smart App Control / WDAC); "
                                + "automatically switched to pure-Java optimization mode (safe to play; do not disable "
                                + "Windows Smart App Control). Add -Dstannum.native=false or use the pure-Java "
                                + "build to hide this notice");
            } else {
                OptimizationWarnings.fallback("nativeLibrary", libName, failure);
            }
            return new LoadResult(false, 0, 0, libName);
        }
    }

    public static final String NATIVE_POLICY_BLOCKED_HINT = "stannum.warning.native_policy_blocked";

    /**
     * Detects Windows Smart App Control / WDAC / Group Policy DLL load blocks
     * (Win32 {@code ERROR_ACCESS_DISABLED_BY_POLICY} / 4551 / 1260) across localized OS messages.
     */
    static boolean isApplicationControlBlocked(Throwable failure) {
        Throwable cursor = failure;
        for (int depth = 0; cursor != null && depth < 8; depth++) {
            if (cursor instanceof UnsatisfiedLinkError) {
                String msg = cursor.getMessage();
                if (msg != null && !msg.isEmpty()) {
                    if (msg.contains("应用程序控制策略")
                            || msg.contains("應用程式控制原則")
                            || msg.contains("應用程式控制策略")
                            || msg.contains("アプリケーション制御ポリシー")
                            || msg.contains("애플리케이션 제어 정책")
                            || msg.contains("组策略阻止")
                            || msg.contains("软件限制策略")
                            || msg.contains("軟體限制原則")) {
                        return true;
                    }
                    String lower = msg.toLowerCase(Locale.ROOT);
                    if (lower.contains("application control policy")
                            || lower.contains("smart app control")
                            || lower.contains("blocked by group policy")
                            || lower.contains("software restriction policy")
                            || lower.contains("anwendungssteuerungsrichtlinie")
                            || lower.contains("contrôle d'application")
                            || lower.contains("contrôle des applications")
                            || lower.contains("управления приложениями")
                            || lower.contains("control de aplicaciones")) {
                        return true;
                    }
                }
            }
            Throwable next = cursor.getCause();
            if (next == cursor) {
                break;
            }
            cursor = next;
        }
        return false;
    }

    @FunctionalInterface
    interface FileMover {
        void move(Path source, Path target, CopyOption... options) throws IOException;
    }

    static void moveExtractedLibrary(Path staging, Path library, byte[] content) throws IOException {
        moveExtractedLibrary(staging, library, content, Files::move);
    }

    static void moveExtractedLibrary(Path staging, Path library, byte[] content, FileMover mover) throws IOException {
        try {
            try {
                mover.move(staging, library, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (AtomicMoveNotSupportedException | UnsupportedOperationException ignored) {
                // Retry without ATOMIC_MOVE on non-atomic temp filesystems (RAM-disk / network temp dir).
            }
            mover.move(staging, library, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            if (!matches(library, content)) {
                throw failure;
            }
        }
    }

    private static Path extract(String resourcePath, String libName, String suffix)
            throws IOException, NoSuchAlgorithmException {
        byte[] content;
        try (var input = NativeKernels.class.getResourceAsStream(resourcePath)) {
            if (input == null) {
                return null;
            }
            content = input.readAllBytes();
        }
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        Path dir = Path.of(System.getProperty("java.io.tmpdir"), "velox-native", hash).toAbsolutePath();
        Files.createDirectories(dir);
        Path library = dir.resolve(libName);
        if (matches(library, content)) {
            return library;
        }
        Path staging = Files.createTempFile(dir, "extract-", suffix);
        try {
            Files.write(staging, content);
            moveExtractedLibrary(staging, library, content);
            return library;
        } finally {
            Files.deleteIfExists(staging);
        }
    }

    private static boolean matches(Path path, byte[] content) throws IOException {
        return Files.isRegularFile(path) && Files.size(path) == content.length
                && Arrays.equals(content, Files.readAllBytes(path));
    }

    // ============================= JNI DECLARATIONS (ABI 7 RAW PTR) =============================

    private static native int abiVersion();

    private static native int cpuFeatures();

    private static native long allocGeometry(long srcPtr, int byteLen);

    private static native int freeGeometry(long handle);

    private static native int geometryVertices(long handle);

    private static native int writeEntityPart56(
            long handle,
            float m00, float m10, float m20, float m30,
            float m01, float m11, float m21, float m31,
            float m02, float m12, float m22, float m32,
            long outPtr, int outCapBytes, long foilPtr, int foilCapBytes,
            int color, int overlay, int light, int entityIds, short item, int formatFlags);

    private static native int writeEntityPart36(
            long handle,
            float m00, float m10, float m20, float m30,
            float m01, float m11, float m21, float m31,
            float m02, float m12, float m22, float m32,
            float n00, float n10, float n20,
            float n01, float n11, float n21,
            float n02, float n12, float n22,
            long outPtr, int outCapBytes, long foilPtr, int foilCapBytes,
            int color, int overlay, int light, int formatFlags);

    private static native int writeEntityBatch(
            long cmdPtr, int cmdCount, long outPtr, int outCapBytes,
            long foilPtr, int foilCapBytes, int formatFlags);

    private static native int writeEntityRaw(
            long sourcePtr, int sourceCapBytes, int sourceFloats,
            long destination, long positionTex, int vertices,
            boolean fused, int color, int overlay, int light, int entityIds, short item);

    private static native long registerPerlin(long octavesPtr, int byteLen, int octaveCount);

    private static native long registerBlended(
            long octavesPtr, int byteLen, long presentMask,
            double xzMultiplier, double yMultiplier, double xzFactor, double yFactor, double smearScaleMultiplier);

    private static native long registerNormalNoise(
            long octavesPtr, int byteLen, int firstCount, int secondCount, double overallValueFactor);

    private static native int evalNormalCoords(
            long handle, long xPtr, long yPtr, long zPtr, long outPtr, int count);

    private static native int evalNormalGrid(
            long handle, double x0, double dx, int nx, double y0, double dy, int ny, double z0, double dz, int nz,
            int order, long outPtr, int outCapBytes);

    private static native int freeNoise(long handle);

    private static native int evalPerlinCoords(
            long handle, long xPtr, long yPtr, long zPtr, long outPtr, int count,
            double yScale, double yLimit, boolean useOrigin);

    private static native int evalPerlinGrid(
            long handle, double x0, double dx, int nx, double y0, double dy, int ny, double z0, double dz, int nz,
            int order, double yScale, double yLimit, boolean useOrigin, long outPtr, int outCapBytes);

    private static native int evalBlendedCoords(
            long handle, long xPtr, long yPtr, long zPtr, long outPtr, int count);

    private static native int evalBlendedGrid(
            long handle, int x0, int dx, int nx, int y0, int dy, int ny, int z0, int dz, int nz,
            int order, long outPtr, int outCapBytes);

    private static native int sampleOctavesRaw(
            long dataPtr, int dataCapBytes, long outputPtr, int outputCapBytes, int count,
            double x, double y, double z, double yScale, double yLimit, boolean useOrigin, boolean weighted);

    private static native int finalizeXhfTerrainQuads(long bufPtr, int bufCapBytes, int startByte, int quadCount);

    private static native int sortQuadsDirect(
            long vertPtr, int vertStartByte, int vertexStride, int quadCount,
            float camX, float camY, float camZ, int sortMode,
            long outCentersPtr, long outIndexPtr, int outIndexCapBytes, boolean indexU32);

    private static native int sortQuadCentersDirect(
            long centersPtr, int quadCount,
            float camX, float camY, float camZ, int sortMode,
            long outIndexPtr, int outIndexCapBytes, boolean indexU32);

    private static native int unpackSectionRunsRaw(
            long inputPtr, int inputCapBytes, long outputPtr, int outputCapBytes, int bits);

    private static native int unpackSectionDenseRaw(
            long inputPtr, int inputCapBytes, long outputPtr, int outputCapBytes, int bits);

    private static native int sortQuadsRaw(long workspacePtr, int workspaceCapBytes, int count, boolean primitive);

    private static native int fillWeatherColumnsRaw(
            long outputPtr, int outputCapBytes, int minX, int minZ, boolean snow);
}
