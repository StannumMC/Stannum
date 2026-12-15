package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.stannummc.stannum.compat.oculus.OculusCompat;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import io.github.stannummc.stannum.mixin.vanilla.VertexMultiConsumerDoubleAccess;
import io.github.stannummc.stannum.natives.NativeEntityArena;
import io.github.stannummc.stannum.resources.PackedCitadelGeometry;
import io.github.stannummc.stannum.resources.ShaderEntityQuadWriter;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-copy off-heap {@link NativeEntityArena} and direct-{@link BufferBuilder} bridge for
 * LLibrary / Mowzie's Mobs {@code AdvancedModelRenderer} and {@code AdvancedModelRenderer$ModelBox}.
 *
 * <p>Only activates on direct {@link BufferBuilder} (or unwrapped {@code SodiumBufferBuilder})
 * targets using either 56-byte {@code IrisVertexFormats.ENTITY} (plus optional 20-byte glint)
 * or 36-byte {@code DefaultVertexFormat.NEW_ENTITY}. Any wrapped, custom, or non-standard
 * consumer seamlessly returns {@code false} to run the original LLibrary render path.
 */
public final class PackedLlibraryGeometry {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.llibraryFastBoxes", "true"));
    public static final boolean NATIVE_ARENA_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.llibraryNativeArena", "true"));
    private static final int LEGACY_MIN_ARENA_VERTICES = Integer.getInteger(
            "stannum.llibraryNativeArenaMinVertices", -1);
    private static final int MIN_ARENA_SHADER_VERTICES = Integer.getInteger(
            "stannum.llibraryNativeArenaMinShaderVertices",
            LEGACY_MIN_ARENA_VERTICES >= 0 ? LEGACY_MIN_ARENA_VERTICES : 24);
    private static final int MIN_ARENA_VANILLA_VERTICES = Integer.getInteger(
            "stannum.llibraryNativeArenaMinVanillaVertices",
            LEGACY_MIN_ARENA_VERTICES >= 0 ? LEGACY_MIN_ARENA_VERTICES : 48);
    private static final int MAX_ARENA_CACHE_ENTRIES = 16_384;

    private static final boolean ACCELERATED_RENDERING_LOADED = isModLoaded("acceleratedrendering");
    private static final boolean OPTIFINE_INSTALLED = isClassPresent("net.optifine.Config");

    private static final int CORNERS = 8;
    private static final int POSITION_COMPONENTS = 3;
    private static final int CORNER_FLOATS = CORNERS * POSITION_COMPONENTS;
    private static final int FACES = 6;
    private static final int FACE_FLOATS = 12;
    public static final int TOTAL_FLOATS = PackedCitadelGeometry.TOTAL_FLOATS;
    private static final int VERTICES_PER_CUBE = FACES * 4;
    private static final int MAX_BATCH_CUBES = 10;
    private static final float INV_16 = 1.0F / 16.0F;
    private static final boolean WARMUP_PROFILES = Boolean.parseBoolean(
            System.getProperty("stannum.warmupProfiles", "true"));

    private static final CornerScratch DIRECT_SCRATCH = new CornerScratch();
    private static final ThreadLocal<CornerScratch> WORKER_SCRATCH = ThreadLocal.withInitial(CornerScratch::new);
    private static volatile boolean circuitTripped;
    private static final float[] WARM_MISS_SENTINEL = new float[0];
    private static volatile boolean profilesWarmed = !WARMUP_PROFILES;
    private static volatile int warmSink;

    // Persistent off-heap NativeEntityArena handle cache (weak identity keys, zero reverse strong refs).
    private static final ReferenceQueue<Object> ARENA_REF_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, ArenaChunkEntry> PART_ARENA_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ConcurrentHashMap<WeakIdentityKey, NativeEntityArena.GeometryHandle> SINGLE_ARENA_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ThreadLocal<ProbeKey> PROBE_KEY = ThreadLocal.withInitial(ProbeKey::new);

    private PackedLlibraryGeometry() {}

    public interface Holder {
        float[] stannum$packedGeometry();

        boolean stannum$isStandardModelBox();
    }

    private static boolean isModLoaded(String modId) {
        try {
            ModList list = ModList.get();
            return list != null && list.isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className, false, PackedLlibraryGeometry.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    /** Packs an {@code AdvancedModelRenderer$ModelBox} into the 96-float shared-corner cube layout. */
    public static float[] packBox(int texOffX, int texOffY,
                                  float x, float y, float z,
                                  float width, float height, float depth,
                                  float deltaX, float deltaY, float deltaZ,
                                  boolean mirror, float texWidth, float texHeight) {
        if (!ENABLED) {
            return null;
        }
        return PackedCitadelGeometry.pack(
                texOffX, texOffY, x, y, z, width, height, depth,
                deltaX, deltaY, deltaZ, mirror, texWidth, texHeight);
    }

    /** Zero-allocation, deopt-hardened replacement for {@code BasicModelRenderer.translateRotate(PoseStack)}. */
    public static void translateRotateFast(PoseStack poseStack,
                                           float rotPtX, float rotPtY, float rotPtZ,
                                           float rotAngleX, float rotAngleY, float rotAngleZ) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        translateRotateCore(poseStack, rotPtX, rotPtY, rotPtZ, rotAngleX, rotAngleY, rotAngleZ);
    }

    private static void translateRotateCore(PoseStack poseStack,
                                            float rotPtX, float rotPtY, float rotPtZ,
                                            float rotAngleX, float rotAngleY, float rotAngleZ) {
        PoseStack.Pose pose = poseStack.m_85850_();
        pose.m_252922_().translate(rotPtX * INV_16, rotPtY * INV_16, rotPtZ * INV_16);
        if (((Float.floatToRawIntBits(rotAngleX)
                | Float.floatToRawIntBits(rotAngleY)
                | Float.floatToRawIntBits(rotAngleZ)) & 0x7FFF_FFFF) != 0) {
            Quaternionf q = PackedCitadelGeometry.scratchQuaternion().rotationZYX(rotAngleZ, rotAngleY, rotAngleX);
            pose.m_252922_().rotate(q);
            pose.m_252943_().rotate(q);
        }
    }

    /**
     * Renders a full {@code AdvancedModelRenderer.cubeList} batch directly into {@link BufferBuilder}
     * using {@link NativeEntityArena} (or direct off-heap Java fallback).
     *
     * @return {@code true} if all cubes were emitted; {@code false} to fall back to original LLibrary render.
     */
    public static boolean renderCubes(ObjectList<?> cubes,
                                      Matrix4f positionMatrix, Matrix3f normalMatrix,
                                      VertexConsumer consumer,
                                      int light, int overlay,
                                      float red, float green, float blue, float alpha) {
        if (!ENABLED || circuitTripped || cubes == null || consumer == null
                || positionMatrix == null || normalMatrix == null
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED) {
            return false;
        }
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            return true;
        }
        for (int i = 0; i < cubeCount; i++) {
            Object box = cubes.get(i);
            if (!(box instanceof Holder holder)
                    || !holder.stannum$isStandardModelBox()) {
                return false;
            }
            float[] geom = holder.stannum$packedGeometry();
            if (geom == null || geom.length != TOTAL_FLOATS) {
                return false;
            }
        }

        try {
            boolean shadersActive = OculusCompat.isShaderPackInUse();
            if (consumer instanceof VertexMultiConsumerDoubleAccess pair) {
                VertexConsumer first = pair.stannum$first();
                VertexConsumer second = pair.stannum$second();
                if (first == null || second == null) {
                    return false;
                }
                if (shadersActive) {
                    ShaderEntityBufferAccess firstPosTex = positionTexDirectTarget(first);
                    ShaderEntityBufferAccess secondShader = shaderDirectTarget(second);
                    if (firstPosTex != null && secondShader != null && firstPosTex != secondShader) {
                        VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                        long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                        if (renderIds >= 0L) {
                            return renderDualShaderCubes(cubes, cubeCount, positionMatrix, normalMatrix,
                                    first, firstPosTex, second, secondShader, entityFormat,
                                    (int) renderIds, (short) (renderIds >>> 32),
                                    light, overlay, red, green, blue, alpha);
                        }
                    }
                } else {
                    ShaderEntityBufferAccess firstPosTex = positionTexDirectTarget(first);
                    TacZModelBuffer secondModel = directModelTarget(second);
                    if (firstPosTex != null && secondModel != null && (Object) firstPosTex != (Object) secondModel) {
                        return renderDualVanillaCubes(cubes, cubeCount, positionMatrix, normalMatrix,
                                first, firstPosTex, second, secondModel, light, overlay, red, green, blue, alpha);
                    }
                }
                return false;
            }

            if (shadersActive) {
                ShaderEntityBufferAccess shaderTarget = shaderDirectTarget(consumer);
                if (shaderTarget != null) {
                    VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                    long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                    if (renderIds >= 0L) {
                        return renderShaderCubes(cubes, cubeCount, positionMatrix, normalMatrix,
                                consumer, shaderTarget, entityFormat,
                                (int) renderIds, (short) (renderIds >>> 32),
                                light, overlay, red, green, blue, alpha);
                    }
                }
                return false;
            }

            TacZModelBuffer directTarget = directModelTarget(consumer);
            if (directTarget != null) {
                return renderVanillaCubes(cubes, cubeCount, positionMatrix, normalMatrix,
                        consumer, directTarget, light, overlay, red, green, blue, alpha);
            }
            return false;
        } catch (Throwable failure) {
            trip("PackedLlibraryGeometry.renderCubes", failure);
            return false;
        }
    }

    /**
     * Direct single-box fast path invoked from {@code AdvancedModelRenderer$ModelBox.render}
     * when a box is rendered standalone outside {@code doRender}.
     */
    public static boolean renderSingleBox(float[] geometry,
                                          Matrix4f positionMatrix, Matrix3f normalMatrix,
                                          VertexConsumer consumer,
                                          int light, int overlay,
                                          float red, float green, float blue, float alpha) {
        if (!ENABLED || circuitTripped || geometry == null || geometry.length != TOTAL_FLOATS
                || consumer == null || positionMatrix == null || normalMatrix == null
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED) {
            return false;
        }
        try {
            boolean shadersActive = OculusCompat.isShaderPackInUse();
            if (consumer instanceof VertexMultiConsumerDoubleAccess pair) {
                VertexConsumer first = pair.stannum$first();
                VertexConsumer second = pair.stannum$second();
                if (first == null || second == null) {
                    return false;
                }
                if (shadersActive) {
                    ShaderEntityBufferAccess firstPosTex = positionTexDirectTarget(first);
                    ShaderEntityBufferAccess secondShader = shaderDirectTarget(second);
                    if (firstPosTex != null && secondShader != null && firstPosTex != secondShader) {
                        VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                        long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                        if (renderIds >= 0L) {
                            return renderSingleDualShader(geometry, positionMatrix, firstPosTex, secondShader,
                                    entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                                    light, overlay, red, green, blue, alpha);
                        }
                    }
                }
                return false;
            }
            if (shadersActive) {
                ShaderEntityBufferAccess shaderTarget = shaderDirectTarget(consumer);
                if (shaderTarget != null) {
                    VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                    long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                    if (renderIds >= 0L) {
                        return renderSingleShader(geometry, positionMatrix, shaderTarget, entityFormat,
                                (int) renderIds, (short) (renderIds >>> 32),
                                light, overlay, red, green, blue, alpha);
                    }
                }
                return false;
            }
            TacZModelBuffer directTarget = directModelTarget(consumer);
            if (directTarget != null) {
                return renderSingleVanilla(geometry, positionMatrix, normalMatrix, directTarget,
                        light, overlay, red, green, blue, alpha);
            }
            return false;
        } catch (Throwable failure) {
            trip("PackedLlibraryGeometry.renderSingleBox", failure);
            return false;
        }
    }

    static boolean renderShaderCubes(ObjectList<?> cubes, int cubeCount,
                                     Matrix4f positionMatrix, Matrix3f normalMatrix,
                                     VertexConsumer consumer, ShaderEntityBufferAccess target, VertexFormat entityFormat,
                                     int entityAndBlockEntity, short itemId,
                                     int light, int overlay,
                                     float red, float green, float blue, float alpha) {
        int color = ColorABGR.pack(red, green, blue, alpha);
        int index = 0;
        CornerScratch scratch = null;
        try {
            while (index < cubeCount) {
                int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                int batchVertices = batchCubes * VERTICES_PER_CUBE;
                long destination;
                try {
                    destination = target.stannum$reserveQuads(
                            entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                } catch (Throwable failure) {
                    OculusCompat.tripShaderEntityDirect("PackedLlibraryGeometry.renderShaderCubes", failure);
                    destination = 0;
                }
                if (destination == 0) {
                    if (index == 0) {
                        return false;
                    }
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    emitRemainingConsumer(cubes, index, cubeCount, scratch, positionMatrix, normalMatrix,
                            consumer, light, overlay, red, green, blue, alpha);
                    return true;
                }
                if (!tryWriteArenaShader56(cubes, index, batchCubes, batchVertices, positionMatrix,
                        destination, color, overlay, light, entityAndBlockEntity, itemId)) {
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    for (int b = 0; b < batchCubes; b++) {
                        float[] geometry = ((Holder) cubes.get(index + b)).stannum$packedGeometry();
                        transformCorners(geometry, scratch, positionMatrix);
                        destination = ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed,
                                destination, color, overlay, light, entityAndBlockEntity, itemId);
                    }
                }
                target.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                index += batchCubes;
            }
            return true;
        } finally {
            if (scratch != null) {
                scratch.inUse = false;
            }
        }
    }

    static boolean renderDualShaderCubes(ObjectList<?> cubes, int cubeCount,
                                         Matrix4f positionMatrix, Matrix3f normalMatrix,
                                         VertexConsumer first, ShaderEntityBufferAccess firstPosTex,
                                         VertexConsumer second, ShaderEntityBufferAccess secondTarget,
                                         VertexFormat entityFormat, int entityAndBlockEntity, short itemId,
                                         int light, int overlay,
                                         float red, float green, float blue, float alpha) {
        int color = ColorABGR.pack(red, green, blue, alpha);
        int index = 0;
        CornerScratch scratch = null;
        try {
            while (index < cubeCount) {
                int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                int batchVertices = batchCubes * VERTICES_PER_CUBE;
                long firstDest;
                long secondDest;
                try {
                    firstDest = firstPosTex.stannum$reserveQuads(
                            DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                    secondDest = firstDest == 0 ? 0 : secondTarget.stannum$reserveQuads(
                            entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                } catch (Throwable failure) {
                    OculusCompat.tripShaderEntityDirect("PackedLlibraryGeometry.renderDualShaderCubes", failure);
                    firstDest = 0;
                    secondDest = 0;
                }
                if (firstDest == 0 || secondDest == 0) {
                    if (index == 0) {
                        return false;
                    }
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    emitRemainingDualConsumer(cubes, index, cubeCount, scratch, positionMatrix, normalMatrix,
                            first, second, light, overlay, red, green, blue, alpha);
                    return true;
                }
                if (!tryWriteArenaShader56Foil(cubes, index, batchCubes, batchVertices, positionMatrix,
                        secondDest, firstDest, color, overlay, light, entityAndBlockEntity, itemId)) {
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    for (int b = 0; b < batchCubes; b++) {
                        float[] geometry = ((Holder) cubes.get(index + b)).stannum$packedGeometry();
                        transformCorners(geometry, scratch, positionMatrix);
                        firstDest = ShaderEntityQuadWriter.writeCitadelPositionTexCube(
                                geometry, scratch.transformed, firstDest);
                        secondDest = ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed,
                                secondDest, color, overlay, light, entityAndBlockEntity, itemId);
                    }
                }
                firstPosTex.stannum$commitQuads(ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                secondTarget.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                index += batchCubes;
            }
            return true;
        } finally {
            if (scratch != null) {
                scratch.inUse = false;
            }
        }
    }

    static boolean renderVanillaCubes(ObjectList<?> cubes, int cubeCount,
                                      Matrix4f positionMatrix, Matrix3f normalMatrix,
                                      VertexConsumer consumer, TacZModelBuffer target, int light, int overlay,
                                      float red, float green, float blue, float alpha) {
        int color = ColorABGR.pack(red, green, blue, alpha);
        int index = 0;
        CornerScratch scratch = null;
        boolean normalsPrepared = false;
        try {
            while (index < cubeCount) {
                int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                int batchVertices = batchCubes * VERTICES_PER_CUBE;
                long destination = target.stannum$reserveModelVertices(batchVertices);
                if (destination == 0) {
                    if (index == 0) {
                        return false;
                    }
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    emitRemainingConsumer(cubes, index, cubeCount, scratch, positionMatrix, normalMatrix,
                            consumer, light, overlay, red, green, blue, alpha);
                    return true;
                }
                if (!tryWriteArenaVanilla36(cubes, index, batchCubes, batchVertices, positionMatrix, normalMatrix,
                        destination, color, overlay, light)) {
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    if (!normalsPrepared) {
                        scratch.beginNormals(normalMatrix);
                        normalsPrepared = true;
                    }
                    for (int b = 0; b < batchCubes; b++) {
                        float[] geometry = ((Holder) cubes.get(index + b)).stannum$packedGeometry();
                        destination = writeDirectCube(geometry, scratch, positionMatrix, normalMatrix,
                                destination, color, overlay, light);
                    }
                }
                target.stannum$commitModelVertices(batchVertices);
                index += batchCubes;
            }
            return true;
        } finally {
            if (scratch != null) {
                scratch.inUse = false;
            }
        }
    }

    static boolean renderDualVanillaCubes(ObjectList<?> cubes, int cubeCount,
                                          Matrix4f positionMatrix, Matrix3f normalMatrix,
                                          VertexConsumer first, ShaderEntityBufferAccess firstPosTex,
                                          VertexConsumer second, TacZModelBuffer secondTarget,
                                          int light, int overlay,
                                          float red, float green, float blue, float alpha) {
        int color = ColorABGR.pack(red, green, blue, alpha);
        int index = 0;
        CornerScratch scratch = null;
        boolean normalsPrepared = false;
        try {
            while (index < cubeCount) {
                int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                int batchVertices = batchCubes * VERTICES_PER_CUBE;
                long firstDest = firstPosTex.stannum$reserveQuads(
                        DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                long secondDest = firstDest == 0 ? 0 : secondTarget.stannum$reserveModelVertices(batchVertices);
                if (firstDest == 0 || secondDest == 0) {
                    if (index == 0) {
                        return false;
                    }
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    emitRemainingDualConsumer(cubes, index, cubeCount, scratch, positionMatrix, normalMatrix,
                            first, second, light, overlay, red, green, blue, alpha);
                    return true;
                }
                if (!tryWriteArenaVanilla36Foil(cubes, index, batchCubes, batchVertices, positionMatrix, normalMatrix,
                        secondDest, firstDest, color, overlay, light)) {
                    if (scratch == null) {
                        scratch = acquireScratch();
                    }
                    if (!normalsPrepared) {
                        scratch.beginNormals(normalMatrix);
                        normalsPrepared = true;
                    }
                    for (int b = 0; b < batchCubes; b++) {
                        float[] geometry = ((Holder) cubes.get(index + b)).stannum$packedGeometry();
                        transformCorners(geometry, scratch, positionMatrix);
                        firstDest = ShaderEntityQuadWriter.writeCitadelPositionTexCube(
                                geometry, scratch.transformed, firstDest);
                        secondDest = writeDirectPretransformedCube(geometry, scratch, normalMatrix,
                                secondDest, color, overlay, light);
                    }
                }
                firstPosTex.stannum$commitQuads(ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                secondTarget.stannum$commitModelVertices(batchVertices);
                index += batchCubes;
            }
            return true;
        } finally {
            if (scratch != null) {
                scratch.inUse = false;
            }
        }
    }

    private static void emitRemainingConsumer(ObjectList<?> cubes, int startIndex, int cubeCount,
                                              CornerScratch scratch, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                              VertexConsumer consumer, int light, int overlay,
                                              float red, float green, float blue, float alpha) {
        Vector3f normal = scratch.normal;
        float[] transformed = scratch.transformed;
        for (int i = startIndex; i < cubeCount; i++) {
            float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
            transformCorners(geometry, scratch, positionMatrix);
            for (int face = CORNER_FLOATS; face < TOTAL_FLOATS; face += FACE_FLOATS) {
                normal.set(geometry[face], geometry[face + 1], geometry[face + 2]).mul(normalMatrix);
                float nx = normal.x();
                float ny = normal.y();
                float nz = normal.z();
                int indices = Float.floatToRawIntBits(geometry[face + 3]);
                int endUv = face + FACE_FLOATS;
                for (int uv = face + 4; uv < endUv; uv += 2) {
                    int corner = (indices & 15) * POSITION_COMPONENTS;
                    consumer.m_5954_(transformed[corner], transformed[corner + 1], transformed[corner + 2],
                            red, green, blue, alpha, geometry[uv], geometry[uv + 1], overlay, light, nx, ny, nz);
                    indices >>>= 4;
                }
            }
        }
    }

    private static void emitRemainingDualConsumer(ObjectList<?> cubes, int startIndex, int cubeCount,
                                                  CornerScratch scratch, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                                  VertexConsumer first, VertexConsumer second, int light, int overlay,
                                                  float red, float green, float blue, float alpha) {
        Vector3f normal = scratch.normal;
        float[] transformed = scratch.transformed;
        for (int i = startIndex; i < cubeCount; i++) {
            float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
            transformCorners(geometry, scratch, positionMatrix);
            for (int face = CORNER_FLOATS; face < TOTAL_FLOATS; face += FACE_FLOATS) {
                normal.set(geometry[face], geometry[face + 1], geometry[face + 2]).mul(normalMatrix);
                float nx = normal.x();
                float ny = normal.y();
                float nz = normal.z();
                int indices = Float.floatToRawIntBits(geometry[face + 3]);
                int endUv = face + FACE_FLOATS;
                for (int uv = face + 4; uv < endUv; uv += 2) {
                    int corner = (indices & 15) * POSITION_COMPONENTS;
                    float x = transformed[corner];
                    float y = transformed[corner + 1];
                    float z = transformed[corner + 2];
                    float u = geometry[uv];
                    float v = geometry[uv + 1];
                    first.m_5483_(x, y, z).m_7421_(u, v).m_5752_();
                    second.m_5954_(x, y, z, red, green, blue, alpha, u, v, overlay, light, nx, ny, nz);
                    indices >>>= 4;
                }
            }
        }
    }

    private static boolean renderSingleShader(float[] geometry, Matrix4f positionMatrix,
                                              ShaderEntityBufferAccess target, VertexFormat entityFormat,
                                              int entityAndBlockEntity, short itemId,
                                              int light, int overlay,
                                              float red, float green, float blue, float alpha) {
        long dest;
        try {
            dest = target.stannum$reserveQuads(
                    entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedLlibraryGeometry.renderSingleShader", failure);
            return false;
        }
        if (dest == 0) {
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        if (!tryWriteSingleArenaShader56(geometry, positionMatrix, dest, color, overlay, light,
                entityAndBlockEntity, itemId)) {
            CornerScratch scratch = acquireScratch();
            try {
                transformCorners(geometry, scratch, positionMatrix);
                ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed, dest,
                        color, overlay, light, entityAndBlockEntity, itemId);
            } finally {
                scratch.inUse = false;
            }
        }
        target.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
        return true;
    }

    private static boolean renderSingleDualShader(float[] geometry, Matrix4f positionMatrix,
                                                  ShaderEntityBufferAccess firstPosTex,
                                                  ShaderEntityBufferAccess secondTarget,
                                                  VertexFormat entityFormat,
                                                  int entityAndBlockEntity, short itemId,
                                                  int light, int overlay,
                                                  float red, float green, float blue, float alpha) {
        long firstDest;
        long secondDest;
        try {
            firstDest = firstPosTex.stannum$reserveQuads(
                    DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, VERTICES_PER_CUBE);
            if (firstDest == 0) {
                return false;
            }
            secondDest = secondTarget.stannum$reserveQuads(
                    entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
            if (secondDest == 0) {
                return false;
            }
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedLlibraryGeometry.renderSingleDualShader", failure);
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        if (!tryWriteSingleArenaShader56Foil(geometry, positionMatrix, secondDest, firstDest,
                color, overlay, light, entityAndBlockEntity, itemId)) {
            CornerScratch scratch = acquireScratch();
            try {
                transformCorners(geometry, scratch, positionMatrix);
                ShaderEntityQuadWriter.writeCitadelPositionTexCube(geometry, scratch.transformed, firstDest);
                ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed, secondDest,
                        color, overlay, light, entityAndBlockEntity, itemId);
            } finally {
                scratch.inUse = false;
            }
        }
        firstPosTex.stannum$commitQuads(ShaderEntityQuadWriter.POSITION_TEX_STRIDE, VERTICES_PER_CUBE);
        secondTarget.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
        return true;
    }

    private static boolean renderSingleVanilla(float[] geometry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                               TacZModelBuffer target, int light, int overlay,
                                               float red, float green, float blue, float alpha) {
        long dest = target.stannum$reserveModelVertices(VERTICES_PER_CUBE);
        if (dest == 0) {
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        if (!tryWriteSingleArenaVanilla36(geometry, positionMatrix, normalMatrix, dest, color, overlay, light)) {
            CornerScratch scratch = acquireScratch();
            try {
                scratch.beginNormals(normalMatrix);
                writeDirectCube(geometry, scratch, positionMatrix, normalMatrix, dest, color, overlay, light);
            } finally {
                scratch.inUse = false;
            }
        }
        target.stannum$commitModelVertices(VERTICES_PER_CUBE);
        return true;
    }

    private static ShaderEntityBufferAccess shaderDirectTarget(VertexConsumer consumer) {
        if (!RenderSystem.isOnRenderThread()) {
            return null;
        }
        return OculusCompat.resolveShaderEntityBuffer(consumer);
    }

    private static ShaderEntityBufferAccess positionTexDirectTarget(VertexConsumer consumer) {
        if (!RenderSystem.isOnRenderThread()) {
            return null;
        }
        return OculusCompat.resolvePositionTexBuffer(consumer);
    }

    private static TacZModelBuffer directModelTarget(VertexConsumer consumer) {
        if (!RenderSystem.isOnRenderThread()) {
            return null;
        }
        BufferBuilder buffer = OculusCompat.unwrapCleanBufferBuilder(consumer);
        if (buffer == null || OculusCompat.isExtendedBufferBuilder(buffer)) {
            return null;
        }
        return buffer instanceof TacZModelBuffer target ? target : null;
    }

    private static void transformCorners(float[] geometry, CornerScratch scratch, Matrix4f positionMatrix) {
        float[] transformed = scratch.transformed;
        Vector4f pos = scratch.position;
        for (int c = 0; c < CORNER_FLOATS; c += POSITION_COMPONENTS) {
            pos.set(geometry[c], geometry[c + 1], geometry[c + 2], 1.0F).mul(positionMatrix);
            transformed[c] = pos.x();
            transformed[c + 1] = pos.y();
            transformed[c + 2] = pos.z();
        }
    }

    private static long writeDirectCube(float[] geometry, CornerScratch scratch,
                                        Matrix4f positionMatrix, Matrix3f normalMatrix,
                                        long destination, int color, int overlay, int light) {
        transformCorners(geometry, scratch, positionMatrix);
        return writeDirectPretransformedCube(geometry, scratch, normalMatrix, destination, color, overlay, light);
    }

    private static long writeDirectPretransformedCube(float[] geometry, CornerScratch scratch,
                                                      Matrix3f normalMatrix, long destination,
                                                      int color, int overlay, int light) {
        float[] transformed = scratch.transformed;
        for (int face = CORNER_FLOATS; face < TOTAL_FLOATS; face += FACE_FLOATS) {
            int indices = Float.floatToRawIntBits(geometry[face + 3]);
            int normalAxis = indices >>> 16;
            int packedNormal = scratch.packNormal(geometry, face, normalMatrix, normalAxis);
            int endUv = face + FACE_FLOATS;
            for (int uv = face + 4; uv < endUv; uv += 2) {
                int corner = (indices & 15) * POSITION_COMPONENTS;
                ModelVertex.write(destination, transformed[corner], transformed[corner + 1],
                        transformed[corner + 2], color, geometry[uv], geometry[uv + 1],
                        overlay, light, packedNormal);
                destination += ModelVertex.STRIDE;
                indices >>>= 4;
            }
        }
        return destination;
    }

    private static boolean tryWriteArenaShader56(ObjectList<?> cubes, int startIndex, int count, int vertices,
                                                 Matrix4f positionMatrix, long destination,
                                                 int color, int overlay, int light,
                                                 int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveChunkHandle(cubes, startIndex, count, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56(handle, positionMatrix, destination,
                vertices * ShaderEntityQuadWriter.ENTITY_STRIDE, color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteArenaShader56Foil(ObjectList<?> cubes, int startIndex, int count, int vertices,
                                                     Matrix4f positionMatrix, long entityDest, long foilDest,
                                                     int color, int overlay, int light,
                                                     int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveChunkHandle(cubes, startIndex, count, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56Foil(handle, positionMatrix, entityDest,
                vertices * ShaderEntityQuadWriter.ENTITY_STRIDE, foilDest,
                vertices * ShaderEntityQuadWriter.POSITION_TEX_STRIDE,
                color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteArenaVanilla36(ObjectList<?> cubes, int startIndex, int count, int vertices,
                                                  Matrix4f positionMatrix, Matrix3f normalMatrix, long destination,
                                                  int color, int overlay, int light) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_VANILLA_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveChunkHandle(cubes, startIndex, count, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeVanilla36(handle, positionMatrix, normalMatrix, destination,
                vertices * ModelVertex.STRIDE, color, overlay, light);
    }

    private static boolean tryWriteArenaVanilla36Foil(ObjectList<?> cubes, int startIndex, int count, int vertices,
                                                      Matrix4f positionMatrix, Matrix3f normalMatrix,
                                                      long entityDest, long foilDest,
                                                      int color, int overlay, int light) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_VANILLA_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveChunkHandle(cubes, startIndex, count, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeVanilla36Foil(handle, positionMatrix, normalMatrix, entityDest,
                vertices * ModelVertex.STRIDE, foilDest, vertices * ShaderEntityQuadWriter.POSITION_TEX_STRIDE,
                color, overlay, light);
    }

    private static boolean tryWriteSingleArenaShader56(float[] geometry, Matrix4f positionMatrix, long destination,
                                                       int color, int overlay, int light,
                                                       int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || VERTICES_PER_CUBE < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveSingleHandle(geometry);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56(handle, positionMatrix, destination,
                VERTICES_PER_CUBE * ShaderEntityQuadWriter.ENTITY_STRIDE, color, overlay, light,
                entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteSingleArenaShader56Foil(float[] geometry, Matrix4f positionMatrix,
                                                           long entityDest, long foilDest,
                                                           int color, int overlay, int light,
                                                           int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || VERTICES_PER_CUBE < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveSingleHandle(geometry);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56Foil(handle, positionMatrix, entityDest,
                VERTICES_PER_CUBE * ShaderEntityQuadWriter.ENTITY_STRIDE, foilDest,
                VERTICES_PER_CUBE * ShaderEntityQuadWriter.POSITION_TEX_STRIDE,
                color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteSingleArenaVanilla36(float[] geometry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                                        long destination, int color, int overlay, int light) {
        if (!NATIVE_ARENA_ENABLED || VERTICES_PER_CUBE < MIN_ARENA_VANILLA_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveSingleHandle(geometry);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeVanilla36(handle, positionMatrix, normalMatrix, destination,
                VERTICES_PER_CUBE * ModelVertex.STRIDE, color, overlay, light);
    }

    private static NativeEntityArena.GeometryHandle resolveSingleHandle(float[] geometry) {
        if (geometry == null) {
            return null;
        }
        NativeEntityArena.GeometryHandle cached = lookup(SINGLE_ARENA_CACHE, geometry);
        if (cached != null && cached.isValid() && cached.vertexCount() == VERTICES_PER_CUBE) {
            return cached;
        }
        return uploadSingleHandleCold(geometry);
    }

    private static NativeEntityArena.GeometryHandle uploadSingleHandleCold(float[] geometry) {
        if (geometry.length != TOTAL_FLOATS) {
            return null;
        }
        drainArenaQueue();
        if (SINGLE_ARENA_CACHE.size() >= MAX_ARENA_CACHE_ENTRIES) {
            return null;
        }
        NativeEntityArena.GeometryHandle uploaded = NativeEntityArena.uploadCitadelPart(new float[][]{geometry});
        if (uploaded == null || !uploaded.isValid() || uploaded.vertexCount() != VERTICES_PER_CUBE) {
            if (uploaded != null) {
                uploaded.close();
            }
            return null;
        }
        NativeEntityArena.GeometryHandle existing =
                SINGLE_ARENA_CACHE.putIfAbsent(new WeakIdentityKey(geometry, ARENA_REF_QUEUE), uploaded);
        if (existing != null && existing.isValid() && existing.vertexCount() == VERTICES_PER_CUBE) {
            uploaded.close();
            return existing;
        }
        return uploaded;
    }

    private static NativeEntityArena.GeometryHandle resolveChunkHandle(ObjectList<?> cubes, int startIndex, int count,
                                                                       int expectedVertices) {
        if (count <= 0) {
            return null;
        }
        if (count == 1) {
            return resolveSingleHandle(((Holder) cubes.get(startIndex)).stannum$packedGeometry());
        }
        Object cacheKey = (startIndex == 0 && count == cubes.size()) ? cubes : cubes.get(startIndex);
        ArenaChunkEntry entry = lookup(PART_ARENA_CACHE, cacheKey);
        if (entry != null && entry.matches(cubes, startIndex, count, expectedVertices)) {
            return entry.handle;
        }
        return uploadChunkHandleCold(cubes, startIndex, count, expectedVertices, cacheKey);
    }

    private static NativeEntityArena.GeometryHandle uploadChunkHandleCold(ObjectList<?> cubes, int startIndex, int count,
                                                                          int expectedVertices, Object cacheKey) {
        float[] firstGeom = ((Holder) cubes.get(startIndex)).stannum$packedGeometry();
        if (firstGeom == null || firstGeom.length != TOTAL_FLOATS) {
            return null;
        }
        drainArenaQueue();
        if (PART_ARENA_CACHE.size() >= MAX_ARENA_CACHE_ENTRIES) {
            return null;
        }
        float[][] packed = new float[count][];
        packed[0] = firstGeom;
        for (int i = 1; i < count; i++) {
            float[] geom = ((Holder) cubes.get(startIndex + i)).stannum$packedGeometry();
            if (geom == null || geom.length != TOTAL_FLOATS) {
                return null;
            }
            packed[i] = geom;
        }
        NativeEntityArena.GeometryHandle uploaded = NativeEntityArena.uploadCitadelPart(packed);
        if (uploaded == null || !uploaded.isValid() || uploaded.vertexCount() != expectedVertices) {
            if (uploaded != null) {
                uploaded.close();
            }
            return null;
        }
        ArenaChunkEntry fresh = new ArenaChunkEntry(uploaded, cubes, startIndex, count, expectedVertices);
        PART_ARENA_CACHE.put(new WeakIdentityKey(cacheKey, ARENA_REF_QUEUE), fresh);
        return uploaded;
    }

    private static void warmProfilesOnce() {
        if (profilesWarmed) {
            return;
        }
        synchronized (PackedLlibraryGeometry.class) {
            if (profilesWarmed) {
                return;
            }
            PoseStack scratchPose = new PoseStack();
            Holder hA = new Holder() {
                @Override public float[] stannum$packedGeometry() { return WARM_MISS_SENTINEL; }
                @Override public boolean stannum$isStandardModelBox() { return true; }
            };
            Holder hB = new Holder() {
                @Override public float[] stannum$packedGeometry() { return WARM_MISS_SENTINEL; }
                @Override public boolean stannum$isStandardModelBox() { return true; }
            };
            Holder hC = new Holder() {
                @Override public float[] stannum$packedGeometry() { return WARM_MISS_SENTINEL; }
                @Override public boolean stannum$isStandardModelBox() { return true; }
            };
            ObjectArrayList<Holder> warmList = new ObjectArrayList<>(3);
            warmList.add(hA);
            warmList.add(hB);
            warmList.add(hC);
            int sink = 0;
            for (int i = 0; i < 3000; i++) {
                scratchPose.m_85850_().m_252922_().identity();
                scratchPose.m_85850_().m_252943_().identity();
                int mode = i & 3;
                if (mode == 0) {
                    translateRotateCore(scratchPose, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
                } else {
                    translateRotateCore(scratchPose, 1.0F, -2.0F, 3.0F, 0.1F * mode, -0.2F, 0.3F);
                }
                sink ^= Float.floatToRawIntBits(scratchPose.m_85850_().m_252922_().m00());
                if (resolveSingleHandle(mode == 0 ? null : WARM_MISS_SENTINEL) != null) {
                    sink++;
                }
                int start = i % 3;
                int count = mode == 0 ? 1 : (mode == 2 && start == 0 ? 2 : 3 - start);
                if (resolveChunkHandle(warmList, start, count, count * VERTICES_PER_CUBE) != null) {
                    sink++;
                }
            }
            warmSink = sink;
            profilesWarmed = true;
        }
    }

    private static <V> V lookup(ConcurrentHashMap<WeakIdentityKey, V> map, Object key) {
        ProbeKey probe = PROBE_KEY.get();
        probe.target = key;
        probe.hash = System.identityHashCode(key);
        try {
            return map.get(probe);
        } finally {
            probe.target = null;
        }
    }

    private static void drainArenaQueue() {
        WeakIdentityKey stale;
        while ((stale = (WeakIdentityKey) ARENA_REF_QUEUE.poll()) != null) {
            PART_ARENA_CACHE.remove(stale);
            SINGLE_ARENA_CACHE.remove(stale);
        }
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("llibraryFastBoxes", site, failure);
        }
    }

    public static void clearNativeArenaCache() {
        PART_ARENA_CACHE.clear();
        SINGLE_ARENA_CACHE.clear();
        drainArenaQueue();
    }

    private static CornerScratch acquireScratch() {
        CornerScratch scratch = RenderSystem.isOnRenderThread() ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        return scratch;
    }

    private static final class CornerScratch {
        final float[] transformed = new float[CORNER_FLOATS];
        final Vector4f position = new Vector4f();
        final Vector3f normal = new Vector3f();
        final Matrix3f lastNormalMatrix = new Matrix3f();
        final int[] packedNormals = new int[FACES + 1];
        int normalsValid;
        boolean inUse;

        void beginNormals(Matrix3f matrix) {
            if (Float.floatToRawIntBits(lastNormalMatrix.m00()) != Float.floatToRawIntBits(matrix.m00())
                    || Float.floatToRawIntBits(lastNormalMatrix.m11()) != Float.floatToRawIntBits(matrix.m11())
                    || Float.floatToRawIntBits(lastNormalMatrix.m22()) != Float.floatToRawIntBits(matrix.m22())
                    || Float.floatToRawIntBits(lastNormalMatrix.m01()) != Float.floatToRawIntBits(matrix.m01())
                    || Float.floatToRawIntBits(lastNormalMatrix.m02()) != Float.floatToRawIntBits(matrix.m02())
                    || Float.floatToRawIntBits(lastNormalMatrix.m10()) != Float.floatToRawIntBits(matrix.m10())
                    || Float.floatToRawIntBits(lastNormalMatrix.m12()) != Float.floatToRawIntBits(matrix.m12())
                    || Float.floatToRawIntBits(lastNormalMatrix.m20()) != Float.floatToRawIntBits(matrix.m20())
                    || Float.floatToRawIntBits(lastNormalMatrix.m21()) != Float.floatToRawIntBits(matrix.m21())) {
                lastNormalMatrix.set(matrix);
                normalsValid = 0;
            }
        }

        int packNormal(float[] geometry, int face, Matrix3f matrix, int axis) {
            int mask = 1 << axis;
            if ((normalsValid & mask) != 0) {
                return packedNormals[axis];
            }
            int packed = NormI8.pack(normal.set(geometry[face], geometry[face + 1], geometry[face + 2]).mul(matrix));
            if (axis != 0) {
                packedNormals[axis] = packed;
                normalsValid |= mask;
            }
            return packed;
        }
    }

    private static final class ArenaChunkEntry {
        final NativeEntityArena.GeometryHandle handle;
        final int startIndex;
        final int count;
        final int vertices;
        final WeakReference<Object>[] expectedBoxes;

        @SuppressWarnings("unchecked")
        ArenaChunkEntry(NativeEntityArena.GeometryHandle handle, ObjectList<?> cubes,
                        int startIndex, int count, int vertices) {
            this.handle = handle;
            this.startIndex = startIndex;
            this.count = count;
            this.vertices = vertices;
            this.expectedBoxes = (WeakReference<Object>[]) new WeakReference<?>[count];
            for (int i = 0; i < count; i++) {
                this.expectedBoxes[i] = new WeakReference<>(cubes.get(startIndex + i));
            }
        }

        boolean matches(ObjectList<?> cubes, int reqStart, int reqCount, int reqVertices) {
            if (!handle.isValid() || reqStart != startIndex || reqCount != count || reqVertices != vertices) {
                return false;
            }
            for (int i = 0; i < count; i++) {
                Object expected = expectedBoxes[i].get();
                if (expected == null || cubes.get(reqStart + i) != expected) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final class WeakIdentityKey extends WeakReference<Object> {
        final int hash;

        WeakIdentityKey(Object referent, ReferenceQueue<Object> queue) {
            super(referent, queue);
            this.hash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            Object mine = get();
            if (mine == null) {
                return false;
            }
            if (other instanceof WeakIdentityKey key) {
                return mine == key.get();
            }
            if (other instanceof ProbeKey probe) {
                return mine == probe.target;
            }
            return false;
        }
    }

    private static final class ProbeKey {
        Object target;
        int hash;

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (other instanceof WeakIdentityKey key) {
                return target != null && target == key.get();
            }
            return false;
        }
    }
}
