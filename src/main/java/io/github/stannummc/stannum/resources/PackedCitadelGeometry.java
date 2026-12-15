package io.github.stannummc.stannum.resources;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.DefaultedVertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;
import io.github.stannummc.stannum.compat.oculus.OculusCompat;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import io.github.stannummc.stannum.mixin.vanilla.TacZPoseStackAccess;
import io.github.stannummc.stannum.mixin.vanilla.VertexMultiConsumerDoubleAccess;
import io.github.stannummc.stannum.natives.NativeEntityArena;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

public final class PackedCitadelGeometry {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.citadelFastBoxes", "true"));
    public static final boolean NATIVE_ARENA_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.citadelNativeArena", "true"));
    private static final int LEGACY_MIN_ARENA_VERTICES = Integer.getInteger(
            "stannum.citadelNativeArenaMinVertices", -1);
    private static final int MIN_ARENA_SHADER_VERTICES = Integer.getInteger(
            "stannum.citadelNativeArenaMinShaderVertices",
            LEGACY_MIN_ARENA_VERTICES >= 0 ? LEGACY_MIN_ARENA_VERTICES : 24);
    private static final int MIN_ARENA_VANILLA_VERTICES = Integer.getInteger(
            "stannum.citadelNativeArenaMinVanillaVertices",
            LEGACY_MIN_ARENA_VERTICES >= 0 ? LEGACY_MIN_ARENA_VERTICES : 48);
    private static final int MAX_ARENA_CACHE_ENTRIES = 16_384;
    private static final boolean DIRECT_VERTICES = Boolean.parseBoolean(
            System.getProperty("stannum.citadelDirectVertices", "true"));
    private static final boolean POSE_REUSE = Boolean.parseBoolean(
            System.getProperty("stannum.citadelPoseReuse", "true"));
    private static final boolean WARMUP_PROFILES = Boolean.parseBoolean(
            System.getProperty("stannum.warmupProfiles", "true"));

    private static final boolean ACCELERATED_RENDERING_LOADED = isModLoaded("acceleratedrendering");
    private static final boolean OPTIFINE_INSTALLED = isClassPresent("net.optifine.Config");

    private static final int CORNERS = 8;
    private static final int POSITION_COMPONENTS = 3;
    private static final int CORNER_FLOATS = CORNERS * POSITION_COMPONENTS;
    private static final int FACES = 6;
    private static final int FACE_FLOATS = 12;
    public static final int TOTAL_FLOATS = CORNER_FLOATS + FACES * FACE_FLOATS;
    private static final int VERTICES_PER_FACE = 4;
    private static final int VERTICES_PER_CUBE = FACES * VERTICES_PER_FACE;
    private static final int MAX_BATCH_CUBES = 10;
    private static final int INITIAL_POSE_POOL_CAPACITY = 32;
    private static final float INV_16 = 1.0F / 16.0F;

    // Render-thread depth-indexed PoseStack.Pose pool and scratch objects.
    // Pre-populated so deep skeletons (e.g. Ice & Fire dragons) never trip a first-encounter pool-grow deopt.
    private static PoseStack.Pose[] posePool = initPosePool(INITIAL_POSE_POOL_CAPACITY);
    private static int posePoolCursor;
    private static final Quaternionf RENDER_QUATERNION = new Quaternionf();
    private static final ThreadLocal<Quaternionf> WORKER_QUATERNION = ThreadLocal.withInitial(Quaternionf::new);
    private static final CornerScratch DIRECT_SCRATCH = new CornerScratch();
    private static final ThreadLocal<CornerScratch> WORKER_SCRATCH = ThreadLocal.withInitial(CornerScratch::new);
    private static final float[] WARM_MISS_SENTINEL = new float[0];
    private static volatile boolean profilesWarmed = !WARMUP_PROFILES;
    private static volatile int warmSink;

    private PackedCitadelGeometry() {}

    public interface Holder {
        float[] stannum$packedGeometry();
    }

    private static boolean isModLoaded(String modId) {
        ModList list = ModList.get();
        return list != null && list.isLoaded(modId);
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className, false, PackedCitadelGeometry.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    public static Quaternionf scratchQuaternion() {
        return RenderSystem.isOnRenderThread() ? RENDER_QUATERNION : WORKER_QUATERNION.get();
    }

    private static PoseStack.Pose[] initPosePool(int capacity) {
        PoseStack.Pose[] pool = new PoseStack.Pose[capacity];
        for (int i = 0; i < capacity; i++) {
            pool[i] = new PoseStack().m_85850_();
        }
        return pool;
    }

    private static PoseStack.Pose growPosePoolCold(int index) {
        int newLen = Math.max(posePool.length << 1, index + 8);
        PoseStack.Pose[] grown = Arrays.copyOf(posePool, newLen);
        for (int i = posePool.length; i < newLen; i++) {
            grown[i] = new PoseStack().m_85850_();
        }
        posePool = grown;
        return grown[index];
    }

    private static void resetPosePoolCold() {
        posePool = initPosePool(INITIAL_POSE_POOL_CAPACITY);
        posePoolCursor = 0;
    }

    public static PoseStack.Pose tryPushPose(PoseStack poses) {
        if (!POSE_REUSE || !RenderSystem.isOnRenderThread()
                || poses.getClass() != PoseStack.class
                || !(poses instanceof TacZPoseStackAccess access)) {
            return null;
        }
        Deque<PoseStack.Pose> stack = access.stannum$poses();
        PoseStack.Pose parent = stack.peekLast();
        if (parent == null) {
            return null;
        }
        int index = posePoolCursor;
        PoseStack.Pose[] pool = posePool;
        PoseStack.Pose borrowed = index < pool.length ? pool[index] : growPosePoolCold(index);
        posePoolCursor = index + 1;
        borrowed.m_252922_().set(parent.m_252922_());
        borrowed.m_252943_().set(parent.m_252943_());
        stack.addLast(borrowed);
        return borrowed;
    }

    public static void popPose(PoseStack poses, PoseStack.Pose borrowed, boolean completed) {
        Deque<PoseStack.Pose> stack = ((TacZPoseStackAccess) poses).stannum$poses();
        if (completed && posePoolCursor > 0 && stack.peekLast() == borrowed) {
            stack.removeLast();
            posePoolCursor--;
            return;
        }
        // An exception or unbalanced child pose stack may still retain borrowed poses.
        resetPosePoolCold();
    }

    /**
     * Deopt-hardened replacement for {@code AdvancedModelBox.translateAndRotate(PoseStack)} across
     * Citadel and LionfishAPI. Eliminates per-axis rotation and {@code scale != 1.0F} C2 unstable_if traps:
     * translation and model-matrix scale are unconditional, Z-Y-X rotation is fused into one quaternion
     * multiply, and positive uniform scales (both {@code 1.0F} and scaled dragons) take the exact same hot path.
     */
    public static void translateAndRotateFast(PoseStack poseStack,
                                              float rx, float ry, float rz,
                                              float ax, float ay, float az,
                                              float sx, float sy, float sz) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        translateAndRotateCore(poseStack, rx, ry, rz, ax, ay, az, sx, sy, sz);
    }

    private static void translateAndRotateCore(PoseStack poseStack,
                                               float rx, float ry, float rz,
                                               float ax, float ay, float az,
                                               float sx, float sy, float sz) {
        PoseStack.Pose pose = poseStack.m_85850_();
        Matrix4f model = pose.m_252922_();
        Matrix3f normal = pose.m_252943_();
        model.translate(rx * INV_16, ry * INV_16, rz * INV_16);
        if (((Float.floatToRawIntBits(ax) | Float.floatToRawIntBits(ay) | Float.floatToRawIntBits(az)) & 0x7FFF_FFFF) != 0) {
            Quaternionf q = scratchQuaternion().rotationZYX(az, ay, ax);
            model.rotate(q);
            normal.rotate(q);
        }
        model.scale(sx, sy, sz);
        if (sx != sy || sy != sz || sx <= 0.0F) {
            scaleNormalCold(normal, sx, sy, sz);
        }
    }

    /**
     * Deopt-hardened inverse scale before rendering child bones when {@code scaleChildren == false}.
     * Matches vanilla {@code poseStack.scale(1/max(sx,1e-4), ...)} without a {@code scale != 1.0F} trap.
     */
    public static void unscaleForChildren(PoseStack poseStack, boolean scaleChildren,
                                          float sx, float sy, float sz) {
        if (scaleChildren) {
            return;
        }
        PoseStack.Pose pose = poseStack.m_85850_();
        float invX = 1.0F / Math.max(sx, 1.0E-4F);
        float invY = 1.0F / Math.max(sy, 1.0E-4F);
        float invZ = 1.0F / Math.max(sz, 1.0E-4F);
        pose.m_252922_().scale(invX, invY, invZ);
        if (invX != invY || invY != invZ) {
            scaleNormalCold(pose.m_252943_(), invX, invY, invZ);
        }
    }

    private static void scaleNormalCold(Matrix3f normal, float sx, float sy, float sz) {
        if (sx == sy && sy == sz) {
            if (sx > 0.0F) {
                return;
            }
            normal.scale(-1.0F);
        }
        float invX = 1.0F / sx;
        float invY = 1.0F / sy;
        float invZ = 1.0F / sz;
        float invCbrt = Mth.m_14199_(invX * invY * invZ);
        normal.scale(invCbrt * invX, invCbrt * invY, invCbrt * invZ);
    }

    public static float[] pack(int texOffX, int texOffY,
                               float x, float y, float z,
                               float width, float height, float depth,
                               float deltaX, float deltaY, float deltaZ,
                               boolean mirror, float texWidth, float texHeight) {
        float x2 = x + width;
        float y2 = y + height;
        float z2 = z + depth;
        x -= deltaX;
        y -= deltaY;
        z -= deltaZ;
        x2 += deltaX;
        y2 += deltaY;
        z2 += deltaZ;
        if (mirror) {
            float swap = x2;
            x2 = x;
            x = swap;
        }

        float[] geometry = new float[TOTAL_FLOATS];
        float x1s = x / 16.0F;
        float y1s = y / 16.0F;
        float z1s = z / 16.0F;
        float x2s = x2 / 16.0F;
        float y2s = y2 / 16.0F;
        float z2s = z2 / 16.0F;

        setCorner(geometry, 0, x1s, y1s, z1s);
        setCorner(geometry, 1, x2s, y1s, z1s);
        setCorner(geometry, 2, x2s, y2s, z1s);
        setCorner(geometry, 3, x1s, y2s, z1s);
        setCorner(geometry, 4, x1s, y1s, z2s);
        setCorner(geometry, 5, x2s, y1s, z2s);
        setCorner(geometry, 6, x2s, y2s, z2s);
        setCorner(geometry, 7, x1s, y2s, z2s);

        float f4 = (float) texOffX;
        float f5 = (float) texOffX + depth;
        float f6 = (float) texOffX + depth + width;
        float f7 = (float) texOffX + depth + width + width;
        float f8 = (float) texOffX + depth + width + depth;
        float f9 = (float) texOffX + depth + width + depth + width;
        float f10 = (float) texOffY;
        float f11 = (float) texOffY + depth;
        float f12 = (float) texOffY + depth + height;

        // Matches exact quads[0..5] layout in TabulaModelRenderUtils$ModelBox.<init>
        packFace(geometry, 0, 5, 1, 2, 6, f6, f11, f8, f12, texWidth, texHeight, mirror, 1.0F, 0.0F, 0.0F, mirror ? 2 : 1);
        packFace(geometry, 1, 0, 4, 7, 3, f4, f11, f5, f12, texWidth, texHeight, mirror, -1.0F, 0.0F, 0.0F, mirror ? 1 : 2);
        packFace(geometry, 2, 5, 4, 0, 1, f5, f10, f6, f11, texWidth, texHeight, mirror, 0.0F, -1.0F, 0.0F, 4);
        packFace(geometry, 3, 2, 3, 7, 6, f6, f11, f7, f10, texWidth, texHeight, mirror, 0.0F, 1.0F, 0.0F, 3);
        packFace(geometry, 4, 1, 0, 3, 2, f5, f11, f6, f12, texWidth, texHeight, mirror, 0.0F, 0.0F, -1.0F, 6);
        packFace(geometry, 5, 4, 5, 6, 7, f8, f11, f9, f12, texWidth, texHeight, mirror, 0.0F, 0.0F, 1.0F, 5);
        return geometry;
    }

    private static void setCorner(float[] geometry, int corner, float x, float y, float z) {
        int offset = corner * POSITION_COMPONENTS;
        geometry[offset] = x;
        geometry[offset + 1] = y;
        geometry[offset + 2] = z;
    }

    private static void packFace(float[] geometry, int faceIndex,
                                 int c0, int c1, int c2, int c3,
                                 float u1, float v1, float u2, float v2,
                                 float texWidth, float texHeight, boolean mirror,
                                 float nx, float ny, float nz, int normalAxis) {
        int base = CORNER_FLOATS + faceIndex * FACE_FLOATS;
        geometry[base] = mirror ? nx * -1.0F : nx;
        geometry[base + 1] = mirror ? ny * 1.0F : ny;
        geometry[base + 2] = mirror ? nz * 1.0F : nz;

        float du = 0.0F / texWidth;
        float dv = 0.0F / texHeight;
        float uRight = u2 / texWidth - du;
        float uLeft = u1 / texWidth + du;
        float vTop = v1 / texHeight + dv;
        float vBot = v2 / texHeight - dv;

        int indices;
        if (mirror) {
            indices = c3 | (c2 << 4) | (c1 << 8) | (c0 << 12) | (normalAxis << 16);
            geometry[base + 4] = uRight;
            geometry[base + 5] = vBot;
            geometry[base + 6] = uLeft;
            geometry[base + 7] = vBot;
            geometry[base + 8] = uLeft;
            geometry[base + 9] = vTop;
            geometry[base + 10] = uRight;
            geometry[base + 11] = vTop;
        } else {
            indices = c0 | (c1 << 4) | (c2 << 8) | (c3 << 12) | (normalAxis << 16);
            geometry[base + 4] = uRight;
            geometry[base + 5] = vTop;
            geometry[base + 6] = uLeft;
            geometry[base + 7] = vTop;
            geometry[base + 8] = uLeft;
            geometry[base + 9] = vBot;
            geometry[base + 10] = uRight;
            geometry[base + 11] = vBot;
        }
        geometry[base + 3] = Float.intBitsToFloat(indices);
    }

    public static boolean renderCubes(ObjectList<?> cubes,
                                      PoseStack.Pose pose, VertexConsumer consumer,
                                      int light, int overlay,
                                      float red, float green, float blue, float alpha) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        boolean shadersActive = OculusCompat.isShaderPackInUse();
        if (consumer instanceof VertexMultiConsumerDoubleAccess pair) {
            VertexConsumer first = pair.stannum$first();
            VertexConsumer second = pair.stannum$second();
            if (first != null && second != null) {
                if (shadersActive) {
                    ShaderEntityBufferAccess secondShader = shaderDirectTarget(second);
                    if (secondShader != null) {
                        VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                        long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                        if (renderIds >= 0L) {
                            return renderDualShaderCubes(cubes, pose,
                                    first, positionTexDirectTarget(first), isPositionTexConsumer(first),
                                    second, secondShader,
                                    entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                                    light, overlay, red, green, blue, alpha);
                        }
                    }
                    ShaderEntityBufferAccess firstShader = shaderDirectTarget(first);
                    if (firstShader != null) {
                        VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                        long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                        if (renderIds >= 0L) {
                            return renderDualFirstShaderCubes(cubes, pose,
                                    first, firstShader, second, isPositionTexConsumer(second),
                                    entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                                    light, overlay, red, green, blue, alpha);
                        }
                    }
                }
                return renderDualCubes(cubes, pose, first, isPositionTexConsumer(first),
                        second, directTarget(second), light, overlay, red, green, blue, alpha);
            }
        }
        if (shadersActive) {
            ShaderEntityBufferAccess shaderTarget = shaderDirectTarget(consumer);
            if (shaderTarget != null) {
                VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                if (renderIds >= 0L) {
                    return renderShaderCubes(cubes, pose, consumer, shaderTarget,
                            entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                            light, overlay, red, green, blue, alpha);
                }
            }
        }
        return renderCubes(cubes, pose, consumer, directTarget(consumer), light, overlay, red, green, blue, alpha);
    }

    static boolean renderShaderCubes(ObjectList<?> cubes,
                                     PoseStack.Pose pose, VertexConsumer consumer,
                                     ShaderEntityBufferAccess target, VertexFormat entityFormat,
                                     int entityAndBlockEntity, short itemId,
                                     int light, int overlay,
                                     float red, float green, float blue, float alpha) {
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            return true;
        }
        for (int i = 0; i < cubeCount; i++) {
            Object box = cubes.get(i);
            if (!(box instanceof Holder holder) || holder.stannum$packedGeometry() == null) {
                return false;
            }
        }

        boolean onRenderThread = RenderSystem.isOnRenderThread();
        CornerScratch scratch = onRenderThread ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            Matrix4f positionMatrix = pose.m_252922_();
            Matrix3f normalMatrix = pose.m_252943_();
            if (target != null && entityFormat != null) {
                int color = ColorABGR.pack(red, green, blue, alpha);
                int index = 0;
                while (index < cubeCount) {
                    int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                    int batchVertices = batchCubes * VERTICES_PER_CUBE;
                    boolean batchCommitted = false;
                    try {
                        long destination = target.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                        if (destination != 0) {
                            if (!tryWriteArenaShader56(cubes, index, batchCubes, batchVertices, positionMatrix,
                                    destination, color, overlay, light, entityAndBlockEntity, itemId)) {
                                for (int b = 0; b < batchCubes; b++) {
                                    float[] geometry = ((Holder) cubes.get(index + b)).stannum$packedGeometry();
                                    transformCorners(geometry, scratch, positionMatrix);
                                    destination = ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed,
                                            destination, color, overlay, light, entityAndBlockEntity, itemId);
                                }
                            }
                            target.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                            batchCommitted = true;
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderShaderCubes", failure);
                    }
                    if (!batchCommitted) {
                        for (int rem = index; rem < cubeCount; rem++) {
                            float[] geometry = ((Holder) cubes.get(rem)).stannum$packedGeometry();
                            renderConsumerCube(geometry, scratch, positionMatrix, normalMatrix, consumer,
                                    light, overlay, red, green, blue, alpha);
                        }
                        return true;
                    }
                    index += batchCubes;
                }
                return true;
            }

            for (int i = 0; i < cubeCount; i++) {
                float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
                renderConsumerCube(geometry, scratch, positionMatrix, normalMatrix, consumer,
                        light, overlay, red, green, blue, alpha);
            }
            return true;
        } finally {
            scratch.inUse = false;
        }
    }

    static boolean renderDualShaderCubes(ObjectList<?> cubes,
                                         PoseStack.Pose pose,
                                         VertexConsumer first, ShaderEntityBufferAccess firstPosTex,
                                         boolean firstPositionTex,
                                         VertexConsumer second, ShaderEntityBufferAccess secondTarget,
                                         VertexFormat entityFormat, int entityAndBlockEntity, short itemId,
                                         int light, int overlay,
                                         float red, float green, float blue, float alpha) {
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            return true;
        }
        for (int i = 0; i < cubeCount; i++) {
            Object box = cubes.get(i);
            if (!(box instanceof Holder holder) || holder.stannum$packedGeometry() == null) {
                return false;
            }
        }

        boolean onRenderThread = RenderSystem.isOnRenderThread();
        CornerScratch scratch = onRenderThread ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            Matrix4f positionMatrix = pose.m_252922_();
            Matrix3f normalMatrix = pose.m_252943_();
            int color = ColorABGR.pack(red, green, blue, alpha);
            int index = 0;

            ShaderEntityBufferAccess activeSecond = entityFormat != null ? secondTarget : null;
            if (firstPosTex != null && activeSecond != null && firstPosTex != activeSecond) {
                while (index < cubeCount) {
                    int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                    int batchVertices = batchCubes * VERTICES_PER_CUBE;
                    boolean firstReservedOnly = false;
                    boolean batchCommitted = false;
                    try {
                        long firstDest = firstPosTex.stannum$reserveQuads(
                                DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                        if (firstDest == 0) {
                            break;
                        }
                        long secondDest = activeSecond.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                        if (secondDest == 0) {
                            firstReservedOnly = true;
                        } else {
                            if (!tryWriteArenaShader56Foil(cubes, index, batchCubes, batchVertices, positionMatrix,
                                    secondDest, firstDest, color, overlay, light, entityAndBlockEntity, itemId)) {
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
                            activeSecond.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, batchVertices);
                            batchCommitted = true;
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderDualShaderCubes", failure);
                        activeSecond = null;
                        firstReservedOnly = true;
                    }
                    if (firstReservedOnly) {
                        // Neither buffer was committed for [index..cubeCount); fall back remaining cubes cleanly.
                        for (int rem = index; rem < cubeCount; rem++) {
                            float[] geometry = ((Holder) cubes.get(rem)).stannum$packedGeometry();
                            renderDualConsumerCube(geometry, scratch, positionMatrix, normalMatrix,
                                    first, firstPositionTex, second, light, overlay, red, green, blue, alpha);
                        }
                        return true;
                    }
                    if (!batchCommitted) {
                        break;
                    }
                    index += batchCubes;
                }
            }

            // Remaining cubes: emit first via consumer before reserving second to avoid holding a raw pointer across first.
            for (int i = index; i < cubeCount; i++) {
                float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
                transformCorners(geometry, scratch, positionMatrix);
                if (firstPositionTex) {
                    emitPositionTexPretransformed(geometry, scratch, first);
                } else {
                    emitConsumerPretransformed(geometry, scratch, normalMatrix, first,
                            light, overlay, red, green, blue, alpha);
                }
                boolean secondCommitted = false;
                if (activeSecond != null) {
                    try {
                        long secondDest = activeSecond.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                        if (secondDest != 0) {
                            ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed,
                                    secondDest, color, overlay, light, entityAndBlockEntity, itemId);
                            activeSecond.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                            secondCommitted = true;
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderDualShaderCubes.second", failure);
                        activeSecond = null;
                    }
                }
                if (!secondCommitted) {
                    emitConsumerPretransformed(geometry, scratch, normalMatrix, second,
                            light, overlay, red, green, blue, alpha);
                }
            }
            return true;
        } finally {
            scratch.inUse = false;
        }
    }

    static boolean renderDualFirstShaderCubes(ObjectList<?> cubes,
                                              PoseStack.Pose pose,
                                              VertexConsumer first, ShaderEntityBufferAccess firstTarget,
                                              VertexConsumer second, boolean secondPositionTex,
                                              VertexFormat entityFormat, int entityAndBlockEntity, short itemId,
                                              int light, int overlay,
                                              float red, float green, float blue, float alpha) {
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            return true;
        }
        for (int i = 0; i < cubeCount; i++) {
            Object box = cubes.get(i);
            if (!(box instanceof Holder holder) || holder.stannum$packedGeometry() == null) {
                return false;
            }
        }

        boolean onRenderThread = RenderSystem.isOnRenderThread();
        CornerScratch scratch = onRenderThread ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            Matrix4f positionMatrix = pose.m_252922_();
            Matrix3f normalMatrix = pose.m_252943_();
            int color = ColorABGR.pack(red, green, blue, alpha);
            ShaderEntityBufferAccess activeFirst = entityFormat != null ? firstTarget : null;
            for (int i = 0; i < cubeCount; i++) {
                float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
                transformCorners(geometry, scratch, positionMatrix);
                boolean firstCommitted = false;
                if (activeFirst != null) {
                    try {
                        long firstDest = activeFirst.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                        if (firstDest != 0) {
                            ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed,
                                    firstDest, color, overlay, light, entityAndBlockEntity, itemId);
                            activeFirst.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                            firstCommitted = true;
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderDualFirstShaderCubes", failure);
                        activeFirst = null;
                    }
                }
                if (!firstCommitted) {
                    emitConsumerPretransformed(geometry, scratch, normalMatrix, first,
                            light, overlay, red, green, blue, alpha);
                }
                if (secondPositionTex) {
                    emitPositionTexPretransformed(geometry, scratch, second);
                } else {
                    emitConsumerPretransformed(geometry, scratch, normalMatrix, second,
                            light, overlay, red, green, blue, alpha);
                }
            }
            return true;
        } finally {
            scratch.inUse = false;
        }
    }

    static boolean renderCubes(ObjectList<?> cubes,
                               PoseStack.Pose pose, VertexConsumer consumer, TacZModelBuffer target,
                               int light, int overlay,
                               float red, float green, float blue, float alpha) {
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            return true;
        }
        for (int i = 0; i < cubeCount; i++) {
            Object box = cubes.get(i);
            if (!(box instanceof Holder holder) || holder.stannum$packedGeometry() == null) {
                return false;
            }
        }

        boolean onRenderThread = RenderSystem.isOnRenderThread();
        CornerScratch scratch = onRenderThread ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            Matrix4f positionMatrix = pose.m_252922_();
            Matrix3f normalMatrix = pose.m_252943_();
            if (target != null) {
                boolean normalsPrepared = false;
                int color = ColorABGR.pack(red, green, blue, alpha);
                int index = 0;
                while (index < cubeCount) {
                    int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                    int batchVertices = batchCubes * VERTICES_PER_CUBE;
                    long destination = target.stannum$reserveModelVertices(batchVertices);
                    if (destination == 0) {
                        for (int rem = index; rem < cubeCount; rem++) {
                            float[] geometry = ((Holder) cubes.get(rem)).stannum$packedGeometry();
                            renderConsumerCube(geometry, scratch, positionMatrix, normalMatrix, consumer,
                                    light, overlay, red, green, blue, alpha);
                        }
                        return true;
                    }
                    if (!tryWriteArenaVanilla36(cubes, index, batchCubes, batchVertices, positionMatrix, normalMatrix,
                            destination, color, overlay, light)) {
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
            }

            for (int i = 0; i < cubeCount; i++) {
                float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
                renderConsumerCube(geometry, scratch, positionMatrix, normalMatrix, consumer,
                        light, overlay, red, green, blue, alpha);
            }
            return true;
        } finally {
            scratch.inUse = false;
        }
    }

    public static boolean renderDualCubes(ObjectList<?> cubes,
                                          PoseStack.Pose pose,
                                          VertexConsumer first, boolean firstPositionTex,
                                          VertexConsumer second, TacZModelBuffer secondTarget,
                                          int light, int overlay,
                                          float red, float green, float blue, float alpha) {
        int cubeCount = cubes.size();
        if (cubeCount == 0) {
            return true;
        }
        for (int i = 0; i < cubeCount; i++) {
            Object box = cubes.get(i);
            if (!(box instanceof Holder holder) || holder.stannum$packedGeometry() == null) {
                return false;
            }
        }

        boolean onRenderThread = RenderSystem.isOnRenderThread();
        CornerScratch scratch = onRenderThread ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            Matrix4f positionMatrix = pose.m_252922_();
            Matrix3f normalMatrix = pose.m_252943_();
            if (secondTarget != null) {
                ShaderEntityBufferAccess firstPosTex = firstPositionTex ? positionTexDirectTarget(first) : null;
                boolean canDualDirect = firstPosTex != null && (Object) firstPosTex != (Object) secondTarget;
                boolean normalsPrepared = false;
                int color = ColorABGR.pack(red, green, blue, alpha);
                int index = 0;
                while (index < cubeCount) {
                    int batchCubes = Math.min(MAX_BATCH_CUBES, cubeCount - index);
                    int batchVertices = batchCubes * VERTICES_PER_CUBE;
                    if (canDualDirect && NATIVE_ARENA_ENABLED && batchVertices >= MIN_ARENA_VANILLA_VERTICES
                            && NativeEntityArena.isAvailable()) {
                        long firstDest = firstPosTex.stannum$reserveQuads(
                                DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                        if (firstDest != 0) {
                            long secondDest = secondTarget.stannum$reserveModelVertices(batchVertices);
                            if (secondDest != 0 && tryWriteArenaVanilla36Foil(cubes, index, batchCubes, batchVertices,
                                    positionMatrix, normalMatrix, secondDest, firstDest, color, overlay, light)) {
                                firstPosTex.stannum$commitQuads(
                                        ShaderEntityQuadWriter.POSITION_TEX_STRIDE, batchVertices);
                                secondTarget.stannum$commitModelVertices(batchVertices);
                                index += batchCubes;
                                continue;
                            }
                            if (secondDest == 0) {
                                canDualDirect = false;
                            }
                        } else {
                            canDualDirect = false;
                        }
                    }
                    long destination = secondTarget.stannum$reserveModelVertices(batchVertices);
                    if (destination == 0) {
                        for (int rem = index; rem < cubeCount; rem++) {
                            float[] geometry = ((Holder) cubes.get(rem)).stannum$packedGeometry();
                            renderDualConsumerCube(geometry, scratch, positionMatrix, normalMatrix,
                                    first, firstPositionTex, second, light, overlay, red, green, blue, alpha);
                        }
                        return true;
                    }
                    if (!normalsPrepared) {
                        scratch.beginNormals(normalMatrix);
                        normalsPrepared = true;
                    }
                    for (int b = 0; b < batchCubes; b++) {
                        float[] geometry = ((Holder) cubes.get(index + b)).stannum$packedGeometry();
                        transformCorners(geometry, scratch, positionMatrix);
                        if (firstPositionTex) {
                            emitPositionTexPretransformed(geometry, scratch, first);
                        } else {
                            emitConsumerPretransformed(geometry, scratch, normalMatrix, first,
                                    light, overlay, red, green, blue, alpha);
                        }
                        destination = writeDirectPretransformedCube(geometry, scratch, normalMatrix,
                                destination, color, overlay, light);
                    }
                    secondTarget.stannum$commitModelVertices(batchVertices);
                    index += batchCubes;
                }
                return true;
            }

            for (int i = 0; i < cubeCount; i++) {
                float[] geometry = ((Holder) cubes.get(i)).stannum$packedGeometry();
                renderDualConsumerCube(geometry, scratch, positionMatrix, normalMatrix,
                        first, firstPositionTex, second, light, overlay, red, green, blue, alpha);
            }
            return true;
        } finally {
            scratch.inUse = false;
        }
    }

    public static void renderBox(float[] geometry, PoseStack.Pose pose, VertexConsumer consumer,
                                 TacZModelBuffer target, int light, int overlay,
                                 float red, float green, float blue, float alpha) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        CornerScratch scratch = RenderSystem.isOnRenderThread() ? DIRECT_SCRATCH : WORKER_SCRATCH.get();
        if (scratch.inUse) {
            scratch = new CornerScratch();
        }
        scratch.inUse = true;
        try {
            Matrix4f positionMatrix = pose.m_252922_();
            Matrix3f normalMatrix = pose.m_252943_();
            long destination = target == null ? 0 : target.stannum$reserveModelVertices(VERTICES_PER_CUBE);
            if (destination != 0) {
                int color = ColorABGR.pack(red, green, blue, alpha);
                if (!tryWriteSingleArenaVanilla36(geometry, positionMatrix, normalMatrix, destination,
                        color, overlay, light)) {
                    scratch.beginNormals(normalMatrix);
                    writeDirectCube(geometry, scratch, positionMatrix, normalMatrix, destination,
                            color, overlay, light);
                }
                target.stannum$commitModelVertices(VERTICES_PER_CUBE);
            } else if (consumer instanceof VertexMultiConsumerDoubleAccess pair
                    && pair.stannum$first() != null && pair.stannum$second() != null) {
                VertexConsumer first = pair.stannum$first();
                VertexConsumer second = pair.stannum$second();
                ShaderEntityBufferAccess secondShader = OculusCompat.isShaderPackInUse()
                        ? shaderDirectTarget(second) : null;
                VertexFormat entityFormat = secondShader != null ? OculusCompat.entityVertexFormat() : null;
                long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                if (secondShader != null && renderIds >= 0L) {
                    renderDualShaderBox(geometry, scratch, positionMatrix, normalMatrix,
                            first, positionTexDirectTarget(first), isPositionTexConsumer(first),
                            second, secondShader,
                            entityFormat, (int) renderIds, (short) (renderIds >>> 32),
                            light, overlay, red, green, blue, alpha);
                } else {
                    renderDualConsumerCube(geometry, scratch, positionMatrix, normalMatrix,
                            first, isPositionTexConsumer(first), second, light, overlay, red, green, blue, alpha);
                }
            } else {
                ShaderEntityBufferAccess shaderTarget = OculusCompat.isShaderPackInUse()
                        ? shaderDirectTarget(consumer) : null;
                VertexFormat entityFormat = shaderTarget != null ? OculusCompat.entityVertexFormat() : null;
                long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                if (shaderTarget != null && renderIds >= 0L) {
                    try {
                        long shaderDest = shaderTarget.stannum$reserveQuads(
                                entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                        if (shaderDest != 0) {
                            int color = ColorABGR.pack(red, green, blue, alpha);
                            if (!tryWriteSingleArenaShader56(geometry, positionMatrix, shaderDest, color, overlay, light,
                                    (int) renderIds, (short) (renderIds >>> 32))) {
                                transformCorners(geometry, scratch, positionMatrix);
                                ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed, shaderDest,
                                        color, overlay, light,
                                        (int) renderIds, (short) (renderIds >>> 32));
                            }
                            shaderTarget.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                            return;
                        }
                    } catch (Throwable failure) {
                        OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderBox", failure);
                    }
                }
                renderConsumerCube(geometry, scratch, positionMatrix, normalMatrix, consumer,
                        light, overlay, red, green, blue, alpha);
            }
        } finally {
            scratch.inUse = false;
        }
    }

    private static void renderDualShaderBox(float[] geometry, CornerScratch scratch,
                                            Matrix4f positionMatrix, Matrix3f normalMatrix,
                                            VertexConsumer first, ShaderEntityBufferAccess firstPosTex,
                                            boolean firstPositionTex,
                                            VertexConsumer second, ShaderEntityBufferAccess secondTarget,
                                            VertexFormat entityFormat, int entityAndBlockEntity, short itemId,
                                            int light, int overlay,
                                            float red, float green, float blue, float alpha) {
        int color = ColorABGR.pack(red, green, blue, alpha);
        ShaderEntityBufferAccess activeSecond = entityFormat != null ? secondTarget : null;
        if (firstPosTex != null && activeSecond != null && firstPosTex != activeSecond) {
            try {
                long firstDest = firstPosTex.stannum$reserveQuads(
                        DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, VERTICES_PER_CUBE);
                if (firstDest != 0) {
                    long secondDest = activeSecond.stannum$reserveQuads(
                            entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                    if (secondDest != 0) {
                        if (!tryWriteSingleArenaShader56Foil(geometry, positionMatrix, secondDest, firstDest,
                                color, overlay, light, entityAndBlockEntity, itemId)) {
                            transformCorners(geometry, scratch, positionMatrix);
                            ShaderEntityQuadWriter.writeCitadelPositionTexCube(geometry, scratch.transformed, firstDest);
                            ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed, secondDest,
                                    color, overlay, light, entityAndBlockEntity, itemId);
                        }
                        firstPosTex.stannum$commitQuads(ShaderEntityQuadWriter.POSITION_TEX_STRIDE, VERTICES_PER_CUBE);
                        activeSecond.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                        return;
                    }
                }
            } catch (Throwable failure) {
                OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderDualShaderBox", failure);
                activeSecond = null;
            }
        }
        transformCorners(geometry, scratch, positionMatrix);
        if (firstPositionTex) {
            emitPositionTexPretransformed(geometry, scratch, first);
        } else {
            emitConsumerPretransformed(geometry, scratch, normalMatrix, first,
                    light, overlay, red, green, blue, alpha);
        }
        if (activeSecond != null) {
            try {
                long secondDest = activeSecond.stannum$reserveQuads(
                        entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                if (secondDest != 0) {
                    ShaderEntityQuadWriter.writeCitadelCube(geometry, scratch.transformed, secondDest,
                            color, overlay, light, entityAndBlockEntity, itemId);
                    activeSecond.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, VERTICES_PER_CUBE);
                    return;
                }
            } catch (Throwable failure) {
                OculusCompat.tripShaderEntityDirect("PackedCitadelGeometry.renderDualShaderBox.second", failure);
            }
        }
        emitConsumerPretransformed(geometry, scratch, normalMatrix, second,
                light, overlay, red, green, blue, alpha);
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

    private static void emitPositionTexPretransformed(float[] geometry, CornerScratch scratch,
                                                      VertexConsumer consumer) {
        float[] transformed = scratch.transformed;
        for (int face = CORNER_FLOATS; face < TOTAL_FLOATS; face += FACE_FLOATS) {
            int indices = Float.floatToRawIntBits(geometry[face + 3]);
            int endUv = face + FACE_FLOATS;
            for (int uv = face + 4; uv < endUv; uv += 2) {
                int corner = (indices & 15) * POSITION_COMPONENTS;
                consumer.m_5483_(transformed[corner], transformed[corner + 1], transformed[corner + 2])
                        .m_7421_(geometry[uv], geometry[uv + 1])
                        .m_5752_();
                indices >>>= 4;
            }
        }
    }

    private static void emitConsumerPretransformed(float[] geometry, CornerScratch scratch,
                                                   Matrix3f normalMatrix, VertexConsumer consumer,
                                                   int light, int overlay,
                                                   float red, float green, float blue, float alpha) {
        float[] transformed = scratch.transformed;
        Vector3f normal = scratch.normal;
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

    private static void renderDualConsumerCube(float[] geometry, CornerScratch scratch,
                                               Matrix4f positionMatrix, Matrix3f normalMatrix,
                                               VertexConsumer first, boolean firstPositionTex,
                                               VertexConsumer second, int light, int overlay,
                                               float red, float green, float blue, float alpha) {
        transformCorners(geometry, scratch, positionMatrix);
        float[] transformed = scratch.transformed;
        Vector3f normal = scratch.normal;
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
                if (firstPositionTex) {
                    first.m_5483_(x, y, z).m_7421_(u, v).m_5752_();
                } else {
                    first.m_5954_(x, y, z, red, green, blue, alpha, u, v, overlay, light, nx, ny, nz);
                }
                second.m_5954_(x, y, z, red, green, blue, alpha, u, v, overlay, light, nx, ny, nz);
                indices >>>= 4;
            }
        }
    }

    private static void renderConsumerCube(float[] geometry, CornerScratch scratch,
                                           Matrix4f positionMatrix, Matrix3f normalMatrix,
                                           VertexConsumer consumer, int light, int overlay,
                                           float red, float green, float blue, float alpha) {
        transformCorners(geometry, scratch, positionMatrix);
        emitConsumerPretransformed(geometry, scratch, normalMatrix, consumer, light, overlay, red, green, blue, alpha);
    }

    public static boolean isPositionTexConsumer(VertexConsumer consumer) {
        if (!DIRECT_VERTICES
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED
                || consumer == null) {
            return false;
        }
        BufferBuilder buffer = OculusCompat.unwrapCleanBufferBuilder(consumer);
        return buffer != null
                && !OculusCompat.isExtendedBufferBuilder(buffer)
                && BufferFormatIntrospector.isCleanPositionTex(buffer);
    }

    private static ShaderEntityBufferAccess shaderDirectTarget(VertexConsumer consumer) {
        if (!DIRECT_VERTICES || !RenderSystem.isOnRenderThread()
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED
                || consumer == null) {
            return null;
        }
        return OculusCompat.resolveShaderEntityBuffer(consumer);
    }

    private static ShaderEntityBufferAccess positionTexDirectTarget(VertexConsumer consumer) {
        if (!DIRECT_VERTICES || !RenderSystem.isOnRenderThread()
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED
                || consumer == null) {
            return null;
        }
        return OculusCompat.resolvePositionTexBuffer(consumer);
    }

    private static TacZModelBuffer directTarget(VertexConsumer consumer) {
        if (!DIRECT_VERTICES || !RenderSystem.isOnRenderThread()
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED
                || consumer == null) {
            return null;
        }
        BufferBuilder buffer = OculusCompat.unwrapCleanBufferBuilder(consumer);
        if (buffer == null || OculusCompat.isExtendedBufferBuilder(buffer)) {
            return null;
        }
        return buffer instanceof TacZModelBuffer target ? target : null;
    }

    private static final class BufferFormatIntrospector {
        private static final Field FORMAT;
        private static final Field ELEMENT_INDEX;
        private static final Field BUILDING;
        private static final Field INDEX_ONLY;
        private static final Field DEFAULT_COLOR;

        static {
            Field format = null;
            Field elementIndex = null;
            Field building = null;
            Field indexOnly = null;
            Field defaultColor = null;
            try {
                format = BufferBuilder.class.getDeclaredField("f_85658_");
                format.setAccessible(true);
                elementIndex = BufferBuilder.class.getDeclaredField("f_85656_");
                elementIndex.setAccessible(true);
                building = BufferBuilder.class.getDeclaredField("f_85661_");
                building.setAccessible(true);
                indexOnly = BufferBuilder.class.getDeclaredField("f_166762_");
                indexOnly.setAccessible(true);
                defaultColor = DefaultedVertexConsumer.class.getDeclaredField("f_85824_");
                defaultColor.setAccessible(true);
            } catch (Throwable ignored) {
                format = null;
            }
            FORMAT = format;
            ELEMENT_INDEX = elementIndex;
            BUILDING = building;
            INDEX_ONLY = indexOnly;
            DEFAULT_COLOR = defaultColor;
        }

        static boolean isCleanPositionTex(BufferBuilder builder) {
            if (FORMAT == null) {
                return false;
            }
            try {
                return BUILDING.getBoolean(builder)
                        && !INDEX_ONLY.getBoolean(builder)
                        && !DEFAULT_COLOR.getBoolean(builder)
                        && ELEMENT_INDEX.getInt(builder) == 0
                        && FORMAT.get(builder) == DefaultVertexFormat.f_85817_;
            } catch (Throwable ignored) {
                return false;
            }
        }
    }

    static boolean sameNormalMatrix(Matrix3f a, Matrix3f b) {
        return Float.floatToRawIntBits(a.m00()) == Float.floatToRawIntBits(b.m00())
                && Float.floatToRawIntBits(a.m11()) == Float.floatToRawIntBits(b.m11())
                && Float.floatToRawIntBits(a.m22()) == Float.floatToRawIntBits(b.m22())
                && Float.floatToRawIntBits(a.m01()) == Float.floatToRawIntBits(b.m01())
                && Float.floatToRawIntBits(a.m02()) == Float.floatToRawIntBits(b.m02())
                && Float.floatToRawIntBits(a.m10()) == Float.floatToRawIntBits(b.m10())
                && Float.floatToRawIntBits(a.m12()) == Float.floatToRawIntBits(b.m12())
                && Float.floatToRawIntBits(a.m20()) == Float.floatToRawIntBits(b.m20())
                && Float.floatToRawIntBits(a.m21()) == Float.floatToRawIntBits(b.m21());
    }

    private static final class CornerScratch {
        private final float[] transformed = new float[CORNER_FLOATS];
        private final Vector4f position = new Vector4f();
        private final Vector3f normal = new Vector3f();
        private final Matrix3f lastNormalMatrix = new Matrix3f();
        private final int[] packedNormals = new int[FACES + 1];
        private int normalsValid;
        private boolean inUse;

        private void beginNormals(Matrix3f matrix) {
            if (!sameNormalMatrix(lastNormalMatrix, matrix)) {
                lastNormalMatrix.set(matrix);
                normalsValid = 0;
            }
        }

        private int packNormal(float[] geometry, int face, Matrix3f matrix, int axis) {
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

    // Persistent off-heap NativeEntityArena handle cache (weak identity keys, zero reverse strong refs).
    private static final ReferenceQueue<Object> ARENA_REF_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, ArenaChunkEntry> PART_ARENA_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ConcurrentHashMap<WeakIdentityKey, NativeEntityArena.GeometryHandle> SINGLE_ARENA_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ThreadLocal<ProbeKey> PROBE_KEY = ThreadLocal.withInitial(ProbeKey::new);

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

    /**
     * One-time lightweight MDO branch warmup so HotSpot C2 compiles both cache-hit and cache-miss
     * paths plus scaled/rotated transforms without emitting first-encounter {@code unstable_if}/{@code null_check}
     * uncommon traps when a new mob (e.g. dragon) enters the frustum. Zero JNI calls, zero cache pollution.
     */
    private static void warmProfilesOnce() {
        if (profilesWarmed) {
            return;
        }
        synchronized (PackedCitadelGeometry.class) {
            if (profilesWarmed) {
                return;
            }
            PoseStack scratchPose = new PoseStack();
            // 3 distinct Holder classes prevent monomorphic/bimorphic type-check traps across Citadel + Lionfish.
            Holder hA = new Holder() { @Override public float[] stannum$packedGeometry() { return WARM_MISS_SENTINEL; } };
            Holder hB = new Holder() { @Override public float[] stannum$packedGeometry() { return WARM_MISS_SENTINEL; } };
            Holder hC = new Holder() { @Override public float[] stannum$packedGeometry() { return WARM_MISS_SENTINEL; } };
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
                    translateAndRotateCore(scratchPose, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F);
                    unscaleForChildren(scratchPose, true, 1.0F, 1.0F, 1.0F);
                } else if (mode == 1) {
                    translateAndRotateCore(scratchPose, 1.0F, -2.0F, 3.0F, 0.1F, -0.2F, 0.3F, 2.5F, 2.5F, 2.5F);
                    unscaleForChildren(scratchPose, false, 2.5F, 2.5F, 2.5F);
                } else if (mode == 2) {
                    translateAndRotateCore(scratchPose, -1.0F, 0.5F, 0.0F, 0.0F, 0.4F, 0.0F, 1.5F, 0.75F, 2.0F);
                    unscaleForChildren(scratchPose, false, 1.5F, 0.75F, 2.0F);
                } else {
                    translateAndRotateCore(scratchPose, 0.0F, 1.0F, -1.0F, -0.3F, 0.0F, 0.5F, -1.0F, -1.0F, -1.0F);
                    unscaleForChildren(scratchPose, false, 1.0F, 1.0F, 1.0F);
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

    /** Clears cached persistent geometry handles (e.g. on resource reload or tests). */
    public static void clearNativeArenaCache() {
        PART_ARENA_CACHE.clear();
        SINGLE_ARENA_CACHE.clear();
        drainArenaQueue();
    }

    private static final class ArenaChunkEntry {
        final NativeEntityArena.GeometryHandle handle;
        final int startIndex;
        final int count;
        final int vertices;
        // Weak box-identity snapshot: ModelBox geometry is immutable after <init>, so comparing box
        // references avoids a polymorphic (Holder) cast/dispatch and eliminates C2 class_check deopts.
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
