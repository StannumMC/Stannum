package io.github.stannummc.stannum.resources;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import com.tacz.guns.client.model.bedrock.BedrockVertex;
import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;
import io.github.stannummc.stannum.compat.oculus.OculusCompat;
import io.github.stannummc.stannum.compat.tacz.TacZDirectVertices;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import io.github.stannummc.stannum.mixin.vanilla.VertexMultiConsumerDoubleAccess;
import io.github.stannummc.stannum.natives.NativeEntityArena;
import io.github.stannummc.stannum.natives.NativeTacZEntity;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class PackedTacZGeometry {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.taczPackedGeometry", "true"));
    public static final boolean NATIVE_ARENA_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.taczNativeArena", "true"));
    private static final int MIN_ARENA_SHADER_VERTICES = Integer.getInteger(
            "stannum.taczNativeArenaMinShaderVertices", 24);
    private static final int MIN_ARENA_VANILLA_VERTICES = Integer.getInteger(
            "stannum.taczNativeArenaMinVanillaVertices", 48);
    private static final int MAX_ARENA_CACHE_ENTRIES = 16_384;
    private static final boolean SHARE_CORNERS = Boolean.parseBoolean(
            System.getProperty("stannum.taczSharedCorners", "true"));
    private static final boolean REUSE_DIRECT_NORMALS = Boolean.parseBoolean(
            System.getProperty("stannum.taczDirectNormals", "true"));
    private static final boolean WARMUP_PROFILES = Boolean.parseBoolean(
            System.getProperty("stannum.warmupProfiles", "true"));
    private static final int POSITION_COMPONENTS = 3;
    private static final int NORMAL_COMPONENTS = 3;
    private static final int VERTEX_COMPONENTS = 5;
    private static final int VERTICES_PER_FACE = 4;
    private static final int FACE_COMPONENTS = NORMAL_COMPONENTS + VERTEX_COMPONENTS * VERTICES_PER_FACE;
    private static final int CUBE_FACES = 6;
    private static final int VERTICES_PER_CUBE = CUBE_FACES * VERTICES_PER_FACE;
    private static final int MAX_BATCH_VERTICES = 256;
    private static final int MAX_BATCH_CUBES = MAX_BATCH_VERTICES / VERTICES_PER_CUBE;
    private static final int NORMAL_INDEX_SHIFT = VERTICES_PER_FACE * 4;
    // Per-face UV models can use the origin for their missing faces or leave culled faces null.
    private static final int MAX_CORNERS = 9;
    private static final int SHARED_FACE_COMPONENTS = NORMAL_COMPONENTS + 1 + 2 * VERTICES_PER_FACE;
    private static final int CORNER_DATA_START = 1 + CUBE_FACES * SHARED_FACE_COMPONENTS;
    private static final int SHARED_HEADER_AND_CORNERS = 1 + MAX_CORNERS * POSITION_COMPONENTS;
    private static final int MIN_SHARED_COMPONENTS = SHARED_HEADER_AND_CORNERS + SHARED_FACE_COMPONENTS;
    static final int SHARED_CUBE_COMPONENTS = CORNER_DATA_START + MAX_CORNERS * POSITION_COMPONENTS;
    static final float[] EMPTY_GEOMETRY = new float[0];
    private static final ThreadLocal<CornerScratch> CORNER_SCRATCH = ThreadLocal.withInitial(CornerScratch::new);
    private static final CornerScratch DIRECT_SCRATCH = new CornerScratch();
    private static volatile boolean profilesWarmed = !WARMUP_PROFILES;
    private static volatile int warmSink;

    public interface Holder {
        float[] stannum$packedGeometry();
    }

    public interface SurfaceCompile {
        boolean stannum$requiresSurfaceCompile();
    }

    private PackedTacZGeometry() {}

    public static float[] pack(BedrockPolygon[] polygons) {
        if (polygons == null) {
            return null;
        }
        int activeFaces = 0;
        for (BedrockPolygon polygon : polygons) {
            if (polygon == null) {
                continue;
            }
            if (polygon.normal == null || polygon.vertices == null || polygon.vertices.length != VERTICES_PER_FACE) {
                return null;
            }
            for (BedrockVertex vertex : polygon.vertices) {
                if (vertex == null || vertex.pos == null) {
                    return null;
                }
            }
            activeFaces++;
        }
        if (activeFaces == 0) {
            return EMPTY_GEOMETRY;
        }
        if (SHARE_CORNERS && polygons.length == CUBE_FACES) {
            float[] shared = packSharedCorners(polygons, activeFaces);
            if (shared != null) {
                return shared;
            }
        }

        float[] geometry = new float[activeFaces * FACE_COMPONENTS];
        int offset = 0;
        for (BedrockPolygon polygon : polygons) {
            if (polygon == null) {
                continue;
            }
            geometry[offset++] = polygon.normal.x();
            geometry[offset++] = polygon.normal.y();
            geometry[offset++] = polygon.normal.z();
            for (BedrockVertex vertex : polygon.vertices) {
                geometry[offset++] = vertex.pos.x() / 16.0f;
                geometry[offset++] = vertex.pos.y() / 16.0f;
                geometry[offset++] = vertex.pos.z() / 16.0f;
                geometry[offset++] = vertex.u;
                geometry[offset++] = vertex.v;
            }
        }
        return geometry;
    }

    private static float[] packSharedCorners(BedrockPolygon[] polygons, int activeFaces) {
        // Each active face keeps its normal, four corner indices + axis normal index, and its own UVs.
        // Lengths for 1..6 active faces are 40, 52, 64, 76, 88, 100 (none divisible by FACE_COMPONENTS = 23).
        int cornerDataStart = 1 + activeFaces * SHARED_FACE_COMPONENTS;
        float[] geometry = new float[cornerDataStart + MAX_CORNERS * POSITION_COMPONENTS];
        Vector3f[] corners = new Vector3f[MAX_CORNERS];
        int cornerCount = 0;
        int offset = 1;
        for (BedrockPolygon polygon : polygons) {
            if (polygon == null) {
                continue;
            }
            geometry[offset++] = polygon.normal.x();
            geometry[offset++] = polygon.normal.y();
            geometry[offset++] = polygon.normal.z();
            int indexOffset = offset++;
            int cornerIndices = 0;
            for (int vertexIndex = 0; vertexIndex < VERTICES_PER_FACE; vertexIndex++) {
                BedrockVertex vertex = polygon.vertices[vertexIndex];
                Vector3f point = vertex.pos;
                int corner = 0;
                // Deduplicate both shared Vector3f references and distinct instances with bit-identical coordinates.
                while (corner < cornerCount && !samePosition(corners[corner], point)) {
                    corner++;
                }
                if (corner == cornerCount) {
                    if (cornerCount == MAX_CORNERS) {
                        return null;
                    }
                    corners[cornerCount++] = point;
                    int position = cornerDataStart + corner * POSITION_COMPONENTS;
                    geometry[position] = point.x() / 16.0f;
                    geometry[position + 1] = point.y() / 16.0f;
                    geometry[position + 2] = point.z() / 16.0f;
                }
                cornerIndices |= corner << (vertexIndex * 4);
                geometry[offset++] = vertex.u;
                geometry[offset++] = vertex.v;
            }
            int normalIndex = axisNormalIndex(polygon.normal);
            geometry[indexOffset] = cornerIndices | (normalIndex << NORMAL_INDEX_SHIFT);
        }
        geometry[0] = cornerCount;
        return geometry;
    }

    static boolean samePosition(Vector3f a, Vector3f b) {
        return a == b || (Float.floatToRawIntBits(a.x()) == Float.floatToRawIntBits(b.x())
                && Float.floatToRawIntBits(a.y()) == Float.floatToRawIntBits(b.y())
                && Float.floatToRawIntBits(a.z()) == Float.floatToRawIntBits(b.z()));
    }

    static boolean isSharedGeometry(float[] geometry) {
        int len = geometry.length;
        return len >= MIN_SHARED_COMPONENTS
                && len <= SHARED_CUBE_COMPONENTS
                && (len - SHARED_HEADER_AND_CORNERS) % SHARED_FACE_COMPONENTS == 0;
    }

    static int sharedVertices(float[] geometry) {
        return (geometry.length - SHARED_HEADER_AND_CORNERS) / 3;
    }

    static int packedVertexCount(float[] geometry) {
        int len = geometry.length;
        if (len == 0) {
            return 0;
        }
        if (isSharedGeometry(geometry)) {
            return sharedVertices(geometry);
        }
        if (len % FACE_COMPONENTS == 0) {
            return (len / FACE_COMPONENTS) * VERTICES_PER_FACE;
        }
        return -1;
    }

    private static int axisNormalIndex(Vector3f normal) {
        float x = normal.x();
        float y = normal.y();
        float z = normal.z();
        if (y == 0 && z == 0) {
            return x == 1 ? 1 : x == -1 ? 2 : 0;
        }
        if (x == 0 && z == 0) {
            return y == 1 ? 3 : y == -1 ? 4 : 0;
        }
        if (x == 0 && y == 0) {
            return z == 1 ? 5 : z == -1 ? 6 : 0;
        }
        return 0;
    }

    static boolean sameNormalMatrix(Matrix3f a, Matrix3f b) {
        return Float.floatToRawIntBits(a.m00) == Float.floatToRawIntBits(b.m00)
                && Float.floatToRawIntBits(a.m11) == Float.floatToRawIntBits(b.m11)
                && Float.floatToRawIntBits(a.m22) == Float.floatToRawIntBits(b.m22)
                && Float.floatToRawIntBits(a.m01) == Float.floatToRawIntBits(b.m01)
                && Float.floatToRawIntBits(a.m02) == Float.floatToRawIntBits(b.m02)
                && Float.floatToRawIntBits(a.m10) == Float.floatToRawIntBits(b.m10)
                && Float.floatToRawIntBits(a.m12) == Float.floatToRawIntBits(b.m12)
                && Float.floatToRawIntBits(a.m20) == Float.floatToRawIntBits(b.m20)
                && Float.floatToRawIntBits(a.m21) == Float.floatToRawIntBits(b.m21);
    }

    public static boolean tryRenderPartCubes(ObjectList<BedrockCube> cubes, PoseStack.Pose pose, VertexConsumer consumer,
                                             int light, int overlay, float red, float green, float blue, float alpha) {
        if (!ENABLED || !TacZDirectVertices.canUsePackedConsumer(consumer)) {
            return false;
        }
        renderPartCubes(cubes, pose, consumer, light, overlay, red, green, blue, alpha);
        return true;
    }

    public static void renderPartCubes(ObjectList<BedrockCube> cubes, PoseStack.Pose pose, VertexConsumer consumer,
                                       int light, int overlay, float red, float green, float blue, float alpha) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        int size = cubes.size();
        if (size == 0) {
            return;
        }
        if (OculusCompat.isShaderPackInUse()) {
            if (consumer instanceof VertexMultiConsumerDoubleAccess pair) {
                VertexConsumer first = pair.stannum$first();
                VertexConsumer second = pair.stannum$second();
                if (first != null && second != null) {
                    ShaderEntityBufferAccess secondShader = TacZDirectVertices.shaderTarget(second);
                    if (secondShader != null) {
                        VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                        long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                        if (renderIds >= 0L) {
                            renderDualPartCubesShader(cubes, size, pose,
                                    first, TacZDirectVertices.positionTexTarget(first),
                                    second, secondShader,
                                    entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                                    light, overlay, red, green, blue, alpha);
                            return;
                        }
                    }
                }
            }
            ShaderEntityBufferAccess shaderTarget = TacZDirectVertices.shaderTarget(consumer);
            if (shaderTarget != null) {
                VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                if (renderIds >= 0L) {
                    renderPartCubesShader(cubes, size, pose, consumer, shaderTarget,
                            entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                            light, overlay, red, green, blue, alpha);
                    return;
                }
            }
        }
        renderPartCubes(cubes, size, pose, consumer, TacZDirectVertices.target(consumer),
                light, overlay, red, green, blue, alpha);
    }

    static void renderPartCubesShader(List<BedrockCube> cubes, int size, PoseStack.Pose pose, VertexConsumer consumer,
                                      ShaderEntityBufferAccess target, VertexFormat entityFormat,
                                      int entityAndBlockEntity, short itemId,
                                      int light, int overlay,
                                      float red, float green, float blue, float alpha) {
        if (target == null || entityFormat == null) {
            renderPartCubes(cubes, size, pose, consumer, null, light, overlay, red, green, blue, alpha);
            return;
        }

        var positionMatrix = pose.m_252922_();
        boolean colorPacked = false;
        int color = 0;
        ShaderEntityBufferAccess activeTarget = target;

        int i = 0;
        while (i < size) {
            if (activeTarget == null) {
                BedrockCube rem = cubes.get(i++);
                if (rem instanceof Holder holder) {
                    float[] geometry = holder.stannum$packedGeometry();
                    if (geometry != null) {
                        if (geometry.length != 0) {
                            renderToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
                        }
                        continue;
                    }
                }
                rem.compile(pose, consumer, light, overlay, red, green, blue, alpha);
                continue;
            }
            int batchEnd = i;
            int batchVertices = 0;
            boolean allShared = true;
            while (batchEnd < size) {
                BedrockCube candidate = cubes.get(batchEnd);
                if (!(candidate instanceof Holder holder)) {
                    break;
                }
                float[] geometry = holder.stannum$packedGeometry();
                if (geometry == null) {
                    break;
                }
                int cubeVertices = packedVertexCount(geometry);
                if (cubeVertices < 0) {
                    break;
                }
                if (cubeVertices == 0) {
                    batchEnd++;
                    continue;
                }
                if (batchVertices + cubeVertices > MAX_BATCH_VERTICES) {
                    break;
                }
                allShared &= isSharedGeometry(geometry);
                batchVertices += cubeVertices;
                batchEnd++;
            }

            if (batchEnd > i) {
                if (batchVertices > 0) {
                    boolean batchCommitted = false;
                    try {
                        long destination = activeTarget.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                        if (destination != 0) {
                            CornerScratch scratch = RenderSystem.isOnRenderThread()
                                    ? DIRECT_SCRATCH : CORNER_SCRATCH.get();
                            if (scratch.inUse) {
                                scratch = new CornerScratch();
                            }
                            scratch.inUse = true;
                            try {
                                if (!colorPacked) {
                                    color = ColorABGR.pack(red, green, blue, alpha);
                                    colorPacked = true;
                                }
                                boolean nativeWritten = tryWriteArenaShader56(cubes, i, batchEnd, batchVertices,
                                        positionMatrix, destination, color, overlay, light,
                                        entityAndBlockEntity, itemId);
                                if (!nativeWritten && (!allShared || !NativeTacZEntity.tryWrite(cubes, i, batchEnd,
                                        positionMatrix, destination, batchVertices, color, overlay, light,
                                        entityAndBlockEntity, itemId))) {
                                    for (int c = i; c < batchEnd; c++) {
                                        float[] geometry = ((Holder) cubes.get(c)).stannum$packedGeometry();
                                        if (geometry.length == 0) {
                                            continue;
                                        }
                                        if (isSharedGeometry(geometry)) {
                                            destination = writeShaderSharedCube(geometry, positionMatrix, scratch,
                                                    destination, color, overlay, light, entityAndBlockEntity, itemId);
                                        } else {
                                            destination = ShaderEntityQuadWriter.writeTacZExpandedCube(geometry, positionMatrix,
                                                    scratch.position, destination, color, overlay, light,
                                                    entityAndBlockEntity, itemId);
                                        }
                                    }
                                }
                                activeTarget.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                                batchCommitted = true;
                            } finally {
                                scratch.inUse = false;
                            }
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedTacZGeometry.renderPartCubesShader", failure);
                        activeTarget = null;
                    }
                    if (!batchCommitted) {
                        for (int c = i; c < batchEnd; c++) {
                            float[] geometry = ((Holder) cubes.get(c)).stannum$packedGeometry();
                            if (geometry.length != 0) {
                                renderToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
                            }
                        }
                    }
                }
                i = batchEnd;
                continue;
            }

            BedrockCube cube = cubes.get(i++);
            if (cube instanceof Holder holder) {
                float[] geometry = holder.stannum$packedGeometry();
                if (geometry != null) {
                    if (geometry.length != 0) {
                        renderShader(geometry, pose, consumer, activeTarget, entityFormat,
                                entityAndBlockEntity, itemId, light, overlay, red, green, blue, alpha);
                    }
                    continue;
                }
            }
            cube.compile(pose, consumer, light, overlay, red, green, blue, alpha);
        }
    }

    static void renderDualPartCubesShader(List<BedrockCube> cubes, int size, PoseStack.Pose pose,
                                          VertexConsumer first, ShaderEntityBufferAccess firstPosTex,
                                          VertexConsumer second, ShaderEntityBufferAccess secondTarget,
                                          VertexFormat entityFormat, int entityAndBlockEntity, short itemId,
                                          int light, int overlay,
                                          float red, float green, float blue, float alpha) {
        var positionMatrix = pose.m_252922_();
        int color = ColorABGR.pack(red, green, blue, alpha);
        ShaderEntityBufferAccess activeSecond = entityFormat != null ? secondTarget : null;
        boolean tryDirectFirst = firstPosTex != null && activeSecond != null && firstPosTex != activeSecond;

        int i = 0;
        while (i < size) {
            if (tryDirectFirst) {
                int batchEnd = i;
                int batchVertices = 0;
                boolean allShared = true;
                boolean arenaAvailable = NATIVE_ARENA_ENABLED && NativeEntityArena.isAvailable();
                while (batchEnd < size) {
                    BedrockCube candidate = cubes.get(batchEnd);
                    if (!(candidate instanceof Holder holder)) {
                        break;
                    }
                    float[] geometry = holder.stannum$packedGeometry();
                    if (geometry == null) {
                        break;
                    }
                    if (geometry.length == 0) {
                        batchEnd++;
                        continue;
                    }
                    boolean shared = isSharedGeometry(geometry);
                    if (!shared && !arenaAvailable) {
                        break;
                    }
                    int cubeVertices = packedVertexCount(geometry);
                    if (cubeVertices <= 0) {
                        break;
                    }
                    if (batchVertices + cubeVertices > MAX_BATCH_VERTICES) {
                        break;
                    }
                    allShared &= shared;
                    batchVertices += cubeVertices;
                    batchEnd++;
                }
                if (batchEnd > i && batchVertices > 0) {
                    boolean dualCommitted = false;
                    try {
                        long firstDest = firstPosTex.stannum$reserveQuads(
                                DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                        if (firstDest == 0) {
                            tryDirectFirst = false;
                            continue;
                        }
                        long secondDest = activeSecond.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                        if (secondDest == 0) {
                            tryDirectFirst = false;
                        } else {
                            boolean nativeWritten = tryWriteArenaShader56Foil(cubes, i, batchEnd, batchVertices,
                                    positionMatrix, secondDest, firstDest, color, overlay, light,
                                    entityAndBlockEntity, itemId);
                            if (nativeWritten) {
                                firstPosTex.stannum$commitQuads(
                                        ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                                activeSecond.stannum$commitQuads(
                                        ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                                dualCommitted = true;
                            } else if (allShared) {
                                CornerScratch scratch = RenderSystem.isOnRenderThread()
                                        ? DIRECT_SCRATCH : CORNER_SCRATCH.get();
                                if (scratch.inUse) {
                                    scratch = new CornerScratch();
                                }
                                scratch.inUse = true;
                                try {
                                    if (!NativeTacZEntity.tryWriteFoil(cubes, i, batchEnd, positionMatrix, secondDest,
                                            firstDest, batchVertices, color, overlay, light, entityAndBlockEntity, itemId)) {
                                        for (int c = i; c < batchEnd; c++) {
                                            float[] geometry = ((Holder) cubes.get(c)).stannum$packedGeometry();
                                            if (geometry.length == 0) {
                                                continue;
                                            }
                                            int cornerDataStart = transformSharedCorners(geometry, positionMatrix, scratch);
                                            firstDest = ShaderEntityQuadWriter.writeTacZSharedPositionTexCube(
                                                    geometry, scratch.transformed, cornerDataStart, firstDest);
                                            secondDest = ShaderEntityQuadWriter.writeTacZSharedCube(
                                                    geometry, scratch.transformed, cornerDataStart, secondDest,
                                                    color, overlay, light, entityAndBlockEntity, itemId);
                                        }
                                    }
                                    firstPosTex.stannum$commitQuads(
                                            ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                                    activeSecond.stannum$commitQuads(
                                            ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                                    dualCommitted = true;
                                } finally {
                                    scratch.inUse = false;
                                }
                            }
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedTacZGeometry.renderDualPartCubesShader", failure);
                        tryDirectFirst = false;
                        activeSecond = null;
                    }
                    if (dualCommitted) {
                        i = batchEnd;
                        continue;
                    }
                }
            }

            BedrockCube cube = cubes.get(i++);
            if (cube instanceof Holder holder) {
                float[] geometry = holder.stannum$packedGeometry();
                if (geometry != null) {
                    if (geometry.length != 0) {
                        renderToConsumer(geometry, pose, first, light, overlay, red, green, blue, alpha);
                        if (activeSecond != null) {
                            renderShader(geometry, pose, second, activeSecond, entityFormat,
                                    entityAndBlockEntity, itemId, light, overlay, red, green, blue, alpha);
                            if (OculusCompat.isShaderEntityDirectTripped()) {
                                activeSecond = null;
                                tryDirectFirst = false;
                            }
                        } else {
                            renderToConsumer(geometry, pose, second, light, overlay, red, green, blue, alpha);
                        }
                    }
                    continue;
                }
            }
            cube.compile(pose, first, light, overlay, red, green, blue, alpha);
            cube.compile(pose, second, light, overlay, red, green, blue, alpha);
        }
    }

    static void renderPartCubes(List<BedrockCube> cubes, int size, PoseStack.Pose pose, VertexConsumer consumer,
                                TacZModelBuffer target, int light, int overlay,
                                float red, float green, float blue, float alpha) {
        if (target == null) {
            for (int i = 0; i < size; i++) {
                BedrockCube cube = cubes.get(i);
                if (cube instanceof Holder holder) {
                    float[] geometry = holder.stannum$packedGeometry();
                    if (geometry != null) {
                        if (geometry.length != 0) {
                            render(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
                        }
                        continue;
                    }
                }
                cube.compile(pose, consumer, light, overlay, red, green, blue, alpha);
            }
            return;
        }

        var positionMatrix = pose.m_252922_();
        var normalMatrix = pose.m_252943_();
        boolean reuseNormals = REUSE_DIRECT_NORMALS;
        boolean normalsChecked = false;
        boolean colorPacked = false;
        int color = 0;

        int i = 0;
        boolean arenaAvailable = NATIVE_ARENA_ENABLED && NativeEntityArena.isAvailable();
        while (i < size) {
            int batchEnd = i;
            int batchVertices = 0;
            boolean allShared = true;
            while (batchEnd < size) {
                BedrockCube candidate = cubes.get(batchEnd);
                if (!(candidate instanceof Holder holder)) {
                    break;
                }
                float[] geometry = holder.stannum$packedGeometry();
                if (geometry == null) {
                    break;
                }
                if (geometry.length == 0) {
                    batchEnd++;
                    continue;
                }
                boolean shared = isSharedGeometry(geometry);
                if (!shared && !arenaAvailable) {
                    break;
                }
                int cubeVertices = packedVertexCount(geometry);
                if (cubeVertices <= 0) {
                    break;
                }
                if (batchVertices + cubeVertices > MAX_BATCH_VERTICES) {
                    break;
                }
                allShared &= shared;
                batchVertices += cubeVertices;
                batchEnd++;
            }

            if (batchEnd > i) {
                if (batchVertices > 0) {
                    long destination = target.stannum$reserveModelVertices(batchVertices);
                    if (destination != 0) {
                        if (!colorPacked) {
                            color = ColorABGR.pack(red, green, blue, alpha);
                            colorPacked = true;
                        }
                        if (tryWriteArenaVanilla36(cubes, i, batchEnd, batchVertices, positionMatrix, normalMatrix,
                                destination, color, overlay, light)) {
                            target.stannum$commitModelVertices(batchVertices);
                        } else {
                            CornerScratch scratch = DIRECT_SCRATCH;
                            if (scratch.inUse) {
                                scratch = new CornerScratch();
                            }
                            scratch.inUse = true;
                            try {
                                if (reuseNormals && (!normalsChecked || scratch != DIRECT_SCRATCH)) {
                                    scratch.beginNormals(normalMatrix);
                                    if (scratch == DIRECT_SCRATCH) {
                                        normalsChecked = true;
                                    }
                                }
                                for (int c = i; c < batchEnd; c++) {
                                    float[] geometry = ((Holder) cubes.get(c)).stannum$packedGeometry();
                                    if (geometry.length == 0) {
                                        continue;
                                    }
                                    if (isSharedGeometry(geometry)) {
                                        destination = writeDirectSharedCube(geometry, positionMatrix, normalMatrix,
                                                scratch, reuseNormals, destination, color, overlay, light);
                                    } else {
                                        destination = writeDirectExpandedCube(geometry, positionMatrix, normalMatrix,
                                                scratch, destination, color, overlay, light);
                                    }
                                }
                                target.stannum$commitModelVertices(batchVertices);
                            } finally {
                                scratch.inUse = false;
                            }
                        }
                    } else {
                        for (int c = i; c < batchEnd; c++) {
                            float[] geometry = ((Holder) cubes.get(c)).stannum$packedGeometry();
                            if (geometry.length != 0) {
                                renderToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
                            }
                        }
                        normalsChecked = false;
                    }
                }
                i = batchEnd;
                continue;
            }

            BedrockCube cube = cubes.get(i++);
            if (cube instanceof Holder holder) {
                float[] geometry = holder.stannum$packedGeometry();
                if (geometry != null) {
                    if (geometry.length != 0) {
                        renderExpanded(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
                        normalsChecked = false;
                    }
                    continue;
                }
            }
            cube.compile(pose, consumer, light, overlay, red, green, blue, alpha);
            normalsChecked = false;
        }
    }

    public static void render(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                              int light, int overlay, float red, float green, float blue, float alpha) {
        if (geometry.length == 0) {
            return;
        }
        if (OculusCompat.isShaderPackInUse()) {
            if (consumer instanceof VertexMultiConsumerDoubleAccess pair) {
                VertexConsumer first = pair.stannum$first();
                VertexConsumer second = pair.stannum$second();
                if (first != null && second != null) {
                    ShaderEntityBufferAccess secondShader = TacZDirectVertices.shaderTarget(second);
                    if (secondShader != null) {
                        VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                        long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                        if (renderIds >= 0L) {
                            renderToConsumer(geometry, pose, first, light, overlay, red, green, blue, alpha);
                            renderShader(geometry, pose, second, secondShader,
                                    entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                                    light, overlay, red, green, blue, alpha);
                            return;
                        }
                    }
                }
            }
            ShaderEntityBufferAccess shaderTarget = TacZDirectVertices.shaderTarget(consumer);
            if (shaderTarget != null) {
                VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                if (renderIds >= 0L) {
                    renderShader(geometry, pose, consumer, shaderTarget,
                            entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                            light, overlay, red, green, blue, alpha);
                    return;
                }
            }
        }
        // Shared layouts have lengths 40, 52, 64, 76, 88, 100; expanded faces each occupy 23 floats.
        if (isSharedGeometry(geometry)) {
            renderSharedCorners(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
            return;
        }
        renderExpanded(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
    }

    static void renderShader(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                             ShaderEntityBufferAccess target, VertexFormat entityFormat,
                             int entityAndBlockEntity, short itemId,
                             int light, int overlay, float red, float green, float blue, float alpha) {
        int vertices = packedVertexCount(geometry);
        if (vertices <= 0 || target == null || entityFormat == null) {
            renderToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
            return;
        }
        boolean committed = false;
        try {
            long destination = target.stannum$reserveQuads(
                    entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
            if (destination != 0) {
                var positionMatrix = pose.m_252922_();
                int color = ColorABGR.pack(red, green, blue, alpha);
                if (tryWriteSingleArenaShader56(geometry, vertices, positionMatrix, destination,
                        color, overlay, light, entityAndBlockEntity, itemId)) {
                    target.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
                    committed = true;
                } else {
                    CornerScratch scratch = RenderSystem.isOnRenderThread() ? DIRECT_SCRATCH : CORNER_SCRATCH.get();
                    if (scratch.inUse) {
                        scratch = new CornerScratch();
                    }
                    scratch.inUse = true;
                    try {
                        if (isSharedGeometry(geometry)) {
                            writeShaderSharedCube(geometry, positionMatrix, scratch, destination,
                                    color, overlay, light, entityAndBlockEntity, itemId);
                        } else {
                            ShaderEntityQuadWriter.writeTacZExpandedCube(geometry, positionMatrix, scratch.position,
                                    destination, color, overlay, light, entityAndBlockEntity, itemId);
                        }
                        target.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
                        committed = true;
                    } finally {
                        scratch.inUse = false;
                    }
                }
            }
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedTacZGeometry.renderShader", failure);
        }
        if (!committed) {
            renderToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
        }
    }

    private static void renderToConsumer(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                                         int light, int overlay, float red, float green, float blue, float alpha) {
        if (isSharedGeometry(geometry)) {
            renderSharedToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
        } else {
            renderExpanded(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
        }
    }

    private static int transformSharedCorners(float[] geometry, Matrix4f positionMatrix, CornerScratch scratch) {
        float[] transformed = scratch.transformed;
        int cornerDataStart = geometry.length - MAX_CORNERS * POSITION_COMPONENTS;
        int components = (int) geometry[0] * POSITION_COMPONENTS;
        for (int corner = 0; corner < components; corner += POSITION_COMPONENTS) {
            int source = cornerDataStart + corner;
            scratch.position.set(geometry[source], geometry[source + 1], geometry[source + 2], 1.0f)
                    .mul(positionMatrix);
            transformed[corner] = scratch.position.x();
            transformed[corner + 1] = scratch.position.y();
            transformed[corner + 2] = scratch.position.z();
        }
        return cornerDataStart;
    }

    private static long writeShaderSharedCube(float[] geometry, Matrix4f positionMatrix, CornerScratch scratch,
                                              long destination, int color, int overlay, int light,
                                              int entityAndBlockEntity, short itemId) {
        int cornerDataStart = transformSharedCorners(geometry, positionMatrix, scratch);
        return ShaderEntityQuadWriter.writeTacZSharedCube(geometry, scratch.transformed, cornerDataStart,
                destination, color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static void renderExpanded(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                                       int light, int overlay, float red, float green, float blue, float alpha) {
        int vertices = packedVertexCount(geometry);
        if (vertices > 0 && vertices <= MAX_BATCH_VERTICES && NATIVE_ARENA_ENABLED
                && vertices >= MIN_ARENA_VANILLA_VERTICES && NativeEntityArena.isAvailable()) {
            var target = TacZDirectVertices.target(consumer);
            long destination = target == null ? 0 : target.stannum$reserveModelVertices(vertices);
            if (destination != 0) {
                int color = ColorABGR.pack(red, green, blue, alpha);
                if (tryWriteSingleArenaVanilla36(geometry, vertices, pose.m_252922_(), pose.m_252943_(),
                        destination, color, overlay, light)) {
                    target.stannum$commitModelVertices(vertices);
                    return;
                }
            }
        }
        CornerScratch scratch = CORNER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            var positionMatrix = pose.m_252922_();
            var normalMatrix = pose.m_252943_();
            var normal = scratch.normal;
            var position = scratch.position;
            for (int face = 0; face < geometry.length; face += FACE_COMPONENTS) {
                normal.set(geometry[face], geometry[face + 1], geometry[face + 2]).mul(normalMatrix);
                for (int vertex = face + NORMAL_COMPONENTS; vertex < face + FACE_COMPONENTS;
                     vertex += VERTEX_COMPONENTS) {
                    position.set(geometry[vertex], geometry[vertex + 1], geometry[vertex + 2], 1.0f)
                            .mul(positionMatrix);
                    consumer.m_5954_(position.x(), position.y(), position.z(), red, green, blue, alpha,
                            geometry[vertex + 3], geometry[vertex + 4], overlay, light,
                            normal.x(), normal.y(), normal.z());
                }
            }
        } finally {
            scratch.inUse = false;
        }
    }

    private static void renderSharedCorners(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                                            int light, int overlay, float red, float green, float blue, float alpha) {
        int vertices = sharedVertices(geometry);
        var target = TacZDirectVertices.target(consumer);
        long destination = target == null ? 0 : target.stannum$reserveModelVertices(vertices);
        if (destination == 0) {
            renderSharedToConsumer(geometry, pose, consumer, light, overlay, red, green, blue, alpha);
            return;
        }
        var positionMatrix = pose.m_252922_();
        var normalMatrix = pose.m_252943_();
        int color = ColorABGR.pack(red, green, blue, alpha);
        if (tryWriteSingleArenaVanilla36(geometry, vertices, positionMatrix, normalMatrix,
                destination, color, overlay, light)) {
            target.stannum$commitModelVertices(vertices);
            return;
        }
        CornerScratch scratch = DIRECT_SCRATCH;
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            boolean reuseNormals = REUSE_DIRECT_NORMALS;
            if (reuseNormals) {
                scratch.beginNormals(normalMatrix);
            }
            writeDirectSharedCube(geometry, positionMatrix, normalMatrix, scratch, reuseNormals,
                    destination, color, overlay, light);
            target.stannum$commitModelVertices(vertices);
        } finally {
            scratch.inUse = false;
        }
    }

    private static long writeDirectExpandedCube(float[] geometry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                                CornerScratch scratch, long destination,
                                                int color, int overlay, int light) {
        Vector4f position = scratch.position;
        Vector3f normal = scratch.normal;
        for (int face = 0; face < geometry.length; face += FACE_COMPONENTS) {
            int packedNormal = NormI8.pack(normal.set(geometry[face], geometry[face + 1], geometry[face + 2])
                    .mul(normalMatrix));
            for (int vertex = face + NORMAL_COMPONENTS; vertex < face + FACE_COMPONENTS;
                 vertex += VERTEX_COMPONENTS) {
                position.set(geometry[vertex], geometry[vertex + 1], geometry[vertex + 2], 1.0f)
                        .mul(positionMatrix);
                ModelVertex.write(destination, position.x(), position.y(), position.z(), color,
                        geometry[vertex + 3], geometry[vertex + 4], overlay, light, packedNormal);
                destination += ModelVertex.STRIDE;
            }
        }
        return destination;
    }

    private static long writeDirectSharedCube(float[] geometry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                              CornerScratch scratch, boolean reuseNormals,
                                              long destination, int color, int overlay, int light) {
        float[] transformed = scratch.transformed;
        int cornerDataStart = geometry.length - MAX_CORNERS * POSITION_COMPONENTS;
        int components = (int) geometry[0] * POSITION_COMPONENTS;
        for (int corner = 0; corner < components; corner += POSITION_COMPONENTS) {
            int source = cornerDataStart + corner;
            scratch.position.set(geometry[source], geometry[source + 1], geometry[source + 2], 1.0f)
                    .mul(positionMatrix);
            transformed[corner] = scratch.position.x();
            transformed[corner + 1] = scratch.position.y();
            transformed[corner + 2] = scratch.position.z();
        }
        for (int face = 1; face < cornerDataStart; face += SHARED_FACE_COMPONENTS) {
            int indexOffset = face + NORMAL_COMPONENTS;
            int cornerIndices = (int) geometry[indexOffset];
            int firstUv = indexOffset + 1;
            int normalIndex = reuseNormals ? cornerIndices >>> NORMAL_INDEX_SHIFT : 0;
            int packedNormal = scratch.packNormal(geometry, face, normalMatrix, normalIndex);
            for (int uv = firstUv; uv < face + SHARED_FACE_COMPONENTS; uv += 2) {
                int corner = (cornerIndices & 15) * POSITION_COMPONENTS;
                ModelVertex.write(destination, transformed[corner], transformed[corner + 1],
                        transformed[corner + 2], color, geometry[uv], geometry[uv + 1], overlay,
                        light, packedNormal);
                destination += ModelVertex.STRIDE;
                cornerIndices >>>= 4;
            }
        }
        return destination;
    }

    private static void renderSharedToConsumer(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                                               int light, int overlay, float red, float green, float blue, float alpha) {
        CornerScratch scratch = CORNER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            var positionMatrix = pose.m_252922_();
            float[] transformed = scratch.transformed;
            int cornerDataStart = geometry.length - MAX_CORNERS * POSITION_COMPONENTS;
            int components = (int) geometry[0] * POSITION_COMPONENTS;
            for (int corner = 0; corner < components; corner += POSITION_COMPONENTS) {
                int source = cornerDataStart + corner;
                scratch.position.set(geometry[source], geometry[source + 1], geometry[source + 2], 1.0f)
                        .mul(positionMatrix);
                transformed[corner] = scratch.position.x();
                transformed[corner + 1] = scratch.position.y();
                transformed[corner + 2] = scratch.position.z();
            }
            var normalMatrix = pose.m_252943_();
            for (int face = 1; face < cornerDataStart; face += SHARED_FACE_COMPONENTS) {
                int indexOffset = face + NORMAL_COMPONENTS;
                int cornerIndices = (int) geometry[indexOffset];
                int firstUv = indexOffset + 1;
                var normal = scratch.normal.set(geometry[face], geometry[face + 1], geometry[face + 2])
                        .mul(normalMatrix);
                for (int uv = firstUv; uv < face + SHARED_FACE_COMPONENTS; uv += 2) {
                    int corner = (cornerIndices & 15) * POSITION_COMPONENTS;
                    consumer.m_5954_(transformed[corner], transformed[corner + 1], transformed[corner + 2],
                            red, green, blue, alpha, geometry[uv], geometry[uv + 1], overlay, light,
                            normal.x(), normal.y(), normal.z());
                    cornerIndices >>>= 4;
                }
            }
        } finally {
            scratch.inUse = false;
        }
    }

    private static final class CornerScratch {
        private final float[] transformed = new float[MAX_CORNERS * POSITION_COMPONENTS];
        private final Vector4f position = new Vector4f();
        private final Vector3f normal = new Vector3f();
        private final Matrix3f lastNormalMatrix = new Matrix3f();
        private final int[] packedNormals = new int[CUBE_FACES + 1];
        private int normalsValid;
        private boolean inUse;

        private void beginNormals(Matrix3f matrix) {
            // Pose matrices can be mutated in place between parts; compare raw float bits without NaN branches.
            if (!sameNormalMatrix(lastNormalMatrix, matrix)) {
                lastNormalMatrix.set(matrix);
                normalsValid = 0;
            }
        }

        private int packNormal(float[] geometry, int face, Matrix3f matrix, int index) {
            int mask = 1 << index;
            if ((normalsValid & mask) != 0) {
                return packedNormals[index];
            }
            int packed = NormI8.pack(normal.set(geometry[face], geometry[face + 1], geometry[face + 2]).mul(matrix));
            if (index != 0) {
                packedNormals[index] = packed;
                normalsValid |= mask;
            }
            return packed;
        }
    }

    // Persistent off-heap NativeEntityArena handle cache (weak identity keys, zero reverse strong refs).
    private static final ReferenceQueue<Object> ARENA_REF_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, ArenaRangeEntry> PART_ARENA_CACHE = new ConcurrentHashMap<>(256);
    private static final ConcurrentHashMap<WeakIdentityKey, NativeEntityArena.GeometryHandle> SINGLE_ARENA_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ThreadLocal<ProbeKey> PROBE_KEY = ThreadLocal.withInitial(ProbeKey::new);

    private static boolean tryWriteArenaShader56(List<BedrockCube> cubes, int first, int end, int vertices,
                                                 Matrix4f positionMatrix, long destination,
                                                 int color, int overlay, int light,
                                                 int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolvePartHandle(cubes, first, end, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56(handle, positionMatrix, destination,
                vertices * ShaderEntityQuadWriter.ENTITY_STRIDE, color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteArenaShader56Foil(List<BedrockCube> cubes, int first, int end, int vertices,
                                                     Matrix4f positionMatrix, long entityDest, long foilDest,
                                                     int color, int overlay, int light,
                                                     int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolvePartHandle(cubes, first, end, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56Foil(handle, positionMatrix, entityDest,
                vertices * ShaderEntityQuadWriter.ENTITY_STRIDE, foilDest,
                vertices * ShaderEntityQuadWriter.POSITION_TEX_STRIDE,
                color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteArenaVanilla36(List<BedrockCube> cubes, int first, int end, int vertices,
                                                  Matrix4f positionMatrix, Matrix3f normalMatrix, long destination,
                                                  int color, int overlay, int light) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_VANILLA_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolvePartHandle(cubes, first, end, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeVanilla36(handle, positionMatrix, normalMatrix, destination,
                vertices * ModelVertex.STRIDE, color, overlay, light);
    }

    private static boolean tryWriteSingleArenaShader56(float[] geometry, int vertices, Matrix4f positionMatrix,
                                                       long destination, int color, int overlay, int light,
                                                       int entityAndBlockEntity, short itemId) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_SHADER_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveSingleHandle(geometry, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeShader56(handle, positionMatrix, destination,
                vertices * ShaderEntityQuadWriter.ENTITY_STRIDE, color, overlay, light, entityAndBlockEntity, itemId);
    }

    private static boolean tryWriteSingleArenaVanilla36(float[] geometry, int vertices, Matrix4f positionMatrix,
                                                        Matrix3f normalMatrix, long destination,
                                                        int color, int overlay, int light) {
        if (!NATIVE_ARENA_ENABLED || vertices < MIN_ARENA_VANILLA_VERTICES || !NativeEntityArena.isAvailable()) {
            return false;
        }
        NativeEntityArena.GeometryHandle handle = resolveSingleHandle(geometry, vertices);
        if (handle == null) {
            return false;
        }
        return NativeEntityArena.writeVanilla36(handle, positionMatrix, normalMatrix, destination,
                vertices * ModelVertex.STRIDE, color, overlay, light);
    }

    private static NativeEntityArena.GeometryHandle resolveSingleHandle(float[] geometry, int expectedVertices) {
        if (geometry == null) {
            return null;
        }
        NativeEntityArena.GeometryHandle cached = lookup(SINGLE_ARENA_CACHE, geometry);
        if (cached != null && cached.isValid() && cached.vertexCount() == expectedVertices) {
            return cached;
        }
        return uploadSingleHandleCold(geometry, expectedVertices);
    }

    private static NativeEntityArena.GeometryHandle uploadSingleHandleCold(float[] geometry, int expectedVertices) {
        if (geometry.length == 0) {
            return null;
        }
        drainArenaQueue();
        if (SINGLE_ARENA_CACHE.size() >= MAX_ARENA_CACHE_ENTRIES) {
            return null;
        }
        NativeEntityArena.GeometryHandle uploaded = NativeEntityArena.uploadTacZPart(new float[][]{geometry});
        if (uploaded == null || !uploaded.isValid() || uploaded.vertexCount() != expectedVertices) {
            if (uploaded != null) {
                uploaded.close();
            }
            return null;
        }
        NativeEntityArena.GeometryHandle existing =
                SINGLE_ARENA_CACHE.putIfAbsent(new WeakIdentityKey(geometry, ARENA_REF_QUEUE), uploaded);
        if (existing != null && existing.isValid() && existing.vertexCount() == expectedVertices) {
            uploaded.close();
            return existing;
        }
        return uploaded;
    }

    private static NativeEntityArena.GeometryHandle resolvePartHandle(List<?> cubes, int first, int end,
                                                                      int expectedVertices) {
        int count = end - first;
        if (count <= 0) {
            return null;
        }
        if (count == 1) {
            float[] geom = ((Holder) cubes.get(first)).stannum$packedGeometry();
            return resolveSingleHandle(geom, expectedVertices);
        }
        // Fast path: full list cached directly on the list identity (covers ~99% of TacZ parts).
        Object cacheKey = (first == 0 && end == cubes.size()) ? cubes : cubes.get(first);
        ArenaRangeEntry entry = lookup(PART_ARENA_CACHE, cacheKey);
        if (entry != null && entry.matches(cubes, first, end, expectedVertices)) {
            return entry.handle;
        }
        return uploadPartHandleCold(cubes, first, end, count, expectedVertices, cacheKey);
    }

    private static NativeEntityArena.GeometryHandle uploadPartHandleCold(List<?> cubes, int first, int end, int count,
                                                                         int expectedVertices, Object cacheKey) {
        float[][] packed = null;
        int nonEmpty = 0;
        for (int i = 0; i < count; i++) {
            float[] geom = ((Holder) cubes.get(first + i)).stannum$packedGeometry();
            if (geom == null) {
                return null;
            }
            if (geom.length != 0) {
                if (packed == null) {
                    packed = new float[count][];
                }
                packed[nonEmpty++] = geom;
            }
        }
        if (nonEmpty == 0) {
            return null;
        }
        drainArenaQueue();
        if (PART_ARENA_CACHE.size() >= MAX_ARENA_CACHE_ENTRIES) {
            return null;
        }
        float[][] uploadArray = nonEmpty == count ? packed : java.util.Arrays.copyOf(packed, nonEmpty);
        NativeEntityArena.GeometryHandle uploaded = NativeEntityArena.uploadTacZPart(uploadArray);
        if (uploaded == null || !uploaded.isValid() || uploaded.vertexCount() != expectedVertices) {
            if (uploaded != null) {
                uploaded.close();
            }
            return null;
        }
        ArenaRangeEntry fresh = new ArenaRangeEntry(uploaded, cubes, first, end, expectedVertices);
        PART_ARENA_CACHE.put(new WeakIdentityKey(cacheKey, ARENA_REF_QUEUE), fresh);
        return uploaded;
    }

    private static void warmProfilesOnce() {
        if (profilesWarmed) {
            return;
        }
        synchronized (PackedTacZGeometry.class) {
            if (profilesWarmed) {
                return;
            }
            Holder emptyHolder = () -> EMPTY_GEOMETRY;
            List<Holder> warmList = List.of(emptyHolder, emptyHolder, emptyHolder);
            int sink = 0;
            for (int i = 0; i < 3000; i++) {
                int mode = i & 3;
                if (resolveSingleHandle(mode == 0 ? null : EMPTY_GEOMETRY, VERTICES_PER_CUBE) != null) {
                    sink++;
                }
                int first = mode == 3 ? 1 : 0;
                int end = mode == 0 ? 1 : (mode == 1 ? 3 : 2);
                if (resolvePartHandle(warmList, first, end, (end - first) * VERTICES_PER_CUBE) != null) {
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

    /** Clears cached persistent geometry handles (e.g. on resource reload or tests). */
    public static void clearNativeArenaCache() {
        PART_ARENA_CACHE.clear();
        SINGLE_ARENA_CACHE.clear();
        drainArenaQueue();
    }

    private static final class ArenaRangeEntry {
        final NativeEntityArena.GeometryHandle handle;
        final int first;
        final int end;
        final int vertices;
        final WeakReference<float[]>[] expectedGeoms;

        @SuppressWarnings("unchecked")
        ArenaRangeEntry(NativeEntityArena.GeometryHandle handle, List<?> cubes,
                        int first, int end, int vertices) {
            this.handle = handle;
            this.first = first;
            this.end = end;
            this.vertices = vertices;
            int count = end - first;
            this.expectedGeoms = (WeakReference<float[]>[]) new WeakReference<?>[count];
            for (int i = 0; i < count; i++) {
                this.expectedGeoms[i] = new WeakReference<>(((Holder) cubes.get(first + i)).stannum$packedGeometry());
            }
        }

        boolean matches(List<?> cubes, int reqFirst, int reqEnd, int reqVertices) {
            if (!handle.isValid() || reqFirst != first || reqEnd != end || reqVertices != vertices) {
                return false;
            }
            for (int i = 0; i < expectedGeoms.length; i++) {
                float[] expected = expectedGeoms[i].get();
                if (expected == null) {
                    return false;
                }
                if (((Holder) cubes.get(reqFirst + i)).stannum$packedGeometry() != expected) {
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
