package io.github.stannummc.stannum.natives;

import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import io.github.stannummc.stannum.resources.ShaderEntityQuadWriter;
import io.github.stannummc.stannum.worldgen.AdjacentNoisePermutation;
import it.unimi.dsi.fastutil.ints.IntArrays;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.irisshaders.iris.vertices.NormalHelper;
import net.irisshaders.iris.vertices.views.QuadView;
import net.minecraft.util.RandomSource;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.BlendedNoise;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.CopyOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

public final class NativeKernelsSmokeTest {
    private static final boolean RUN_BENCH = Boolean.parseBoolean(System.getProperty("stannum.nativeBench", "true"));

    public static void main(String[] args) throws Exception {
        String mode = args.length != 0 ? args[0] : "";
        boolean nativePropEnabled = Boolean.parseBoolean(System.getProperty("stannum.native", "true"));
        String overrideProp = System.getProperty("stannum.nativeLibrary", "");
        boolean bundled = NativeKernels.hasBundledNativeLibrary();
        require(!NativeKernels.isLibraryInitStarted(),
                "hasBundledNativeLibrary() must never trigger Library.<clinit> or System.load");
        if (!nativePropEnabled) {
            require(!bundled, "hasBundledNativeLibrary() must be false when -Dstannum.native=false");
            // Even if nativeLibrary override is set, -Dstannum.native=false must keep it false.
            String prev = System.getProperty("stannum.nativeLibrary");
            try {
                System.setProperty("stannum.nativeLibrary", "missing-velox.dll");
                require(!NativeKernels.hasBundledNativeLibrary(),
                        "hasBundledNativeLibrary() must stay false when native=false even with override");
            } finally {
                if (prev == null) System.clearProperty("stannum.nativeLibrary");
                else System.setProperty("stannum.nativeLibrary", prev);
            }
        } else if (!overrideProp.isEmpty()) {
            require(bundled, "hasBundledNativeLibrary() must be true when -Dstannum.nativeLibrary is set");
        } else if (mode.equals("no-bundled")) {
            require(!bundled, "hasBundledNativeLibrary() must be false when JAR has no bundled native resource");
            String prev = System.getProperty("stannum.nativeLibrary");
            try {
                System.setProperty("stannum.nativeLibrary", "missing-velox.dll");
                require(NativeKernels.hasBundledNativeLibrary(),
                        "hasBundledNativeLibrary() must be true when override is non-empty on pure-Java JAR");
            } finally {
                if (prev == null) System.clearProperty("stannum.nativeLibrary");
                else System.setProperty("stannum.nativeLibrary", prev);
            }
            require(!NativeKernels.isLibraryInitStarted(),
                    "hasBundledNativeLibrary() checks must still not trigger Library.<clinit>");
        }

        boolean available = NativeKernels.isAvailable();
        if (!mode.isEmpty()) {
            boolean expectLoaded = mode.equals("loaded") || mode.equals("loaded-oom");
            require(available == expectLoaded, "library state " + mode);
        }
        if (!available) {
            checkUnavailableFallback();
            checkHardeningExtractLoadAndDirectBounds();
            System.out.println("PASS Java fallback with unavailable native library (mode=" + (mode.isEmpty() ? "unloaded" : mode) + ")");
            return;
        }
        require(bundled, "hasBundledNativeLibrary() must be true when bundled native library loaded");

        require(NativeKernels.getAbiVersion() == 8, "expected ABI 8, got " + NativeKernels.getAbiVersion());
        System.out.printf("Native library loaded: ABI=%d cpuFeatures=0x%x (AVX2+FMA=%s)%n",
                NativeKernels.getAbiVersion(), NativeKernels.getCpuFeatures(), NativeKernels.hasAvx2Fma());

        if (mode.equals("loaded-oom")) {
            checkHardeningExtractLoadAndDirectBounds();
            checkDirectMemoryOomGracefulFallback(new Random(8373));
            System.out.println("PASS ABI 8 direct-memory OOM graceful fallback tests");
            return;
        }

        // Verify regressive kernels are disabled by default (unless explicitly overridden)
        if (System.getProperty("stannum.nativePerlin") == null && System.getProperty("stannum.native.perlin") == null) {
            require(!NativeKernels.available(NativeKernels.Kernel.PERLIN), "single-point PERLIN must be default-disabled");
        }
        if (System.getProperty("stannum.nativeDenseMesh") == null && System.getProperty("stannum.native.denseMesh") == null) {
            require(!NativeKernels.available(NativeKernels.Kernel.DENSE_MESH), "DENSE_MESH must be default-disabled");
        }
        if (System.getProperty("stannum.nativeWeather") == null && System.getProperty("stannum.native.weather") == null) {
            require(!NativeKernels.available(NativeKernels.Kernel.WEATHER), "WEATHER must be default-disabled");
        }

        NativeNoiseBatch.resetBatchCounters();
        var random = new Random(8373);
        checkEntityArena(random);
        checkLegacyEntity(random);
        checkBatchPerlin(random);
        checkBatchNormalNoise(random);
        checkBatchBlendedNoise(random);
        require(NativeNoiseBatch.getPerlinBatchCalls() > 0
                && NativeNoiseBatch.getNormalBatchCalls() > 0
                && NativeNoiseBatch.getBlendedBatchCalls() > 0,
                "noise batch counters must record Perlin, Normal, and Blended invocations");
        checkXhfpTerrain(random);
        checkDirectQuadSort(random);
        checkUnpack(random);
        checkLegacySort(random);
        checkHardeningExtractLoadAndDirectBounds();

        if (RUN_BENCH) {
            runMicrobenchmarks(random);
        }

        // Circuit breaker isolation tests (MUST run last since they trip MESH / SORT_DIRECT / ENTITY_ARENA)
        checkCircuitBreakers();
        System.out.println("PASS ABI 8 full parity, AVX2+FMA, zero-copy arena/noise(perlin+normal+blended)/xhfp/sort, and circuit breaker tests");
    }

    private static void checkUnavailableFallback() {
        float[] distances = new float[1024];
        int[] indices = new int[distances.length];
        indices[0] = 71;
        require(!NativeTerrain.trySortQuads(indices, distances) && indices[0] == 71,
                "unavailable library leaves Java data alone");
        require(!NativeEntityArena.isAvailable(), "entity arena unavailable");
        require(!NativeNoiseBatch.isAvailable(), "noise batch unavailable");
        require(!NativeTerrain.isXhfpAvailable(), "xhfp unavailable");
        require(!NativeTerrain.isSortDirectAvailable(), "sort direct unavailable");
        require(NativeWeather.columns(0, 0, 10) == null, "unavailable library declines weather batches");
        var original = RandomSource.m_216335_(46);
        require(NativeWeather.rain(original, null, 0, 0) == RandomSource.m_216335_(46).m_188501_(),
                "weather falls back to the original random source");
    }

    // ============================= 1. ENTITY ARENA PARITY =============================

    private static void checkEntityArena(Random random) {
        // Build mixed TacZ part: 2 shared cubes (8 corners + 9 corners) + 1 expanded cube (6 quads)
        float[][] taczPart = new float[3][];
        taczPart[0] = makeTacZSharedCube(random, 8, 6);
        taczPart[1] = makeTacZSharedCube(random, 9, 5);
        taczPart[2] = makeTacZExpandedCube(random, 6);

        // Build Citadel part: 2 cubes (96f each)
        float[][] citadelPart = new float[2][];
        citadelPart[0] = PackedCitadelGeometry.pack(0, 0, -4f, -2f, -3f, 8f, 12f, 6f, 0.25f, 0.25f, 0.25f, false, 64f, 64f);
        citadelPart[1] = PackedCitadelGeometry.pack(16, 8, 1f, 0f, -2f, 5f, 7f, 4f, 0f, 0f, 0f, true, 64f, 64f);

        try (var taczHandle = NativeEntityArena.uploadTacZPart(taczPart);
             var citadelHandle = NativeEntityArena.uploadCitadelPart(citadelPart)) {
            require(taczHandle != null && taczHandle.isValid() && taczHandle.vertexCount() == (6 + 5 + 6) * 4,
                    "tacz arena upload vertex count");
            require(citadelHandle != null && citadelHandle.isValid() && citadelHandle.vertexCount() == 2 * 24,
                    "citadel arena upload vertex count");

            int taczVerts = taczHandle.vertexCount();
            ByteBuffer exp56 = NativeKernels.buffer(taczVerts * 56);
            ByteBuffer act56 = NativeKernels.buffer(taczVerts * 56);
            ByteBuffer exp36 = NativeKernels.buffer(taczVerts * 36);
            ByteBuffer act36 = NativeKernels.buffer(taczVerts * 36);
            ByteBuffer exp20 = NativeKernels.buffer(taczVerts * 20);
            ByteBuffer act20 = NativeKernels.buffer(taczVerts * 20);

            for (int t = 0; t < 200; t++) {
                var posMat = new Matrix4f()
                        .translation(random.nextFloat(-16, 16), random.nextFloat(-8, 8), random.nextFloat(-16, 16))
                        .rotateX(random.nextFloat(-3, 3))
                        .rotateY(random.nextFloat(-3, 3))
                        .rotateZ(random.nextFloat(-3, 3))
                        .scale(t % 5 == 0 ? -1.0f : 1.0f, t % 11 == 0 ? 0.5f : 1.0f, 0.75f);
                var normMat = new Matrix3f();
                posMat.normal(normMat);
                int color = random.nextInt();
                int overlay = random.nextInt();
                int light = random.nextInt();
                int entityIds = random.nextInt();
                short item = (short) random.nextInt();

                fillByte(exp56, (byte) 0x5A);
                fillByte(act56, (byte) 0x5A);
                fillByte(exp36, (byte) 0x5A);
                fillByte(act36, (byte) 0x5A);
                fillByte(exp20, (byte) 0x3C);
                fillByte(act20, (byte) 0x3C);

                // Reference Java emission for TacZ mixed shared + expanded
                writeJavaTacZRef56And20(taczPart, posMat, MemoryUtil.memAddress(exp56), MemoryUtil.memAddress(exp20),
                        color, overlay, light, entityIds, item);
                require(NativeEntityArena.writeShader56Foil(taczHandle, posMat,
                        MemoryUtil.memAddress(act56), act56.capacity(),
                        MemoryUtil.memAddress(act20), act20.capacity(),
                        color, overlay, light, entityIds, item), "tacz arena 56B+foil");
                require(act56.mismatch(exp56) == -1, "tacz arena 56B mismatch at byte " + act56.mismatch(exp56));
                require(act20.mismatch(exp20) == -1, "tacz arena 20B foil mismatch at byte " + act20.mismatch(exp20));

                // 36B Vanilla NEW_ENTITY + foil
                writeJavaTacZRef36(taczPart, posMat, normMat, MemoryUtil.memAddress(exp36), color, overlay, light);
                fillByte(act20, (byte) 0x3C);
                require(NativeEntityArena.writeVanilla36Foil(taczHandle, posMat, normMat,
                        MemoryUtil.memAddress(act36), act36.capacity(),
                        MemoryUtil.memAddress(act20), act20.capacity(),
                        color, overlay, light), "tacz arena 36B+foil");
                require(act36.mismatch(exp36) == -1, "tacz arena 36B mismatch at byte " + act36.mismatch(exp36));
                require(act20.mismatch(exp20) == -1, "tacz arena 36B foil mismatch at byte " + act20.mismatch(exp20));
            }

            // Citadel 96f parity (56B + 36B)
            int citVerts = citadelHandle.vertexCount();
            ByteBuffer cExp56 = NativeKernels.buffer(citVerts * 56);
            ByteBuffer cAct56 = NativeKernels.buffer(citVerts * 56);
            ByteBuffer cExp36 = NativeKernels.buffer(citVerts * 36);
            ByteBuffer cAct36 = NativeKernels.buffer(citVerts * 36);
            for (int t = 0; t < 100; t++) {
                var posMat = new Matrix4f().translation(random.nextFloat(-8, 8), 1.5f, random.nextFloat(-8, 8))
                        .rotateY(random.nextFloat(-3, 3)).rotateX(random.nextFloat(-1, 1));
                var normMat = new Matrix3f();
                posMat.normal(normMat);
                int color = random.nextInt(), overlay = random.nextInt(), light = random.nextInt(), eid = random.nextInt();
                short item = (short) random.nextInt();
                fillByte(cExp56, (byte) 0x5A);
                fillByte(cAct56, (byte) 0x5A);
                writeJavaCitadelRef56(citadelPart, posMat, MemoryUtil.memAddress(cExp56), color, overlay, light, eid, item);
                require(NativeEntityArena.writeShader56(citadelHandle, posMat,
                        MemoryUtil.memAddress(cAct56), cAct56.capacity(), color, overlay, light, eid, item), "citadel 56B");
                require(cAct56.mismatch(cExp56) == -1, "citadel 56B mismatch at " + cAct56.mismatch(cExp56));

                writeJavaCitadelRef36(citadelPart, posMat, normMat, MemoryUtil.memAddress(cExp36), color, overlay, light);
                require(NativeEntityArena.writeVanilla36(citadelHandle, posMat, normMat,
                        MemoryUtil.memAddress(cAct36), cAct36.capacity(), color, overlay, light), "citadel 36B");
                require(cAct36.mismatch(cExp36) == -1, "citadel 36B mismatch at " + cAct36.mismatch(cExp36));
            }

            // Multi-part Batch Draw-Command API test (TacZ + Citadel in 1 single JNI call!)
            int batchVerts = taczVerts + citVerts;
            ByteBuffer cmdBuf = NativeKernels.buffer(2 * NativeEntityArena.DRAW_CMD_BYTES);
            ByteBuffer batchAct56 = NativeKernels.buffer(batchVerts * 56);
            ByteBuffer batchExp56 = NativeKernels.buffer(batchVerts * 56);
            fillByte(batchAct56, (byte) 0x5A);
            fillByte(batchExp56, (byte) 0x5A);
            var m1 = new Matrix4f().translation(1, 2, 3).rotateY(0.7f);
            var m2 = new Matrix4f().translation(-4, 0.5f, 2).rotateX(-0.4f);
            NativeEntityArena.putCommand(MemoryUtil.memAddress(cmdBuf), taczHandle, m1, null,
                    0xFF112233, 10, 240, 0x00030001, (short) 7, -1);
            NativeEntityArena.putCommand(MemoryUtil.memAddress(cmdBuf) + NativeEntityArena.DRAW_CMD_BYTES,
                    citadelHandle, m2, null, 0xFF445566, 20, 200, 0x00050002, (short) 9, -1);
            int written = NativeEntityArena.writeEntityBatch(MemoryUtil.memAddress(cmdBuf), 2,
                    MemoryUtil.memAddress(batchAct56), batchAct56.capacity(), 0L, 0,
                    NativeEntityArena.FORMAT_IRIS_ENTITY_56);
            require(written == batchVerts, "batch written vertices " + written + " != " + batchVerts);
            writeJavaTacZRef56And20(taczPart, m1, MemoryUtil.memAddress(batchExp56), 0L, 0xFF112233, 10, 240, 0x00030001, (short) 7);
            writeJavaCitadelRef56(citadelPart, m2, MemoryUtil.memAddress(batchExp56) + (long) taczVerts * 56L,
                    0xFF445566, 20, 200, 0x00050002, (short) 9);
            require(batchAct56.mismatch(batchExp56) == -1, "batch 56B mismatch at " + batchAct56.mismatch(batchExp56));

            // Non-finite matrix in batch returns -1 cleanly WITHOUT tripping ENTITY_ARENA circuit breaker!
            var nanMat = new Matrix4f().translation(Float.NaN, 0, 0);
            NativeEntityArena.putCommand(MemoryUtil.memAddress(cmdBuf), taczHandle, nanMat, null,
                    0xFFFFFFFF, 0, 0, 0, (short) 0, -1);
            require(NativeEntityArena.writeEntityBatch(MemoryUtil.memAddress(cmdBuf), 1,
                    MemoryUtil.memAddress(batchAct56), batchAct56.capacity(), 0L, 0,
                    NativeEntityArena.FORMAT_IRIS_ENTITY_56) < 0, "NaN matrix skips batch");
            require(NativeEntityArena.isAvailable(), "NaN matrix must NOT trip ENTITY_ARENA circuit breaker");
        }

        // GeckoLib-style direct expanded part upload parity (56B + 36B)
        float[] geckoQuads = makeTacZExpandedCube(random, 10);
        try (var geckoHandle = NativeEntityArena.uploadExpandedPart(geckoQuads, 10)) {
            require(geckoHandle != null && geckoHandle.isValid() && geckoHandle.vertexCount() == 40,
                    "uploadExpandedPart vertex count");
            ByteBuffer gExp56 = NativeKernels.buffer(40 * 56);
            ByteBuffer gAct56 = NativeKernels.buffer(40 * 56);
            ByteBuffer gExp36 = NativeKernels.buffer(40 * 36);
            ByteBuffer gAct36 = NativeKernels.buffer(40 * 36);
            fillByte(gExp56, (byte) 0x5A);
            fillByte(gAct56, (byte) 0x5A);
            var posMat = new Matrix4f().translation(3.5f, -1.0f, 2.25f).rotateY(1.2f).rotateZ(-0.3f);
            var normMat = new Matrix3f();
            posMat.normal(normMat);
            writeJavaTacZRef56And20(new float[][]{geckoQuads}, posMat, MemoryUtil.memAddress0(gExp56), 0L,
                    0xFFABCDEF, 12, 240, 0x00010002, (short) 5);
            require(NativeEntityArena.writeShader56(geckoHandle, posMat,
                    MemoryUtil.memAddress0(gAct56), gAct56.capacity(), 0xFFABCDEF, 12, 240, 0x00010002, (short) 5),
                    "uploadExpandedPart 56B");
            require(gAct56.mismatch(gExp56) == -1, "uploadExpandedPart 56B mismatch at " + gAct56.mismatch(gExp56));
            writeJavaTacZRef36(new float[][]{geckoQuads}, posMat, normMat, MemoryUtil.memAddress0(gExp36),
                    0xFFABCDEF, 12, 240);
            require(NativeEntityArena.writeVanilla36(geckoHandle, posMat, normMat,
                    MemoryUtil.memAddress0(gAct36), gAct36.capacity(), 0xFFABCDEF, 12, 240),
                    "uploadExpandedPart 36B");
            require(gAct36.mismatch(gExp36) == -1, "uploadExpandedPart 36B mismatch at " + gAct36.mismatch(gExp36));
        }
        System.out.println("  [OK] EntityArena 56B/36B/20B foil + shared + expanded + Citadel + GeckoLib uploadExpandedPart + multi-part batch");
    }

    private static float[] makeTacZSharedCube(Random random, int cornerCount, int faceCount) {
        int cornerStart = 1 + faceCount * 12;
        float[] geom = new float[cornerStart + 27];
        geom[0] = cornerCount;
        for (int c = 0; c < cornerCount; c++) {
            geom[cornerStart + c * 3] = random.nextFloat(-2, 2);
            geom[cornerStart + c * 3 + 1] = random.nextFloat(-2, 2);
            geom[cornerStart + c * 3 + 2] = random.nextFloat(-2, 2);
        }
        for (int f = 0; f < faceCount; f++) {
            int off = 1 + f * 12;
            float nx = f % 3 == 0 ? 1f : 0f, ny = f % 3 == 1 ? -1f : 0f, nz = f % 3 == 2 ? 1f : 0f;
            geom[off] = nx;
            geom[off + 1] = ny;
            geom[off + 2] = nz;
            int c0 = f % cornerCount, c1 = (f + 1) % cornerCount, c2 = (f + 2) % cornerCount, c3 = (f + 3) % cornerCount;
            geom[off + 3] = c0 | (c1 << 4) | (c2 << 8) | (c3 << 12) | (1 << 16);
            for (int k = 4; k < 12; k++) {
                geom[off + k] = random.nextFloat(-1, 1);
            }
        }
        return geom;
    }

    private static float[] makeTacZExpandedCube(Random random, int quads) {
        float[] geom = new float[quads * 23];
        for (int q = 0; q < quads; q++) {
            int off = q * 23;
            geom[off] = 0f;
            geom[off + 1] = 1f;
            geom[off + 2] = 0f;
            for (int v = 0; v < 4; v++) {
                int vo = off + 3 + v * 5;
                geom[vo] = random.nextFloat(-2, 2);
                geom[vo + 1] = random.nextFloat(-2, 2);
                geom[vo + 2] = random.nextFloat(-2, 2);
                geom[vo + 3] = random.nextFloat(0, 1);
                geom[vo + 4] = random.nextFloat(0, 1);
            }
        }
        return geom;
    }

    private static void writeJavaTacZRef56And20(float[][] part, Matrix4f mat, long dst56, long dst20,
                                                int color, int overlay, int light, int eid, short item) {
        var pos = new Vector4f();
        float[] tr = new float[27];
        for (float[] g : part) {
            if (g.length >= 40 && g.length <= 100 && (g.length - 28) % 12 == 0) {
                int cornerStart = g.length - 27;
                int cc = (int) g[0];
                for (int c = 0; c < cc; c++) {
                    pos.set(g[cornerStart + c * 3], g[cornerStart + c * 3 + 1], g[cornerStart + c * 3 + 2], 1f).mul(mat);
                    tr[c * 3] = pos.x;
                    tr[c * 3 + 1] = pos.y;
                    tr[c * 3 + 2] = pos.z;
                }
                dst56 = ShaderEntityQuadWriter.writeTacZSharedCube(g, tr, cornerStart, dst56, color, overlay, light, eid, item);
                if (dst20 != 0L) {
                    dst20 = ShaderEntityQuadWriter.writeTacZSharedPositionTexCube(g, tr, cornerStart, dst20);
                }
            } else {
                dst56 = ShaderEntityQuadWriter.writeTacZExpandedCube(g, mat, pos, dst56, color, overlay, light, eid, item);
                if (dst20 != 0L) {
                    for (int f = 0; f < g.length; f += 23) {
                        float[] q = new float[20];
                        for (int v = 0; v < 4; v++) {
                            int vo = f + 3 + v * 5;
                            pos.set(g[vo], g[vo + 1], g[vo + 2], 1f).mul(mat);
                            q[v * 5] = pos.x;
                            q[v * 5 + 1] = pos.y;
                            q[v * 5 + 2] = pos.z;
                            q[v * 5 + 3] = g[vo + 3];
                            q[v * 5 + 4] = g[vo + 4];
                        }
                        dst20 = ShaderEntityQuadWriter.writePositionTexQuad(dst20,
                                q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7], q[8], q[9],
                                q[10], q[11], q[12], q[13], q[14], q[15], q[16], q[17], q[18], q[19]);
                    }
                }
            }
        }
    }

    private static void writeJavaTacZRef36(float[][] part, Matrix4f mat, Matrix3f normMat, long dst36,
                                           int color, int overlay, int light) {
        var pos = new Vector4f();
        var norm = new Vector3f();
        float[] tr = new float[27];
        for (float[] g : part) {
            if (g.length >= 40 && g.length <= 100 && (g.length - 28) % 12 == 0) {
                int cornerStart = g.length - 27;
                int cc = (int) g[0];
                for (int c = 0; c < cc; c++) {
                    pos.set(g[cornerStart + c * 3], g[cornerStart + c * 3 + 1], g[cornerStart + c * 3 + 2], 1f).mul(mat);
                    tr[c * 3] = pos.x;
                    tr[c * 3 + 1] = pos.y;
                    tr[c * 3 + 2] = pos.z;
                }
                for (int f = 1; f < cornerStart; f += 12) {
                    int pn = NormI8.pack(norm.set(g[f], g[f + 1], g[f + 2]).mul(normMat));
                    int idx = (int) g[f + 3];
                    for (int v = 0; v < 4; v++) {
                        int c = ((idx >>> (v * 4)) & 15) * 3;
                        writeModelVertex36(dst36, tr[c], tr[c + 1], tr[c + 2], color, g[f + 4 + v * 2], g[f + 5 + v * 2], overlay, light, pn);
                        dst36 += 36L;
                    }
                }
            } else {
                for (int f = 0; f < g.length; f += 23) {
                    int pn = NormI8.pack(norm.set(g[f], g[f + 1], g[f + 2]).mul(normMat));
                    for (int v = 0; v < 4; v++) {
                        int vo = f + 3 + v * 5;
                        pos.set(g[vo], g[vo + 1], g[vo + 2], 1f).mul(mat);
                        writeModelVertex36(dst36, pos.x, pos.y, pos.z, color, g[vo + 3], g[vo + 4], overlay, light, pn);
                        dst36 += 36L;
                    }
                }
            }
        }
    }

    private static void writeModelVertex36(long dst, float x, float y, float z, int color,
                                           float u, float v, int overlay, int light, int packedNormal) {
        MemoryUtil.memPutFloat(dst, x);
        MemoryUtil.memPutFloat(dst + 4L, y);
        MemoryUtil.memPutFloat(dst + 8L, z);
        MemoryUtil.memPutInt(dst + 12L, color);
        MemoryUtil.memPutFloat(dst + 16L, u);
        MemoryUtil.memPutFloat(dst + 20L, v);
        MemoryUtil.memPutInt(dst + 24L, overlay);
        MemoryUtil.memPutInt(dst + 28L, light);
        MemoryUtil.memPutInt(dst + 32L, packedNormal);
    }

    private static void writeJavaCitadelRef56(float[][] part, Matrix4f mat, long dst56,
                                              int color, int overlay, int light, int eid, short item) {
        var pos = new Vector4f();
        float[] tr = new float[24];
        for (float[] g : part) {
            for (int c = 0; c < 24; c += 3) {
                pos.set(g[c], g[c + 1], g[c + 2], 1f).mul(mat);
                tr[c] = pos.x;
                tr[c + 1] = pos.y;
                tr[c + 2] = pos.z;
            }
            dst56 = ShaderEntityQuadWriter.writeCitadelCube(g, tr, dst56, color, overlay, light, eid, item);
        }
    }

    private static void writeJavaCitadelRef36(float[][] part, Matrix4f mat, Matrix3f normMat, long dst36,
                                              int color, int overlay, int light) {
        var pos = new Vector4f();
        var norm = new Vector3f();
        float[] tr = new float[24];
        for (float[] g : part) {
            for (int c = 0; c < 24; c += 3) {
                pos.set(g[c], g[c + 1], g[c + 2], 1f).mul(mat);
                tr[c] = pos.x;
                tr[c + 1] = pos.y;
                tr[c + 2] = pos.z;
            }
            for (int f = 24; f < 96; f += 12) {
                int pn = NormI8.pack(norm.set(g[f], g[f + 1], g[f + 2]).mul(normMat));
                int idx = Float.floatToRawIntBits(g[f + 3]);
                for (int v = 0; v < 4; v++) {
                    int c = ((idx >>> (v * 4)) & 15) * 3;
                    writeModelVertex36(dst36, tr[c], tr[c + 1], tr[c + 2], color, g[f + 4 + v * 2], g[f + 5 + v * 2], overlay, light, pn);
                    dst36 += 36L;
                }
            }
        }
    }

    private static void checkLegacyEntity(Random random) {
        int vertices = 6 * 4 * 3;
        int bytes = vertices * ShaderEntityQuadWriter.ENTITY_STRIDE;
        var expected = NativeKernels.buffer(bytes);
        var actual = NativeKernels.buffer(bytes);
        int positionBytes = vertices * ShaderEntityQuadWriter.POSITION_TEX_STRIDE;
        var expectedPosition = NativeKernels.buffer(positionBytes);
        var actualPosition = NativeKernels.buffer(positionBytes);
        var source = NativeKernels.buffer((12 + 3 * 101) * Float.BYTES);
        var input = source.asFloatBuffer();
        var position = new Vector4f();
        float[] transformed = new float[27];
        for (int test = 0; test < 200; test++) {
            boolean foil = test % 2 == 0;
            var matrix = new Matrix4f().translation(random.nextFloat(-16, 16), random.nextFloat(-16, 16), -0.0f)
                    .rotateX(random.nextFloat(-2, 2)).rotateY(random.nextFloat(-2, 2))
                    .scale(test % 3 == 0 ? -1.0f : 1.0f, test % 7 == 0 ? 0.0f : 1.0f, 0.25f);
            input.clear();
            input.put(matrix.m00()).put(matrix.m10()).put(matrix.m20()).put(matrix.m30());
            input.put(matrix.m01()).put(matrix.m11()).put(matrix.m21()).put(matrix.m31());
            input.put(matrix.m02()).put(matrix.m12()).put(matrix.m22()).put(matrix.m32());
            fillByte(expected, (byte) 0x5A);
            fillByte(actual, (byte) 0x5A);

            int color = random.nextInt(), overlay = random.nextInt(), light = random.nextInt(), entity = random.nextInt();
            short item = (short) random.nextInt();
            long destination = MemoryUtil.memAddress(expected);
            long positionDestination = MemoryUtil.memAddress(expectedPosition);
            for (int cube = 0; cube < 3; cube++) {
                float[] geometry = new float[100];
                geometry[0] = 8;
                int corners = 73;
                for (int i = 0; i < 8; i++) {
                    float x = geometry[corners + 3 * i] = random.nextFloat(-2, 2);
                    float y = geometry[corners + 3 * i + 1] = random.nextFloat(-2, 2);
                    float z = geometry[corners + 3 * i + 2] = random.nextFloat(-2, 2);
                    position.set(x, y, z, 1.0f).mul(matrix);
                    transformed[3 * i] = position.x();
                    transformed[3 * i + 1] = position.y();
                    transformed[3 * i + 2] = position.z();
                }
                for (int face = 1; face < corners; face += 12) {
                    geometry[face + 3] = 0x7643 | (6 << 16);
                    for (int i = 4; i < 12; i++) {
                        geometry[face + i] = test % 17 == 0 ? -0.0f : random.nextFloat(-1, 1);
                    }
                }
                input.put(geometry.length).put(geometry);
                destination = ShaderEntityQuadWriter.writeTacZSharedCube(geometry, transformed, corners,
                        destination, color, overlay, light, entity, item);
                if (foil) {
                    positionDestination = ShaderEntityQuadWriter.writeTacZSharedPositionTexCube(
                            geometry, transformed, corners, positionDestination);
                }
            }

            boolean fused = org.joml.Math.fma(4097.0f, 4097.0f, -16_785_408.0f) == 1.0f;
            var kernel = foil ? NativeKernels.Kernel.FOIL_ENTITY : NativeKernels.Kernel.ENTITY;
            require(NativeKernels.entity(kernel, source, input.position(), MemoryUtil.memAddress(actual),
                    foil ? MemoryUtil.memAddress(actualPosition) : 0, vertices,
                    fused, color, overlay, light, entity, item), "legacy writeEntityRaw");
            require(actual.mismatch(expected) == -1, "legacy shader bytes mismatch at " + actual.mismatch(expected));
            require(!foil || actualPosition.mismatch(expectedPosition) == -1, "legacy foil bytes mismatch");
        }
    }

    // ============================= 2. BATCH PERLIN & BLENDED NOISE PARITY =============================

    private static void checkBatchPerlin(Random random) throws ReflectiveOperationException {
        var rs = RandomSource.m_216335_(991122L);
        var perlin = PerlinNoise.m_230532_(rs, IntStream.rangeClosed(-9, 0));
        var octField = PerlinNoise.class.getDeclaredField("f_75390_");
        var ampField = PerlinNoise.class.getDeclaredField("f_75391_");
        var vfacField = PerlinNoise.class.getDeclaredField("f_75392_");
        var ifacField = PerlinNoise.class.getDeclaredField("f_75393_");
        octField.setAccessible(true);
        ampField.setAccessible(true);
        vfacField.setAccessible(true);
        ifacField.setAccessible(true);

        var octaves = (ImprovedNoise[]) octField.get(perlin);
        var amps = (it.unimi.dsi.fastutil.doubles.DoubleList) ampField.get(perlin);
        double ifac = ifacField.getDouble(perlin);
        double vfac = vfacField.getDouble(perlin);

        try (var handle = NativeNoiseBatch.PerlinHandle.registerPerlin(octaves, amps, ifac, vfac)) {
            require(handle != null && handle.isValid(), "registerPerlin");

            // 2000 random coords parity
            int n = 2003;
            double[] xs = new double[n], ys = new double[n], zs = new double[n], out = new double[n];
            for (int i = 0; i < n; i++) {
                xs[i] = i % 7 == 0 ? -0.0 : random.nextDouble(-1.0e6, 1.0e6);
                ys[i] = random.nextDouble(-128, 384);
                zs[i] = random.nextDouble(-1.0e6, 1.0e6);
            }
            require(handle.evalCoords(xs, ys, zs, out, n, 0.25, 0.4, false), "evalPerlinCoords");
            double maxErr = 0.0;
            for (int i = 0; i < n; i++) {
                double exp = perlin.m_75417_(xs[i], ys[i], zs[i], 0.25, 0.4, false);
                double err = Math.abs(exp - out[i]);
                if (err > maxErr) maxErr = err;
                require(err <= 1e-12, "Perlin coord mismatch at " + i + ": " + exp + " vs " + out[i]);
            }

            // All 4 grid orders including negative dy = -2.0
            int nx = 5, ny = 9, nz = 4;
            double[] gridOut = new double[nx * ny * nz];
            for (int order : new int[]{NativeNoiseBatch.ORDER_XZY, NativeNoiseBatch.ORDER_XYZ,
                    NativeNoiseBatch.ORDER_YXZ, NativeNoiseBatch.ORDER_YZX}) {
                require(handle.evalGrid(-12.5, 4.0, nx, 64.0, -2.0, ny, 100.25, 4.0, nz,
                        order, 0.0, 0.0, false, gridOut, 0), "evalPerlinGrid order " + order);
                int idx = 0;
                if (order == NativeNoiseBatch.ORDER_XZY) {
                    for (int ix = 0; ix < nx; ix++)
                        for (int iz = 0; iz < nz; iz++)
                            for (int iy = 0; iy < ny; iy++) {
                                double exp = perlin.m_75408_(-12.5 + ix * 4.0, 64.0 + iy * -2.0, 100.25 + iz * 4.0);
                                require(Math.abs(exp - gridOut[idx++]) <= 1e-12, "grid XZY mismatch");
                            }
                } else if (order == NativeNoiseBatch.ORDER_YXZ) {
                    for (int iy = 0; iy < ny; iy++)
                        for (int ix = 0; ix < nx; ix++)
                            for (int iz = 0; iz < nz; iz++) {
                                double exp = perlin.m_75408_(-12.5 + ix * 4.0, 64.0 + iy * -2.0, 100.25 + iz * 4.0);
                                require(Math.abs(exp - gridOut[idx++]) <= 1e-12, "grid YXZ mismatch");
                            }
                }
            }
            System.out.printf("  [OK] NativeNoiseBatch.PerlinHandle (2003 coords + 4 grid orders, maxErr=%.3e)%n", maxErr);
        }
    }

    private static void checkBatchNormalNoise(Random random) {
        net.minecraft.SharedConstants.m_142977_();
        net.minecraft.server.Bootstrap.m_135870_();
        // Test typical Minecraft Overworld NormalNoise (continentalness/temperature/erosion/cave octaves)
        var normal = NormalNoise.m_230504_(RandomSource.m_216335_(556677L), -7, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0, 1.0);
        try (var handle = NativeNoiseBatch.NormalNoiseHandle.registerNormalNoise(normal)) {
            require(handle != null && handle.isValid() && handle.firstOctaveCount() == 9 && handle.secondOctaveCount() == 9,
                    "registerNormalNoise");

            // 2049 arbitrary coordinates (non-multiple of 4)
            int n = 2049;
            double[] xs = new double[n], ys = new double[n], zs = new double[n], out = new double[n];
            for (int i = 0; i < n; i++) {
                xs[i] = i % 13 == 0 ? -0.0 : random.nextDouble(-5.0e5, 5.0e5);
                ys[i] = random.nextDouble(-128, 384);
                zs[i] = random.nextDouble(-5.0e5, 5.0e5);
            }
            require(handle.evalCoords(xs, ys, zs, out, n), "evalNormalCoords");
            double maxErr = 0.0;
            for (int i = 0; i < n; i++) {
                double exp = normal.m_75380_(xs[i], ys[i], zs[i]);
                double err = Math.abs(exp - out[i]);
                if (err > maxErr) maxErr = err;
                require(err <= 1e-12, "NormalNoise coord mismatch at " + i + ": " + exp + " vs " + out[i]);
            }

            // All 4 grid orders including negative dy = -2.0
            int nx = 5, ny = 9, nz = 4;
            double[] gridOut = new double[nx * ny * nz];
            for (int order : new int[]{NativeNoiseBatch.ORDER_XZY, NativeNoiseBatch.ORDER_XYZ,
                    NativeNoiseBatch.ORDER_YXZ, NativeNoiseBatch.ORDER_YZX}) {
                require(handle.evalGrid(-12.5, 4.0, nx, 64.0, -2.0, ny, 100.25, 4.0, nz, order, gridOut, 0),
                        "evalNormalGrid order " + order);
                int idx = 0;
                if (order == NativeNoiseBatch.ORDER_XZY) {
                    for (int ix = 0; ix < nx; ix++)
                        for (int iz = 0; iz < nz; iz++)
                            for (int iy = 0; iy < ny; iy++) {
                                double exp = normal.m_75380_(-12.5 + ix * 4.0, 64.0 + iy * -2.0, 100.25 + iz * 4.0);
                                require(Math.abs(exp - gridOut[idx++]) <= 1e-12, "NormalNoise XZY mismatch");
                            }
                } else if (order == NativeNoiseBatch.ORDER_XYZ) {
                    for (int ix = 0; ix < nx; ix++)
                        for (int iy = 0; iy < ny; iy++)
                            for (int iz = 0; iz < nz; iz++) {
                                double exp = normal.m_75380_(-12.5 + ix * 4.0, 64.0 + iy * -2.0, 100.25 + iz * 4.0);
                                require(Math.abs(exp - gridOut[idx++]) <= 1e-12, "NormalNoise XYZ mismatch");
                            }
                } else if (order == NativeNoiseBatch.ORDER_YXZ) {
                    for (int iy = 0; iy < ny; iy++)
                        for (int ix = 0; ix < nx; ix++)
                            for (int iz = 0; iz < nz; iz++) {
                                double exp = normal.m_75380_(-12.5 + ix * 4.0, 64.0 + iy * -2.0, 100.25 + iz * 4.0);
                                require(Math.abs(exp - gridOut[idx++]) <= 1e-12, "NormalNoise YXZ mismatch");
                            }
                } else {
                    for (int iy = 0; iy < ny; iy++)
                        for (int iz = 0; iz < nz; iz++)
                            for (int ix = 0; ix < nx; ix++) {
                                double exp = normal.m_75380_(-12.5 + ix * 4.0, 64.0 + iy * -2.0, 100.25 + iz * 4.0);
                                require(Math.abs(exp - gridOut[idx++]) <= 1e-12, "NormalNoise YZX mismatch");
                            }
                }
            }
            System.out.printf("  [OK] NativeNoiseBatch.NormalNoiseHandle fused 2xPerlin (2049 coords + 4 grid orders dy=-2, maxErr=%.3e)%n", maxErr);
        }
    }

    private static void checkBatchBlendedNoise(Random random) {
        net.minecraft.SharedConstants.m_142977_();
        net.minecraft.server.Bootstrap.m_135870_();
        var blended = new BlendedNoise(RandomSource.m_216335_(424242L), 0.25, 0.125, 80.0, 160.0, 8.0);
        try (var handle = NativeNoiseBatch.BlendedHandle.registerBlended(blended)) {
            require(handle != null && handle.isValid(), "registerBlended");

            // 2048 coords including negative Y (Overworld caves below Y=0!), Y=0, high Y
            int n = 2048;
            int[] xs = new int[n], ys = new int[n], zs = new int[n];
            double[] out = new double[n];
            for (int i = 0; i < n; i++) {
                xs[i] = random.nextInt(-50000, 50000);
                ys[i] = i % 11 == 0 ? 0 : random.nextInt(-64, 320);
                zs[i] = random.nextInt(-50000, 50000);
            }
            require(handle.evalCoords(xs, ys, zs, out, n), "evalBlendedCoords");
            double maxErr = 0.0;
            var ctx = new MutablePointContext();
            for (int i = 0; i < n; i++) {
                ctx.set(xs[i], ys[i], zs[i]);
                double exp = blended.m_207386_(ctx);
                double err = Math.abs(exp - out[i]);
                if (err > maxErr) maxErr = err;
                require(err <= 1e-12, "Blended coord mismatch at " + i + " (" + xs[i] + "," + ys[i] + "," + zs[i]
                        + "): " + exp + " vs " + out[i]);
            }

            // NoiseChunk 3D cell grid: ORDER_YXZ with dy = -1 (exact MC NoiseChunk cell loop!)
            int nx = 4, ny = 8, nz = 4;
            double[] gridOut = new double[nx * ny * nz];
            require(handle.evalGrid(-128, 1, nx, 63, -1, ny, 256, 1, nz, NativeNoiseBatch.ORDER_YXZ, gridOut, 0),
                    "evalBlendedGrid YXZ dy=-1");
            int idx = 0;
            for (int iy = 0; iy < ny; iy++) {
                for (int ix = 0; ix < nx; ix++) {
                    for (int iz = 0; iz < nz; iz++) {
                        int bx = -128 + ix, by = 63 - iy, bz = 256 + iz;
                        ctx.set(bx, by, bz);
                        double exp = blended.m_207386_(ctx);
                        double err = Math.abs(exp - gridOut[idx++]);
                        require(err <= 1e-12, "Blended YXZ mismatch at " + bx + "," + by + "," + bz);
                    }
                }
            }
            System.out.printf("  [OK] NativeNoiseBatch.BlendedHandle 40-octave fused (2048 coords + YXZ dy=-1, maxErr=%.3e)%n", maxErr);
        }
    }

    // ============================= 3. XHFP 40B TERRAIN FINALIZER PARITY =============================

    private static void checkXhfpTerrain(Random random) {
        int quads = 131; // non-multiple of 8 to test both AVX2 main loop and scalar tail
        ByteBuffer expected = NativeKernels.buffer(quads * NativeTerrain.XHFP_QUAD_BYTES);
        ByteBuffer actual = NativeKernels.buffer(quads * NativeTerrain.XHFP_QUAD_BYTES);

        var normalVec = new Vector3f();
        for (int q = 0; q < quads; q++) {
            int qb = q * NativeTerrain.XHFP_QUAD_BYTES;
            boolean flip = (q % 3 == 0);
            float[] xs = new float[4], ys = new float[4], zs = new float[4], us = new float[4], vs = new float[4];
            for (int v = 0; v < 4; v++) {
                int vb = qb + v * NativeTerrain.XHFP_VERTEX_STRIDE;
                short px = (short) random.nextInt(65536);
                short py = (short) random.nextInt(65536);
                short pz = (short) random.nextInt(65536);
                short tu = (short) random.nextInt(65536);
                short tv = (short) random.nextInt(65536);
                expected.putShort(vb, px).putShort(vb + 2, py).putShort(vb + 4, pz);
                expected.putShort(vb + 12, tu).putShort(vb + 14, tv);
                expected.putInt(vb + 20, 0xCAFEBABE ^ q); // midUV sentinel untouched
                actual.putShort(vb, px).putShort(vb + 2, py).putShort(vb + 4, pz);
                actual.putShort(vb + 12, tu).putShort(vb + 14, tv);
                actual.putInt(vb + 20, 0xCAFEBABE ^ q);

                xs[v] = (px & 0xFFFF) * (1.0f / 2048.0f) - 8.0f;
                ys[v] = (py & 0xFFFF) * (1.0f / 2048.0f) - 8.0f;
                zs[v] = (pz & 0xFFFF) * (1.0f / 2048.0f) - 8.0f;
                us[v] = (tu & 0xFFFF) * (1.0f / 32768.0f);
                vs[v] = (tv & 0xFFFF) * (1.0f / 32768.0f);
            }
            // Write flip flag into vertex 3's +28 slot in actual
            actual.putInt(qb + 148, flip ? 1 : 0);

            // Reference Iris NormalHelper + NormI8
            QuadView view = new QuadView() {
                @Override public float x(int i) { return xs[i]; }
                @Override public float y(int i) { return ys[i]; }
                @Override public float z(int i) { return zs[i]; }
                @Override public float u(int i) { return us[i]; }
                @Override public float v(int i) { return vs[i]; }
            };
            if (flip) {
                NormalHelper.computeFaceNormalFlipped(normalVec, view);
            } else {
                NormalHelper.computeFaceNormal(normalVec, view);
            }
            int packedNormal = net.irisshaders.iris.vertices.NormI8.pack(normalVec);
            int packedTangent = NormalHelper.computeTangent(normalVec.x, normalVec.y, normalVec.z, view);
            for (int v = 0; v < 4; v++) {
                int vb = qb + v * NativeTerrain.XHFP_VERTEX_STRIDE;
                expected.putInt(vb + 24, packedTangent);
                expected.putInt(vb + 28, packedNormal);
            }
        }

        require(NativeTerrain.finalizeXhfTerrainQuads(MemoryUtil.memAddress(actual), actual.capacity(), 0, quads),
                "finalizeXhfTerrainQuads");
        int diff = actual.mismatch(expected);
        require(diff == -1, "XHFP terrain mismatch at byte " + diff + " (quad " + (diff / 160) + ", off " + (diff % 160) + ")");
        System.out.println("  [OK] NativeTerrain.finalizeXhfTerrainQuads (131 quads normal+flipped, 100% bit-exact vs Iris NormalHelper)");
    }

    // ============================= 4. ZERO-COPY DIRECT QUAD SORT PARITY =============================

    private static void checkDirectQuadSort(Random random) {
        int stride = 36;
        for (boolean u32 : new boolean[]{false, true}) {
            for (int mode : new int[]{NativeTerrain.SORT_MODE_DISTANCE_SQ, NativeTerrain.SORT_MODE_ORTHO_Z}) {
                int quads = 517;
                ByteBuffer verts = NativeKernels.buffer(quads * 4 * stride);
                ByteBuffer centersOut = NativeKernels.buffer(quads * 3 * Float.BYTES);
                ByteBuffer idxOut = NativeKernels.buffer(quads * 6 * (u32 ? 4 : 2));
                ByteBuffer idxFromCenters = NativeKernels.buffer(quads * 6 * (u32 ? 4 : 2));

                float camX = 4.25f, camY = -1.5f, camZ = 9.75f;
                float[] dists = new float[quads];
                int[] expected = new int[quads];
                for (int q = 0; q < quads; q++) {
                    float x0 = (q % 19 == 0) ? 1.0f : random.nextFloat(-64, 64);
                    float y0 = random.nextFloat(-32, 32);
                    float z0 = (q % 23 == 0) ? -0.0f : random.nextFloat(-64, 64);
                    float x2 = x0 + random.nextFloat(-2, 2);
                    float y2 = y0 + random.nextFloat(-2, 2);
                    float z2 = z0 + random.nextFloat(-2, 2);
                    int p0 = q * 4 * stride;
                    int p2 = (q * 4 + 2) * stride;
                    verts.putFloat(p0, x0).putFloat(p0 + 4, y0).putFloat(p0 + 8, z0);
                    verts.putFloat(p2, x2).putFloat(p2 + 4, y2).putFloat(p2 + 8, z2);
                    float cx = (x0 + x2) * 0.5f;
                    float cy = (y0 + y2) * 0.5f;
                    float cz = (z0 + z2) * 0.5f;
                    if (mode == NativeTerrain.SORT_MODE_DISTANCE_SQ) {
                        float dx = cx - camX, dy = cy - camY, dz = cz - camZ;
                        dists[q] = dx * dx + dy * dy + dz * dz;
                    } else {
                        dists[q] = -cz;
                    }
                    expected[q] = q;
                }
                IntArrays.mergeSort(expected, (l, r) -> Float.compare(dists[r], dists[l]));

                require(NativeTerrain.sortQuadsDirectWithCenters(
                        MemoryUtil.memAddress(verts), 0, stride, quads,
                        camX, camY, camZ, mode,
                        MemoryUtil.memAddress(centersOut),
                        MemoryUtil.memAddress(idxOut), idxOut.capacity(), u32), "sortQuadsDirectWithCenters");

                for (int rank = 0; rank < quads; rank++) {
                    int base = expected[rank] * 4;
                    int[] want = {base, base + 1, base + 2, base + 2, base + 3, base};
                    for (int k = 0; k < 6; k++) {
                        int got = u32
                                ? idxOut.getInt((rank * 6 + k) * 4)
                                : (idxOut.getShort((rank * 6 + k) * 2) & 0xFFFF);
                        require(got == want[k], "sortQuadsDirect mismatch u32=" + u32 + " mode=" + mode
                                + " rank=" + rank + " k=" + k + " got=" + got + " want=" + want[k]);
                    }
                }

                require(NativeTerrain.sortQuadCentersDirect(
                        MemoryUtil.memAddress(centersOut), quads, camX, camY, camZ, mode,
                        MemoryUtil.memAddress(idxFromCenters), idxFromCenters.capacity(), u32),
                        "sortQuadCentersDirect");
                require(idxOut.mismatch(idxFromCenters) == -1, "centers direct sort matches vertex direct sort");
            }
        }
        System.out.println("  [OK] NativeTerrain.sortQuadsDirect & sortQuadCentersDirect (DISTANCE_SQ + ORTHO_Z, u16 + u32)");
    }

    // ============================= 5. EXISTING UNPACK & SORT + CIRCUIT BREAKERS =============================

    private static void checkUnpack(Random random) {
        var input = NativeKernels.buffer(4096 / 8 * Long.BYTES);
        var output = NativeKernels.buffer((1 + NativeTerrain.MAX_SECTION_RUNS) * Integer.BYTES);
        int[] expected = new int[4096];
        int[] actual = new int[4096];
        for (int bits = 4; bits <= 8; bits++) {
            int valuesPerLong = 64 / bits;
            long mask = (1L << bits) - 1;
            long repeat = Long.divideUnsigned(-1L >>> (64 - bits * valuesPerLong), mask);
            var words = new long[(expected.length + valuesPerLong - 1) / valuesPerLong];
            Arrays.setAll(words, i -> i % 43 == 9 ? random.nextLong() : (i / 7 & mask) * repeat);
            var storage = new SimpleBitStorage(bits, expected.length, words);
            storage.m_197970_(expected);
            input.asLongBuffer().put(words);
            require(NativeKernels.unpack(input, output, bits), "decode palette runs of width " + bits);
            int start = 0;
            int count = output.getInt(0);
            for (int i = 1; i <= count; i++) {
                int run = output.getInt(i * Integer.BYTES);
                int end = run >>> 8;
                Arrays.fill(actual, start, end, run & 255);
                start = end;
            }
            require(start == expected.length && Arrays.equals(expected, actual), "exact palette IDs for bits " + bits);

            Integer[] paletteValues = new Integer[1 << bits];
            Arrays.setAll(paletteValues, i -> i * 101);
            var palette = LinearPalette.m_188019_(bits, null, null, List.of(paletteValues));
            Integer[] resolved = new Integer[4096];
            require(NativeTerrain.tryUnpackMesh(storage, resolved, palette), "resolve actual section objects");
            for (int i = 0; i < resolved.length; i++) {
                require(resolved[i] == paletteValues[expected[i]], "exact palette object");
            }

            // Dense 4-bit must stay in Java (retired 0.91x regression)
            Arrays.setAll(words, i -> random.nextLong());
            var hash = HashMapPalette.m_187912_(bits, null, null, List.of(paletteValues));
            if (bits == 4) {
                require(!NativeTerrain.tryUnpackMesh(storage, resolved, hash), "4-bit dense must decline native");
            }
        }
        System.out.println("  [OK] NativeTerrain.unpackSectionRuns (4..8 bit) & 4-bit dense retirement");
    }

    private static void checkLegacySort(Random random) {
        for (int count : new int[]{512, 2048}) {
            float[] distances = new float[count];
            for (int i = 0; i < count; i++) {
                distances[i] = switch (i % 29) {
                    case 0 -> Float.intBitsToFloat(0xffc00042);
                    case 1 -> Float.NaN;
                    case 2 -> Float.POSITIVE_INFINITY;
                    case 3 -> Float.NEGATIVE_INFINITY;
                    case 4 -> -0.0f;
                    case 5 -> +0.0f;
                    default -> random.nextInt(-251, 251);
                };
            }
            int[] indices = new int[count];
            Arrays.setAll(indices, ignored -> random.nextInt(count));
            int[] expected = indices.clone();
            IntArrays.mergeSort(expected, (left, right) -> Float.compare(distances[right], distances[left]));
            require(NativeTerrain.trySortQuads(indices, distances), "legacy sort " + count);
            require(Arrays.equals(expected, indices), "exact stable index order");
        }
    }

    private static void checkCircuitBreakers() {
        require(!NativeKernels.unpack(ByteBuffer.allocate(8), NativeKernels.buffer(16), 4), "reject heap buffer");
        require(!NativeKernels.available(NativeKernels.Kernel.MESH)
                && NativeKernels.available(NativeKernels.Kernel.ENTITY_ARENA)
                && NativeKernels.available(NativeKernels.Kernel.NOISE_BATCH)
                && NativeKernels.available(NativeKernels.Kernel.XHFP_TERRAIN)
                && NativeKernels.available(NativeKernels.Kernel.SORT_DIRECT),
                "broken MESH disables ONLY MESH");
    }

    // ============================= 5B. HARDENING: EXTRACT, LOAD & DIRECT OOM =============================

    private static void checkHardeningExtractLoadAndDirectBounds() throws IOException {
        // (a) tryAllocateDirect invalid-size bounds & endianness
        require(NativeKernels.tryAllocateDirect(-1) == null, "negative direct size returns null");
        require(NativeKernels.tryAllocateDirect(Integer.MIN_VALUE) == null, "MIN_VALUE direct size returns null");
        ByteBuffer empty = NativeKernels.tryAllocateDirect(0);
        require(empty != null && empty.isDirect() && empty.capacity() == 0
                && empty.order() == ByteOrder.LITTLE_ENDIAN, "zero-byte direct buffer succeeds little-endian");

        // (b) extract non-atomic fallback + concurrent matching target + mismatch propagation + load invalid path
        Path tempDir = Files.createTempDirectory("velox-native-hardening-");
        try {
            byte[] payload = "stannum-abi8-hardening-payload".getBytes(java.nio.charset.StandardCharsets.UTF_8);

            // 1. AtomicMoveNotSupportedException -> retries with REPLACE_EXISTING
            Path staging1 = tempDir.resolve("staging1.tmp");
            Path target1 = tempDir.resolve("target1.dll");
            Files.write(staging1, payload);
            AtomicInteger calls1 = new AtomicInteger();
            NativeKernels.moveExtractedLibrary(staging1, target1, payload, (src, dst, opts) -> {
                calls1.incrementAndGet();
                if (hasOption(opts, StandardCopyOption.ATOMIC_MOVE)) {
                    throw new AtomicMoveNotSupportedException(src.toString(), dst.toString(), "simulated ramdisk");
                }
                Files.move(src, dst, opts);
            });
            require(calls1.get() == 2 && Files.exists(target1) && Arrays.equals(payload, Files.readAllBytes(target1)),
                    "AtomicMoveNotSupportedException retries non-atomic replace");

            // 2. UnsupportedOperationException -> retries with REPLACE_EXISTING
            Path staging2 = tempDir.resolve("staging2.tmp");
            Path target2 = tempDir.resolve("target2.dll");
            Files.write(staging2, payload);
            AtomicInteger calls2 = new AtomicInteger();
            NativeKernels.moveExtractedLibrary(staging2, target2, payload, (src, dst, opts) -> {
                calls2.incrementAndGet();
                if (hasOption(opts, StandardCopyOption.ATOMIC_MOVE)) {
                    throw new UnsupportedOperationException("simulated non-atomic fs");
                }
                Files.move(src, dst, opts);
            });
            require(calls2.get() == 2 && Files.exists(target2) && Arrays.equals(payload, Files.readAllBytes(target2)),
                    "UnsupportedOperationException retries non-atomic replace");

            // 3. Concurrent multi-instance startup: non-atomic replace fails with IOException while target already matches
            Path staging3 = tempDir.resolve("staging3.tmp");
            Path target3 = tempDir.resolve("target3.dll");
            Files.write(staging3, payload);
            Files.write(target3, payload);
            NativeKernels.moveExtractedLibrary(staging3, target3, payload, (src, dst, opts) -> {
                if (hasOption(opts, StandardCopyOption.ATOMIC_MOVE)) {
                    throw new AtomicMoveNotSupportedException(src.toString(), dst.toString(), "simulated non-atomic");
                }
                throw new IOException("simulated locked by concurrent instance");
            });
            require(Arrays.equals(payload, Files.readAllBytes(target3)),
                    "concurrent already-matching library succeeds despite move IOException");

            // 4. Target bytes do NOT match -> IOException must propagate
            Path staging4 = tempDir.resolve("staging4.tmp");
            Path target4 = tempDir.resolve("target4.dll");
            Files.write(staging4, payload);
            Files.write(target4, "corrupt".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            boolean threw = false;
            try {
                NativeKernels.moveExtractedLibrary(staging4, target4, payload, (src, dst, opts) -> {
                    throw new IOException("simulated disk failure");
                });
            } catch (IOException expected) {
                threw = true;
            }
            require(threw, "mismatched target must propagate IOException");

            // 5. loadFrom widens catch: invalid NUL path (InvalidPathException) + missing file + corrupt binary
            NativeKernels.LoadResult nulPath = NativeKernels.loadFrom(
                    "bad\0path.dll", "/nonexistent", "test-bad.dll", "Test", ".dll");
            require(!nulPath.loaded(), "invalid NUL path degrades cleanly without throwing");

            NativeKernels.LoadResult missingPath = NativeKernels.loadFrom(
                    tempDir.resolve("missing-stannum.dll").toString(), "/nonexistent", "test-missing.dll", "Test", ".dll");
            require(!missingPath.loaded(), "missing override path degrades cleanly without throwing");

            Path corruptLib = tempDir.resolve("corrupt-stannum.dll");
            Files.write(corruptLib, payload);
            NativeKernels.LoadResult corruptRes = NativeKernels.loadFrom(
                    corruptLib.toString(), "/nonexistent", "test-corrupt.dll", "Test", ".dll");
            require(!corruptRes.loaded(), "corrupt override binary degrades cleanly without throwing");

            // 6. Windows Application Control (Smart App Control / WDAC / Group Policy) UnsatisfiedLinkError detection
            require(NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError(
                    "velox.dll: 应用程序控制策略已阻止此文件。")),
                    "Must detect zh-CN Windows Application Control block");
            require(NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError(
                    "velox.dll: 應用程式控制原則已封鎖此檔案。")),
                    "Must detect zh-TW Windows Application Control block");
            require(NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError(
                    "velox.dll: An Application Control policy has blocked this file.")),
                    "Must detect en-US Windows Application Control block");
            require(NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError(
                    "velox.dll: アプリケーション制御ポリシーにより、このファイルがブロックされました。")),
                    "Must detect ja-JP Windows Application Control block");
            require(NativeKernels.isApplicationControlBlocked(new RuntimeException("wrapper",
                    new UnsatisfiedLinkError("This program is blocked by group policy"))),
                    "Must detect wrapped group policy block");
            require(!NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError(
                    "Expected native ABI 8, found 7")),
                    "ABI mismatch must not be misclassified as Application Control");
            require(!NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError(
                    "velox.dll: Can't find dependent libraries")),
                    "Missing dependent library must not be misclassified as Application Control");
            require(!NativeKernels.isApplicationControlBlocked(new IllegalStateException(
                    "An Application Control policy has blocked this file")),
                    "Non-UnsatisfiedLinkError must not be classified as DLL Application Control block");
            require(!NativeKernels.isApplicationControlBlocked(new UnsatisfiedLinkError()),
                    "Null-message UnsatisfiedLinkError must not throw or match");
        } finally {
            try (var stream = Files.walk(tempDir)) {
                stream.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            }
        }
        System.out.println("  [OK] Hardening: tryAllocateDirect bounds, extract non-atomic/concurrent move, loadFrom fallback");
    }

    private static boolean hasOption(CopyOption[] opts, CopyOption target) {
        if (opts == null) return false;
        for (CopyOption opt : opts) {
            if (opt == target) return true;
        }
        return false;
    }

    private static void checkDirectMemoryOomGracefulFallback(Random random) throws Exception {
        net.minecraft.SharedConstants.m_142977_();
        net.minecraft.server.Bootstrap.m_135870_();

        // Pre-register valid noise handles before exhausting direct memory so we can also verify Scratch OOM on a fresh thread
        var perlin = PerlinNoise.m_230532_(RandomSource.m_216335_(111L), IntStream.rangeClosed(-5, 0));
        var normal = NormalNoise.m_230504_(RandomSource.m_216335_(222L), -4, 1.0, 1.0, 1.0, 1.0);
        var blended = new BlendedNoise(RandomSource.m_216335_(333L), 0.25, 0.125, 80.0, 160.0, 8.0);
        var octField = PerlinNoise.class.getDeclaredField("f_75390_");
        var ampField = PerlinNoise.class.getDeclaredField("f_75391_");
        var vfacField = PerlinNoise.class.getDeclaredField("f_75392_");
        var ifacField = PerlinNoise.class.getDeclaredField("f_75393_");
        octField.setAccessible(true);
        ampField.setAccessible(true);
        vfacField.setAccessible(true);
        ifacField.setAccessible(true);
        var octaves = (ImprovedNoise[]) octField.get(perlin);
        var amps = (it.unimi.dsi.fastutil.doubles.DoubleList) ampField.get(perlin);
        double inFac = ifacField.getDouble(perlin);
        double valFac = vfacField.getDouble(perlin);

        float[][] taczPart = new float[][]{makeTacZSharedCube(random, 8, 6)};
        float[][] citadelPart = new float[][]{
                PackedCitadelGeometry.pack(0, 0, -4f, -2f, -3f, 8f, 12f, 6f, 0f, 0f, 0f, false, 64f, 64f)};
        float[] expandedPart = makeTacZExpandedCube(random, 6);

        try (var perlinHandle = NativeNoiseBatch.PerlinHandle.registerPerlin(octaves, amps, inFac, valFac);
             var normalHandle = NativeNoiseBatch.NormalNoiseHandle.registerNormalNoise(normal);
             var blendedHandle = NativeNoiseBatch.BlendedHandle.registerBlended(blended)) {
            require(perlinHandle != null && normalHandle != null && blendedHandle != null, "pre-OOM handles registered");

            // Exhaust tight -XX:MaxDirectMemorySize cleanly via tryAllocateDirect (capped at 64 MiB safety guard)
            List<ByteBuffer> held = new ArrayList<>();
            long drained = 0L;
            for (int chunk : new int[]{65_536, 8_192, 1_024, 256, 64}) {
                while (drained < 64L * 1024L * 1024L) {
                    ByteBuffer b = NativeKernels.tryAllocateDirect(chunk);
                    if (b == null) {
                        break;
                    }
                    held.add(b);
                    drained += chunk;
                }
            }
            require(NativeKernels.tryAllocateDirect(256) == null,
                    "loaded-oom requires tight -XX:MaxDirectMemorySize (e.g. -XX:MaxDirectMemorySize=2m); drained=" + drained);

            // Run ALL callers on a brand-new thread so ThreadLocal scratch/section/sort/batch/workspace allocations hit OOM too!
            AtomicReference<Throwable> workerError = new AtomicReference<>();
            Thread worker = new Thread(() -> {
                try {
                    require(NativeKernels.tryAllocateDirect(512) == null, "direct OOM returns null");
                    require(NativeEntityArena.uploadTacZPart(taczPart) == null, "uploadTacZPart returns null on OOM");
                    require(NativeEntityArena.uploadCitadelPart(citadelPart) == null, "uploadCitadelPart returns null on OOM");
                    require(NativeEntityArena.uploadExpandedPart(expandedPart, 6) == null, "uploadExpandedPart returns null on OOM");
                    require(NativeEntityArena.builder().addExpandedQuads(expandedPart, 6).build() == null,
                            "Builder.build returns null on OOM");

                    require(NativeNoiseBatch.PerlinHandle.registerPerlin(octaves, amps, inFac, valFac) == null,
                            "registerPerlin returns null on OOM");
                    require(NativeNoiseBatch.NormalNoiseHandle.registerNormalNoise(normal) == null,
                            "registerNormalNoise returns null on OOM");
                    require(NativeNoiseBatch.BlendedHandle.registerBlended(blended) == null,
                            "registerBlended returns null on OOM");

                    double[] xs = new double[16], ys = new double[16], zs = new double[16], out = new double[16];
                    int[] ixs = new int[16], iys = new int[16], izs = new int[16];
                    require(!perlinHandle.evalCoords(xs, ys, zs, out, 16, 0.0, 0.0, false),
                            "PerlinHandle.evalCoords returns false on Scratch OOM");
                    require(!perlinHandle.evalGrid(0, 1, 4, 0, 1, 2, 0, 1, 2, NativeNoiseBatch.ORDER_XZY,
                            0.0, 0.0, false, out, 0), "PerlinHandle.evalGrid returns false on Scratch OOM");
                    require(!normalHandle.evalCoords(xs, ys, zs, out, 16),
                            "NormalNoiseHandle.evalCoords returns false on Scratch OOM");
                    require(!normalHandle.evalGrid(0, 1, 4, 0, 1, 2, 0, 1, 2, NativeNoiseBatch.ORDER_XZY, out, 0),
                            "NormalNoiseHandle.evalGrid returns false on Scratch OOM");
                    require(!blendedHandle.evalCoords(ixs, iys, izs, out, 16),
                            "BlendedHandle.evalCoords returns false on Scratch OOM");
                    require(!blendedHandle.evalGrid(0, 1, 4, 0, 1, 2, 0, 1, 2, NativeNoiseBatch.ORDER_YXZ, out, 0),
                            "BlendedHandle.evalGrid returns false on Scratch OOM");

                    // NativeTerrain.tryUnpackMesh & trySortQuads on fresh ThreadLocal Section/Sort
                    var storage = new SimpleBitStorage(4, 4096);
                    Integer[] paletteVals = IntStream.range(0, 16).boxed().toArray(Integer[]::new);
                    var palette = LinearPalette.m_188019_(4, null, null, List.of(paletteVals));
                    require(!NativeTerrain.tryUnpackMesh(storage, new Integer[4096], palette),
                            "tryUnpackMesh returns false on Section direct OOM");

                    float[] dists = new float[512];
                    int[] idxs = new int[512];
                    for (int i = 0; i < 512; i++) {
                        dists[i] = i; // ascending => unsorted for descending sort so ordered() returns false
                        idxs[i] = i;
                    }
                    require(!NativeTerrain.trySortQuads(idxs, dists), "trySortQuads returns false on Sort direct OOM");

                    // NativeTacZEntity.tryWrite on fresh ThreadLocal Batch (empty list passes vertices>=48 check into Batch alloc)
                    require(!NativeTacZEntity.tryWrite(List.of(), 0, 0, new Matrix4f(), 1L, 48, -1, 0, 0, 0, (short) 0),
                            "NativeTacZEntity.tryWrite returns false on Batch direct OOM");

                    if (NativeKernels.available(NativeKernels.Kernel.WEATHER)) {
                        require(NativeWeather.columns(0, 0, 10) == null,
                                "NativeWeather.columns returns null on Workspace direct OOM");
                    }

                    // Direct OOM must NOT trip kernel circuit breakers!
                    require(NativeEntityArena.isAvailable() && NativeNoiseBatch.isAvailable()
                            && NativeTerrain.isXhfpAvailable() && NativeTerrain.isSortDirectAvailable()
                            && NativeKernels.available(NativeKernels.Kernel.MESH)
                            && NativeKernels.available(NativeKernels.Kernel.SORT)
                            && NativeKernels.available(NativeKernels.Kernel.ENTITY),
                            "direct OOM must not trip kernel circuit breakers");
                } catch (Throwable t) {
                    workerError.set(t);
                }
            }, "oom-fallback-verifier");
            worker.start();
            worker.join();
            if (workerError.get() != null) {
                throw new AssertionError("Direct OOM worker assertion failed", workerError.get());
            }

            // Release direct buffers and verify normal allocation/native ops recover cleanly
            held.clear();
            System.gc();
            try (var recovered = NativeEntityArena.uploadExpandedPart(expandedPart, 6)) {
                require(recovered != null && recovered.isValid(), "recovery after direct memory release");
            }
        }
        System.out.println("  [OK] Real DirectByteBuffer OOM (-XX:MaxDirectMemorySize): all wrappers returned null/false cleanly & recovered");
    }

    // ============================= 6. REAL MICROBENCHMARKS =============================

    private static void runMicrobenchmarks(Random random) throws ReflectiveOperationException {
        System.out.println("--- ABI 8 Microbenchmarks (Java vs Rust AVX2+FMA) ---");

        // 1) Entity Shared Cubes (8 cubes = 192 vertices, 56B, 56B+20B foil, 36B)
        float[][] shared8 = new float[8][];
        for (int i = 0; i < 8; i++) shared8[i] = makeTacZSharedCube(random, 8, 6);
        float[][] expanded8 = new float[8][];
        for (int i = 0; i < 8; i++) expanded8[i] = makeTacZExpandedCube(random, 6);

        var posMat = new Matrix4f().translation(2.5f, -1.25f, 4.0f).rotateX(0.5f).rotateY(1.1f);
        var normMat = new Matrix3f();
        posMat.normal(normMat);
        int verts = 8 * 24;
        ByteBuffer out56 = NativeKernels.buffer(verts * 56);
        ByteBuffer out36 = NativeKernels.buffer(verts * 36);
        ByteBuffer out20 = NativeKernels.buffer(verts * 20);
        long p56 = MemoryUtil.memAddress(out56), p36 = MemoryUtil.memAddress(out36), p20 = MemoryUtil.memAddress(out20);

        try (var hShared = NativeEntityArena.uploadTacZPart(shared8);
             var hExpanded = NativeEntityArena.uploadTacZPart(expanded8)) {
            int warm = 4_000, iters = 30_000;
            // Shared 56B
            for (int i = 0; i < warm; i++) {
                writeJavaTacZRef56And20(shared8, posMat, p56, 0L, -1, 0, 240, 1, (short) 0);
                NativeEntityArena.writeShader56(hShared, posMat, p56, out56.capacity(), -1, 0, 240, 1, (short) 0);
            }
            long t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) writeJavaTacZRef56And20(shared8, posMat, p56, 0L, -1, 0, 240, 1, (short) 0);
            long javaShared56 = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) NativeEntityArena.writeShader56(hShared, posMat, p56, out56.capacity(), -1, 0, 240, 1, (short) 0);
            long rustShared56 = System.nanoTime() - t0;
            printBench("Entity Shared 56B (8 cubes, 192v)", javaShared56, rustShared56, iters);

            // Shared 56B + 20B Foil
            for (int i = 0; i < warm; i++) {
                writeJavaTacZRef56And20(shared8, posMat, p56, p20, -1, 0, 240, 1, (short) 0);
                NativeEntityArena.writeShader56Foil(hShared, posMat, p56, out56.capacity(), p20, out20.capacity(), -1, 0, 240, 1, (short) 0);
            }
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) writeJavaTacZRef56And20(shared8, posMat, p56, p20, -1, 0, 240, 1, (short) 0);
            long javaFoil = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) NativeEntityArena.writeShader56Foil(hShared, posMat, p56, out56.capacity(), p20, out20.capacity(), -1, 0, 240, 1, (short) 0);
            long rustFoil = System.nanoTime() - t0;
            printBench("Entity Shared 56B+20B Foil (192v)", javaFoil, rustFoil, iters);

            // Shared 36B Vanilla
            for (int i = 0; i < warm; i++) {
                writeJavaTacZRef36(shared8, posMat, normMat, p36, -1, 0, 240);
                NativeEntityArena.writeVanilla36(hShared, posMat, normMat, p36, out36.capacity(), -1, 0, 240);
            }
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) writeJavaTacZRef36(shared8, posMat, normMat, p36, -1, 0, 240);
            long javaShared36 = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) NativeEntityArena.writeVanilla36(hShared, posMat, normMat, p36, out36.capacity(), -1, 0, 240);
            long rustShared36 = System.nanoTime() - t0;
            printBench("Entity Shared 36B Vanilla (192v)", javaShared36, rustShared36, iters);

            // Expanded 56B (formerly 0.68x-0.84x regression -> now zero-copy AVX2!)
            for (int i = 0; i < warm; i++) {
                writeJavaTacZRef56And20(expanded8, posMat, p56, 0L, -1, 0, 240, 1, (short) 0);
                NativeEntityArena.writeShader56(hExpanded, posMat, p56, out56.capacity(), -1, 0, 240, 1, (short) 0);
            }
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) writeJavaTacZRef56And20(expanded8, posMat, p56, 0L, -1, 0, 240, 1, (short) 0);
            long javaExp56 = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) NativeEntityArena.writeShader56(hExpanded, posMat, p56, out56.capacity(), -1, 0, 240, 1, (short) 0);
            long rustExp56 = System.nanoTime() - t0;
            printBench("Entity Expanded 56B (48 quads)", javaExp56, rustExp56, iters);

            // Expanded 36B
            for (int i = 0; i < warm; i++) {
                writeJavaTacZRef36(expanded8, posMat, normMat, p36, -1, 0, 240);
                NativeEntityArena.writeVanilla36(hExpanded, posMat, normMat, p36, out36.capacity(), -1, 0, 240);
            }
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) writeJavaTacZRef36(expanded8, posMat, normMat, p36, -1, 0, 240);
            long javaExp36 = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) NativeEntityArena.writeVanilla36(hExpanded, posMat, normMat, p36, out36.capacity(), -1, 0, 240);
            long rustExp36 = System.nanoTime() - t0;
            printBench("Entity Expanded 36B (48 quads)", javaExp36, rustExp36, iters);

            // Multi-part Batch Draw-Command API (16 parts x 4 cubes = 1536 vertices in 1 JNI call)
            int parts = 16;
            float[][][] multiParts = new float[parts][4][];
            NativeEntityArena.GeometryHandle[] handles = new NativeEntityArena.GeometryHandle[parts];
            Matrix4f[] mats = new Matrix4f[parts];
            for (int p = 0; p < parts; p++) {
                for (int c = 0; c < 4; c++) multiParts[p][c] = makeTacZSharedCube(random, 8, 6);
                handles[p] = NativeEntityArena.uploadTacZPart(multiParts[p]);
                mats[p] = new Matrix4f().translation(p * 0.25f, -p * 0.1f, 1.0f).rotateY(p * 0.2f);
            }
            int batchVerts = parts * 4 * 24;
            ByteBuffer bOut56 = NativeKernels.buffer(batchVerts * 56);
            ByteBuffer bCmds = NativeKernels.buffer(parts * NativeEntityArena.DRAW_CMD_BYTES);
            long bp56 = MemoryUtil.memAddress0(bOut56), bcPtr = MemoryUtil.memAddress0(bCmds);
            int bWarm = 800, bIters = 6_000;
            try {
                for (int i = 0; i < bWarm; i++) {
                    long dst = bp56;
                    for (int p = 0; p < parts; p++) {
                        writeJavaTacZRef56And20(multiParts[p], mats[p], dst, 0L, -1, 0, 240, 1, (short) 0);
                        dst += 96L * 56L;
                    }
                    for (int p = 0; p < parts; p++) {
                        NativeEntityArena.putCommand(bcPtr + (long) p * NativeEntityArena.DRAW_CMD_BYTES,
                                handles[p], mats[p], null, -1, 0, 240, 1, (short) 0, -1);
                    }
                    NativeEntityArena.writeEntityBatch(bcPtr, parts, bp56, bOut56.capacity(), 0L, 0, NativeEntityArena.FORMAT_IRIS_ENTITY_56);
                }
                t0 = System.nanoTime();
                for (int i = 0; i < bIters; i++) {
                    long dst = bp56;
                    for (int p = 0; p < parts; p++) {
                        writeJavaTacZRef56And20(multiParts[p], mats[p], dst, 0L, -1, 0, 240, 1, (short) 0);
                        dst += 96L * 56L;
                    }
                }
                long javaBatch = System.nanoTime() - t0;
                t0 = System.nanoTime();
                for (int i = 0; i < bIters; i++) {
                    for (int p = 0; p < parts; p++) {
                        NativeEntityArena.putCommand(bcPtr + (long) p * NativeEntityArena.DRAW_CMD_BYTES,
                                handles[p], mats[p], null, -1, 0, 240, 1, (short) 0, -1);
                    }
                    NativeEntityArena.writeEntityBatch(bcPtr, parts, bp56, bOut56.capacity(), 0L, 0, NativeEntityArena.FORMAT_IRIS_ENTITY_56);
                }
                long rustBatch = System.nanoTime() - t0;
                printBench("Entity Batch 56B (16 parts, 1536v)", javaBatch, rustBatch, bIters);
            } finally {
                for (var h : handles) if (h != null) h.close();
            }
        }

        // 2) Batch Perlin (16x48 slice = 768 points, 10 octaves)
        var perlin = PerlinNoise.m_230532_(RandomSource.m_216335_(777L), IntStream.rangeClosed(-9, 0));
        var octField = PerlinNoise.class.getDeclaredField("f_75390_");
        var ampField = PerlinNoise.class.getDeclaredField("f_75391_");
        var vfacField = PerlinNoise.class.getDeclaredField("f_75392_");
        var ifacField = PerlinNoise.class.getDeclaredField("f_75393_");
        octField.setAccessible(true); ampField.setAccessible(true); vfacField.setAccessible(true); ifacField.setAccessible(true);
        try (var pHandle = NativeNoiseBatch.PerlinHandle.registerPerlin(
                (ImprovedNoise[]) octField.get(perlin),
                (it.unimi.dsi.fastutil.doubles.DoubleList) ampField.get(perlin),
                ifacField.getDouble(perlin), vfacField.getDouble(perlin))) {
            double[] slice = new double[4 * 48 * 4];
            int warm = 500, iters = 3_000;
            double sink = 0;
            for (int i = 0; i < warm; i++) {
                int k = 0;
                for (int ix = 0; ix < 4; ix++)
                    for (int iz = 0; iz < 4; iz++)
                        for (int iy = 0; iy < 48; iy++)
                            slice[k++] = perlin.m_75408_(ix * 4.0, -64.0 + iy * 8.0, iz * 4.0);
                pHandle.evalGrid(0.0, 4.0, 4, -64.0, 8.0, 48, 0.0, 4.0, 4, NativeNoiseBatch.ORDER_XZY, 0, 0, false, slice, 0);
            }
            long t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) {
                int k = 0;
                for (int ix = 0; ix < 4; ix++)
                    for (int iz = 0; iz < 4; iz++)
                        for (int iy = 0; iy < 48; iy++)
                            slice[k++] = perlin.m_75408_(ix * 4.0 + i, -64.0 + iy * 8.0, iz * 4.0);
                sink += slice[0];
            }
            long javaPerlin = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) {
                pHandle.evalGrid(i, 4.0, 4, -64.0, 8.0, 48, 0.0, 4.0, 4, NativeNoiseBatch.ORDER_XZY, 0, 0, false, slice, 0);
                sink += slice[0];
            }
            long rustPerlin = System.nanoTime() - t0;
            if (sink == Double.NEGATIVE_INFINITY) System.out.println(sink);
            printBench("Batch Perlin Grid (768 pts, 10 oct)", javaPerlin, rustPerlin, iters);
        }

        // 2b) Fused NormalNoise (evalCoords across count = 32, 64, 128, 256, 768 + evalGrid 768 pts)
        var normal = NormalNoise.m_230504_(RandomSource.m_216335_(999L), -7, 1.0, 1.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0, 1.0);
        try (var nHandle = NativeNoiseBatch.NormalNoiseHandle.registerNormalNoise(normal)) {
            double sink = 0;
            for (int count : new int[]{32, 64, 128, 256, 768}) {
                double[] xs = new double[count], ys = new double[count], zs = new double[count], out = new double[count];
                for (int k = 0; k < count; k++) {
                    xs[k] = -100.0 + k * 0.25;
                    ys[k] = -64.0 + (k % 48) * 8.0;
                    zs[k] = 200.0 + k * 0.25;
                }
                int warm = Math.max(300, 32_000 / count);
                int iters = Math.max(1_000, 200_000 / count);
                for (int i = 0; i < warm; i++) {
                    for (int k = 0; k < count; k++) out[k] = normal.m_75380_(xs[k], ys[k], zs[k]);
                    nHandle.evalCoords(xs, ys, zs, out, count);
                }
                long t0 = System.nanoTime();
                for (int i = 0; i < iters; i++) {
                    double off = i * 0.125;
                    for (int k = 0; k < count; k++) out[k] = normal.m_75380_(xs[k] + off, ys[k], zs[k]);
                    sink += out[0];
                }
                long javaN = System.nanoTime() - t0;
                t0 = System.nanoTime();
                for (int i = 0; i < iters; i++) {
                    xs[0] = -100.0 + i * 0.125;
                    nHandle.evalCoords(xs, ys, zs, out, count);
                    sink += out[0];
                }
                long rustN = System.nanoTime() - t0;
                printBench("NormalNoise Coords (" + count + " pts, 2x9o)", javaN, rustN, iters);
            }
            // NormalNoise Grid (4x48x4 = 768 pts, ORDER_XZY)
            double[] gridOut = new double[768];
            int warm = 400, iters = 2_000;
            for (int i = 0; i < warm; i++) {
                int k = 0;
                for (int ix = 0; ix < 4; ix++)
                    for (int iz = 0; iz < 4; iz++)
                        for (int iy = 0; iy < 48; iy++)
                            gridOut[k++] = normal.m_75380_(ix * 4.0, -64.0 + iy * 8.0, iz * 4.0);
                nHandle.evalGrid(0.0, 4.0, 4, -64.0, 8.0, 48, 0.0, 4.0, 4, NativeNoiseBatch.ORDER_XZY, gridOut, 0);
            }
            long t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) {
                int k = 0;
                for (int ix = 0; ix < 4; ix++)
                    for (int iz = 0; iz < 4; iz++)
                        for (int iy = 0; iy < 48; iy++)
                            gridOut[k++] = normal.m_75380_(ix * 4.0 + i, -64.0 + iy * 8.0, iz * 4.0);
                sink += gridOut[0];
            }
            long javaNg = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) {
                nHandle.evalGrid(i, 4.0, 4, -64.0, 8.0, 48, 0.0, 4.0, 4, NativeNoiseBatch.ORDER_XZY, gridOut, 0);
                sink += gridOut[0];
            }
            long rustNg = System.nanoTime() - t0;
            if (sink == Double.NEGATIVE_INFINITY) System.out.println(sink);
            printBench("NormalNoise Grid XZY (768 pts, 2x9o)", javaNg, rustNg, iters);
        }

        // 3) Batch BlendedNoise 40-octave (4x8x4 = 128 pts cell, ORDER_YXZ dy=-1)
        var blended = new BlendedNoise(RandomSource.m_216335_(888L), 0.25, 0.125, 80.0, 160.0, 8.0);
        try (var bHandle = NativeNoiseBatch.BlendedHandle.registerBlended(blended)) {
            double[] cell = new double[128];
            int warm = 400, iters = 2_000;
            double sink = 0;
            var ctx = new MutablePointContext();
            for (int i = 0; i < warm; i++) {
                int k = 0;
                for (int iy = 0; iy < 8; iy++)
                    for (int ix = 0; ix < 4; ix++)
                        for (int iz = 0; iz < 4; iz++) {
                            ctx.set(ix, 63 - iy, iz);
                            cell[k++] = blended.m_207386_(ctx);
                        }
                bHandle.evalGrid(0, 1, 4, 63, -1, 8, 0, 1, 4, NativeNoiseBatch.ORDER_YXZ, cell, 0);
            }
            long t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) {
                int k = 0;
                int x0 = i * 4;
                for (int iy = 0; iy < 8; iy++)
                    for (int ix = 0; ix < 4; ix++)
                        for (int iz = 0; iz < 4; iz++) {
                            ctx.set(x0 + ix, 63 - iy, iz);
                            cell[k++] = blended.m_207386_(ctx);
                        }
                sink += cell[0];
            }
            long javaBlend = System.nanoTime() - t0;
            t0 = System.nanoTime();
            for (int i = 0; i < iters; i++) {
                bHandle.evalGrid(i * 4, 1, 4, 63, -1, 8, 0, 1, 4, NativeNoiseBatch.ORDER_YXZ, cell, 0);
                sink += cell[0];
            }
            long rustBlend = System.nanoTime() - t0;
            if (sink == Double.NEGATIVE_INFINITY) System.out.println(sink);
            printBench("Batch BlendedNoise 40-oct (128 cell)", javaBlend, rustBlend, iters);
        }

        // 4) XHFP 40B Terrain Finalizer (512 quads)
        int xQuads = 512;
        ByteBuffer xBuf = NativeKernels.buffer(xQuads * 160);
        long xPtr = MemoryUtil.memAddress(xBuf);
        for (int q = 0; q < xQuads; q++) {
            for (int v = 0; v < 4; v++) {
                int vb = q * 160 + v * 40;
                xBuf.putShort(vb, (short) (16384 + (v & 1) * 2048));
                xBuf.putShort(vb + 2, (short) (16384 + (v >> 1) * 2048));
                xBuf.putShort(vb + 4, (short) 16384);
                xBuf.putShort(vb + 12, (short) ((v & 1) * 4096));
                xBuf.putShort(vb + 14, (short) ((v >> 1) * 4096));
            }
            xBuf.putInt(q * 160 + 148, 0);
        }
        var nVec = new Vector3f();
        int xWarm = 1_000, xIters = 10_000;
        for (int i = 0; i < xWarm; i++) {
            javaXhfpFinalize(xPtr, xQuads, nVec);
            NativeTerrain.finalizeXhfTerrainQuads(xPtr, xBuf.capacity(), 0, xQuads);
        }
        long t0 = System.nanoTime();
        for (int i = 0; i < xIters; i++) javaXhfpFinalize(xPtr, xQuads, nVec);
        long javaXhfp = System.nanoTime() - t0;
        t0 = System.nanoTime();
        for (int i = 0; i < xIters; i++) NativeTerrain.finalizeXhfTerrainQuads(xPtr, xBuf.capacity(), 0, xQuads);
        long rustXhfp = System.nanoTime() - t0;
        printBench("XHFP 40B Terrain Finalizer (512q)", javaXhfp, rustXhfp, xIters);

        // 5) Zero-Copy Direct Quad Sort (2048 quads: center + dist² + sort + u16 index emit)
        int sQuads = 2048;
        int stride = 36;
        ByteBuffer sVerts = NativeKernels.buffer(sQuads * 4 * stride);
        ByteBuffer sIdx = NativeKernels.buffer(sQuads * 6 * 2);
        long svPtr = MemoryUtil.memAddress(sVerts), siPtr = MemoryUtil.memAddress(sIdx);
        for (int q = 0; q < sQuads; q++) {
            int p0 = q * 4 * stride, p2 = (q * 4 + 2) * stride;
            sVerts.putFloat(p0, random.nextFloat(-64, 64)).putFloat(p0 + 4, random.nextFloat(-32, 32)).putFloat(p0 + 8, random.nextFloat(-64, 64));
            sVerts.putFloat(p2, random.nextFloat(-64, 64)).putFloat(p2 + 4, random.nextFloat(-32, 32)).putFloat(p2 + 8, random.nextFloat(-64, 64));
        }
        int sWarm = 500, sIters = 4_000;
        for (int i = 0; i < sWarm; i++) {
            javaDirectSortRef(sVerts, stride, sQuads, 1f, 2f, 3f, siPtr);
            NativeTerrain.sortQuadsDirect(svPtr, 0, stride, sQuads, 1f, 2f, 3f, NativeTerrain.SORT_MODE_DISTANCE_SQ, siPtr, sIdx.capacity(), false);
        }
        t0 = System.nanoTime();
        for (int i = 0; i < sIters; i++) javaDirectSortRef(sVerts, stride, sQuads, 1f, 2f, 3f, siPtr);
        long javaSort = System.nanoTime() - t0;
        t0 = System.nanoTime();
        for (int i = 0; i < sIters; i++) {
            NativeTerrain.sortQuadsDirect(svPtr, 0, stride, sQuads, 1f, 2f, 3f, NativeTerrain.SORT_MODE_DISTANCE_SQ, siPtr, sIdx.capacity(), false);
        }
        long rustSort = System.nanoTime() - t0;
        printBench("Direct Quad Sort (2048q, full pipe)", javaSort, rustSort, sIters);
    }

    private static void javaXhfpFinalize(long ptr, int quads, Vector3f normalVec) {
        final float[] xs = new float[4], ys = new float[4], zs = new float[4], us = new float[4], vs = new float[4];
        QuadView view = new QuadView() {
            @Override public float x(int i) { return xs[i]; }
            @Override public float y(int i) { return ys[i]; }
            @Override public float z(int i) { return zs[i]; }
            @Override public float u(int i) { return us[i]; }
            @Override public float v(int i) { return vs[i]; }
        };
        for (int q = 0; q < quads; q++) {
            long qb = ptr + (long) q * 160L;
            for (int v = 0; v < 4; v++) {
                long vb = qb + (long) v * 40L;
                xs[v] = (MemoryUtil.memGetShort(vb) & 0xFFFF) * (1.0f / 2048.0f) - 8.0f;
                ys[v] = (MemoryUtil.memGetShort(vb + 2L) & 0xFFFF) * (1.0f / 2048.0f) - 8.0f;
                zs[v] = (MemoryUtil.memGetShort(vb + 4L) & 0xFFFF) * (1.0f / 2048.0f) - 8.0f;
                us[v] = (MemoryUtil.memGetShort(vb + 12L) & 0xFFFF) * (1.0f / 32768.0f);
                vs[v] = (MemoryUtil.memGetShort(vb + 14L) & 0xFFFF) * (1.0f / 32768.0f);
            }
            NormalHelper.computeFaceNormal(normalVec, view);
            int pn = net.irisshaders.iris.vertices.NormI8.pack(normalVec);
            int pt = NormalHelper.computeTangent(normalVec.x, normalVec.y, normalVec.z, view);
            for (int v = 0; v < 4; v++) {
                long vb = qb + (long) v * 40L;
                MemoryUtil.memPutInt(vb + 24L, pt);
                MemoryUtil.memPutInt(vb + 28L, pn);
            }
        }
    }

    private static void javaDirectSortRef(ByteBuffer verts, int stride, int quads, float cx, float cy, float cz, long idxPtr) {
        float[] dists = new float[quads];
        int[] indices = new int[quads];
        long baseAddr = MemoryUtil.memAddress(verts);
        int qStride = stride * 4;
        int v2Off = stride * 2;
        for (int q = 0; q < quads; q++) {
            long p0 = baseAddr + (long) q * qStride;
            long p2 = p0 + v2Off;
            float mx = (MemoryUtil.memGetFloat(p0) + MemoryUtil.memGetFloat(p2)) * 0.5f - cx;
            float my = (MemoryUtil.memGetFloat(p0 + 4L) + MemoryUtil.memGetFloat(p2 + 4L)) * 0.5f - cy;
            float mz = (MemoryUtil.memGetFloat(p0 + 8L) + MemoryUtil.memGetFloat(p2 + 8L)) * 0.5f - cz;
            dists[q] = mx * mx + my * my + mz * mz;
            indices[q] = q;
        }
        IntArrays.mergeSort(indices, (l, r) -> Float.compare(dists[r], dists[l]));
        long dst = idxPtr;
        for (int q : indices) {
            short b = (short) (q * 4);
            MemoryUtil.memPutShort(dst, b);
            MemoryUtil.memPutShort(dst + 2L, (short) (b + 1));
            MemoryUtil.memPutShort(dst + 4L, (short) (b + 2));
            MemoryUtil.memPutShort(dst + 6L, (short) (b + 2));
            MemoryUtil.memPutShort(dst + 8L, (short) (b + 3));
            MemoryUtil.memPutShort(dst + 10L, b);
            dst += 12L;
        }
    }

    private static void printBench(String name, long javaNs, long rustNs, int iters) {
        double jUs = javaNs / (iters * 1000.0);
        double rUs = rustNs / (iters * 1000.0);
        double speedup = (double) javaNs / Math.max(1L, rustNs);
        System.out.printf("  %-38s Java: %7.2f us | Rust AVX2: %7.2f us | Speedup: %.2fx%n",
                name, jUs, rUs, speedup);
    }

    private static void fillByte(ByteBuffer buf, byte val) {
        for (int i = 0; i < buf.capacity(); i++) {
            buf.put(i, val);
        }
    }

    private static final class MutablePointContext implements DensityFunction.FunctionContext {
        private int x, y, z;

        void set(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override public int m_207115_() { return x; }
        @Override public int m_207114_() { return y; }
        @Override public int m_207113_() { return z; }
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }
}
