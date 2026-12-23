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
import io.github.stannummc.stannum.resources.ShaderEntityQuadWriter;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.renderer.GeoRenderer;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-copy off-heap {@link NativeEntityArena} bridge for GeckoLib {@link GeoRenderer#renderCubesOfBone}.
 *
 * <p>Bakes each immutable {@link GeoBone}'s {@link GeoCube} list (pre-applying each cube's static
 * pivot translation and Z-Y-X local rotation) once into a persistent ABI 8
 * {@link NativeEntityArena.GeometryHandle} via {@link NativeEntityArena#uploadExpandedPart(float[], int)},
 * then emits the entire bone into 56B Iris Entity (+ optional 20B glint) or 36B Vanilla
 * {@code NEW_ENTITY} (+ optional 20B glint) in a single JNI call with zero per-vertex allocations.
 *
 * <p>Safety invariants:
 * <ul>
 *   <li>Only activates when the concrete {@link GeoRenderer} class inherits the default
 *       {@code renderCube} and {@code createVerticesOfQuad} methods from {@link GeoRenderer}.</li>
 *   <li>Only activates on direct {@link BufferBuilder} (or unwrapped {@code SodiumBufferBuilder})
 *       and standard dual-glint {@link VertexMultiConsumerDoubleAccess} consumers.</li>
 *   <li>In 36B non-shader mode, bones containing flat cubes ({@code size.x/y/z == 0}) seamlessly
 *       fall back to original GeckoLib rendering so {@code RenderUtils.fixInvertedFlatCube} keeps
 *       exact per-frame normal flipping. (In 56B Iris shader mode, Iris derives face normals from
 *       vertex positions, so all cubes are bit-exact.)</li>
 *   <li>Weak-identity cache keyed on {@link GeoBone} (never {@code GeoBone.equals}) with snapshot
 *       identity checks and zero reverse strong references.</li>
 * </ul>
 */
public final class PackedGeckoLibGeometry {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.geckolibNativeArena", "true"));
    private static final int MIN_ARENA_VERTICES = Integer.getInteger(
            "stannum.geckolibNativeArenaMinVertices", 4);
    private static final int MAX_ARENA_CACHE_ENTRIES = 16_384;
    private static final int MAX_QUADS_PER_BONE = 16_384;
    private static final int FLOATS_PER_EXPANDED_QUAD = 23;

    private static final boolean ACCELERATED_RENDERING_LOADED = isModLoaded("acceleratedrendering");
    private static final boolean OPTIFINE_INSTALLED = isClassPresent("net.optifine.Config");
    private static final boolean WARMUP_PROFILES = Boolean.parseBoolean(
            System.getProperty("stannum.warmupProfiles", "true"));

    private static volatile boolean circuitTripped;
    private static volatile boolean profilesWarmed = !WARMUP_PROFILES;
    private static volatile int warmSink;

    private static final ClassValue<Boolean> STANDARD_RENDERER = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                Method renderCube = type.getMethod("renderCube",
                        PoseStack.class, GeoCube.class, VertexConsumer.class,
                        int.class, int.class, float.class, float.class, float.class, float.class);
                if (renderCube.getDeclaringClass() != GeoRenderer.class) {
                    return Boolean.FALSE;
                }
                Method createVerts = type.getMethod("createVerticesOfQuad",
                        GeoQuad.class, Matrix4f.class, Vector3f.class, VertexConsumer.class,
                        int.class, int.class, float.class, float.class, float.class, float.class);
                return createVerts.getDeclaringClass() == GeoRenderer.class;
            } catch (Throwable ignored) {
                return Boolean.FALSE;
            }
        }
    };

    private static final ReferenceQueue<Object> ARENA_REF_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, BakedBoneEntry> BONE_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ThreadLocal<ProbeKey> PROBE_KEY = ThreadLocal.withInitial(ProbeKey::new);

    private PackedGeckoLibGeometry() {}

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
            Class.forName(className, false, PackedGeckoLibGeometry.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException ignored) {
            return false;
        }
    }

    public static boolean isStandardRenderer(GeoRenderer<?> renderer) {
        return renderer != null && Boolean.TRUE.equals(STANDARD_RENDERER.get(renderer.getClass()));
    }

    /**
     * Entry point called from {@link GeoRenderer#renderCubesOfBone} bytecode prefix.
     *
     * @return {@code true} if the bone was completely rendered (or hidden/empty); {@code false} to
     *         fall back to GeckoLib's original {@code renderCubesOfBone} loop.
     */
    public static boolean renderCubesOfBone(GeoRenderer<?> renderer, PoseStack poseStack, GeoBone bone,
                                            VertexConsumer consumer, int packedLight, int packedOverlay,
                                            float red, float green, float blue, float alpha) {
        if (!ENABLED || circuitTripped || renderer == null || poseStack == null || bone == null || consumer == null
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED || !NativeEntityArena.isAvailable()) {
            return false;
        }
        if (bone.isHidden()) {
            return true;
        }
        if (!Boolean.TRUE.equals(STANDARD_RENDERER.get(renderer.getClass()))) {
            return false;
        }
        List<GeoCube> cubes = bone.getCubes();
        if (cubes == null || cubes.isEmpty()) {
            return true;
        }
        try {
            boolean shadersActive = OculusCompat.isShaderPackInUse();
            if (consumer instanceof VertexMultiConsumerDoubleAccess pair) {
                VertexConsumer first = pair.stannum$first();
                VertexConsumer second = pair.stannum$second();
                if (first == null || second == null) {
                    return false;
                }
                ShaderEntityBufferAccess firstPosTex = positionTexDirectTarget(first);
                if (firstPosTex == null) {
                    return false;
                }
                if (shadersActive) {
                    ShaderEntityBufferAccess secondShader = shaderDirectTarget(second);
                    if (secondShader == null || firstPosTex == secondShader) {
                        return false;
                    }
                    VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                    long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                    if (renderIds < 0L) {
                        return false;
                    }
                    BakedBoneEntry entry = resolveReadyBone(bone, cubes);
                    return entry != null && (entry.quadCount == 0 || renderDualShaderBone(entry,
                            poseStack.m_85850_().m_252922_(), firstPosTex, secondShader, entityFormat,
                            (int) renderIds, (short) (renderIds >>> 32),
                            packedLight, packedOverlay, red, green, blue, alpha));
                }
                TacZModelBuffer secondModel = directModelTarget(second);
                if (secondModel == null || (Object) firstPosTex == (Object) secondModel) {
                    return false;
                }
                BakedBoneEntry entry = resolveReadyBone(bone, cubes);
                if (entry == null || entry.hasFlatCube && entry.quadCount != 0) {
                    return false;
                }
                PoseStack.Pose pose = poseStack.m_85850_();
                return entry.quadCount == 0 || renderDualVanillaBone(entry,
                        pose.m_252922_(), pose.m_252943_(), firstPosTex, secondModel,
                        packedLight, packedOverlay, red, green, blue, alpha);
            }

            if (shadersActive) {
                ShaderEntityBufferAccess shaderTarget = shaderDirectTarget(consumer);
                if (shaderTarget == null) {
                    return false;
                }
                VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                if (renderIds < 0L) {
                    return false;
                }
                BakedBoneEntry entry = resolveReadyBone(bone, cubes);
                return entry != null && (entry.quadCount == 0 || renderShaderBone(entry,
                        poseStack.m_85850_().m_252922_(), shaderTarget, entityFormat,
                        (int) renderIds, (short) (renderIds >>> 32),
                        packedLight, packedOverlay, red, green, blue, alpha));
            }

            TacZModelBuffer directTarget = directModelTarget(consumer);
            if (directTarget == null) {
                return false;
            }
            BakedBoneEntry entry = resolveReadyBone(bone, cubes);
            if (entry == null || entry.hasFlatCube && entry.quadCount != 0) {
                return false;
            }
            PoseStack.Pose pose = poseStack.m_85850_();
            return entry.quadCount == 0 || renderVanillaBone(entry,
                    pose.m_252922_(), pose.m_252943_(), directTarget,
                    packedLight, packedOverlay, red, green, blue, alpha);
        } catch (Throwable failure) {
            trip("PackedGeckoLibGeometry.renderCubesOfBone", failure);
            return false;
        }
    }

    private static BakedBoneEntry resolveReadyBone(GeoBone bone, List<GeoCube> cubes) {
        BakedBoneEntry entry = resolveBakedBone(bone, cubes);
        if (entry == null || !entry.supported || entry.quadCount != 0 && entry.vertexCount < MIN_ARENA_VERTICES) {
            return null;
        }
        return entry;
    }

    static boolean renderShaderBone(BakedBoneEntry entry, Matrix4f positionMatrix,
                                    ShaderEntityBufferAccess target, VertexFormat entityFormat,
                                    int entityAndBlockEntity, short itemId,
                                    int packedLight, int packedOverlay,
                                    float red, float green, float blue, float alpha) {
        int vertices = entry.vertexCount;
        long destination;
        try {
            destination = target.stannum$reserveQuads(
                    entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedGeckoLibGeometry.renderShaderBone", failure);
            return false;
        }
        if (destination == 0L) {
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        boolean ok = NativeEntityArena.writeShader56(entry.handle, positionMatrix, destination,
                vertices * ShaderEntityQuadWriter.ENTITY_STRIDE,
                color, packedOverlay, packedLight, entityAndBlockEntity, itemId);
        if (!ok) {
            return false;
        }
        target.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
        return true;
    }

    static boolean renderDualShaderBone(BakedBoneEntry entry, Matrix4f positionMatrix,
                                        ShaderEntityBufferAccess firstPosTex,
                                        ShaderEntityBufferAccess secondTarget, VertexFormat entityFormat,
                                        int entityAndBlockEntity, short itemId,
                                        int packedLight, int packedOverlay,
                                        float red, float green, float blue, float alpha) {
        int vertices = entry.vertexCount;
        long firstDest;
        long secondDest;
        try {
            firstDest = firstPosTex.stannum$reserveQuads(
                    DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, vertices);
            secondDest = firstDest == 0L ? 0L : secondTarget.stannum$reserveQuads(
                    entityFormat, ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedGeckoLibGeometry.renderDualShaderBone", failure);
            return false;
        }
        if (firstDest == 0L || secondDest == 0L) {
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        boolean ok = NativeEntityArena.writeShader56Foil(entry.handle, positionMatrix,
                secondDest, vertices * ShaderEntityQuadWriter.ENTITY_STRIDE,
                firstDest, vertices * ShaderEntityQuadWriter.POSITION_TEX_STRIDE,
                color, packedOverlay, packedLight, entityAndBlockEntity, itemId);
        if (!ok) {
            return false;
        }
        firstPosTex.stannum$commitQuads(ShaderEntityQuadWriter.POSITION_TEX_STRIDE, vertices);
        secondTarget.stannum$commitQuads(ShaderEntityQuadWriter.ENTITY_STRIDE, vertices);
        return true;
    }

    static boolean renderVanillaBone(BakedBoneEntry entry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                     TacZModelBuffer target,
                                     int packedLight, int packedOverlay,
                                     float red, float green, float blue, float alpha) {
        if (entry.hasFlatCube) {
            return false;
        }
        int vertices = entry.vertexCount;
        long destination = target.stannum$reserveModelVertices(vertices);
        if (destination == 0L) {
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        boolean ok = NativeEntityArena.writeVanilla36(entry.handle, positionMatrix, normalMatrix,
                destination, vertices * ModelVertex.STRIDE, color, packedOverlay, packedLight);
        if (!ok) {
            return false;
        }
        target.stannum$commitModelVertices(vertices);
        return true;
    }

    static boolean renderDualVanillaBone(BakedBoneEntry entry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                         ShaderEntityBufferAccess firstPosTex, TacZModelBuffer secondTarget,
                                         int packedLight, int packedOverlay,
                                         float red, float green, float blue, float alpha) {
        if (entry.hasFlatCube) {
            return false;
        }
        int vertices = entry.vertexCount;
        long firstDest;
        try {
            firstDest = firstPosTex.stannum$reserveQuads(
                    DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, vertices);
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedGeckoLibGeometry.renderDualVanillaBone", failure);
            return false;
        }
        long secondDest = firstDest == 0L ? 0L : secondTarget.stannum$reserveModelVertices(vertices);
        if (firstDest == 0L || secondDest == 0L) {
            return false;
        }
        int color = ColorABGR.pack(red, green, blue, alpha);
        boolean ok = NativeEntityArena.writeVanilla36Foil(entry.handle, positionMatrix, normalMatrix,
                secondDest, vertices * ModelVertex.STRIDE,
                firstDest, vertices * ShaderEntityQuadWriter.POSITION_TEX_STRIDE,
                color, packedOverlay, packedLight);
        if (!ok) {
            return false;
        }
        firstPosTex.stannum$commitQuads(ShaderEntityQuadWriter.POSITION_TEX_STRIDE, vertices);
        secondTarget.stannum$commitModelVertices(vertices);
        return true;
    }

    static BakedBoneEntry resolveBakedBone(GeoBone bone, List<GeoCube> cubes) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        return resolveBakedBoneCore(bone, cubes);
    }

    private static BakedBoneEntry resolveBakedBoneCore(GeoBone bone, List<GeoCube> cubes) {
        if (bone == null || cubes == null) {
            return null;
        }
        BakedBoneEntry cached = lookup(BONE_CACHE, bone);
        if (cached != null && cached.matches(cubes)) {
            return cached;
        }
        return bakeAndUploadBoneCold(bone, cubes);
    }

    private static BakedBoneEntry bakeAndUploadBoneCold(GeoBone bone, List<GeoCube> cubes) {
        if (cubes.isEmpty()) {
            return null;
        }
        drainArenaQueue();
        if (BONE_CACHE.size() >= MAX_ARENA_CACHE_ENTRIES) {
            return null;
        }
        BakedBoneEntry fresh = bakeBone(cubes);
        if (fresh == null) {
            return null;
        }
        BONE_CACHE.put(new WeakIdentityKey(bone, ARENA_REF_QUEUE), fresh);
        return fresh;
    }

    private static void warmProfilesOnce() {
        if (profilesWarmed) {
            return;
        }
        synchronized (PackedGeckoLibGeometry.class) {
            if (profilesWarmed) {
                return;
            }
            GeoBone warmBone = new GeoBone(null, "stannum_warm", Boolean.FALSE, null, Boolean.FALSE, Boolean.FALSE);
            List<GeoCube> emptyCubes = List.of();
            int sink = 0;
            for (int i = 0; i < 3000; i++) {
                if (resolveBakedBoneCore((i & 7) == 0 ? null : warmBone, emptyCubes) != null) {
                    sink++;
                }
            }
            warmSink = sink;
            profilesWarmed = true;
        }
    }

    static BakedBoneEntry bakeBone(List<GeoCube> cubes) {
        int cubeCount = cubes.size();
        GeoCube[] snapshot = new GeoCube[cubeCount];
        int totalQuads = 0;
        boolean hasFlatCube = false;

        for (int c = 0; c < cubeCount; c++) {
            GeoCube cube = cubes.get(c);
            if (cube == null) {
                return BakedBoneEntry.unsupported(cubes);
            }
            snapshot[c] = cube;
            Vec3 size = cube.size();
            if (size == null || size.m_7096_() == 0.0D || size.m_7098_() == 0.0D || size.m_7094_() == 0.0D) {
                hasFlatCube = true;
            }
            GeoQuad[] quads = cube.quads();
            if (quads == null) {
                continue;
            }
            for (GeoQuad quad : quads) {
                if (quad == null) {
                    continue;
                }
                GeoVertex[] verts = quad.vertices();
                if (verts == null || verts.length != 4 || quad.normal() == null) {
                    return BakedBoneEntry.unsupported(cubes);
                }
                for (int v = 0; v < 4; v++) {
                    if (verts[v] == null || verts[v].position() == null) {
                        return BakedBoneEntry.unsupported(cubes);
                    }
                }
                totalQuads++;
                if (totalQuads > MAX_QUADS_PER_BONE) {
                    return BakedBoneEntry.unsupported(cubes);
                }
            }
        }

        if (totalQuads == 0) {
            return new BakedBoneEntry(true, hasFlatCube, 0, 0, snapshot, null);
        }

        float[] quadData = new float[totalQuads * FLOATS_PER_EXPANDED_QUAD];
        Matrix4f cubePose = new Matrix4f();
        Matrix3f cubeNormal = new Matrix3f();
        Quaternionf q = new Quaternionf();
        Vector4f posTmp = new Vector4f();
        Vector3f normalTmp = new Vector3f();
        int out = 0;

        for (int c = 0; c < cubeCount; c++) {
            GeoCube cube = snapshot[c];
            GeoQuad[] quads = cube.quads();
            if (quads == null || quads.length == 0) {
                continue;
            }
            Vec3 pivot = cube.pivot();
            Vec3 rot = cube.rotation();
            boolean rotated = rot != null && (rot.m_7096_() != 0.0D || rot.m_7098_() != 0.0D || rot.m_7094_() != 0.0D);
            if (rotated) {
                double px = pivot != null ? pivot.m_7096_() : 0.0D;
                double py = pivot != null ? pivot.m_7098_() : 0.0D;
                double pz = pivot != null ? pivot.m_7094_() : 0.0D;
                float tx = (float) (px / 16.0D);
                float ty = (float) (py / 16.0D);
                float tz = (float) (pz / 16.0D);
                float ntx = (float) (-px / 16.0D);
                float nty = (float) (-py / 16.0D);
                float ntz = (float) (-pz / 16.0D);
                cubePose.identity();
                cubeNormal.identity();
                if (tx != 0.0F || ty != 0.0F || tz != 0.0F) {
                    cubePose.translate(tx, ty, tz);
                }
                if (rot.m_7094_() != 0.0D) {
                    q.rotationXYZ(0.0F, 0.0F, (float) rot.m_7094_());
                    cubePose.rotate(q);
                    cubeNormal.rotate(q);
                }
                if (rot.m_7098_() != 0.0D) {
                    q.rotationXYZ(0.0F, (float) rot.m_7098_(), 0.0F);
                    cubePose.rotate(q);
                    cubeNormal.rotate(q);
                }
                if (rot.m_7096_() != 0.0D) {
                    q.rotationXYZ((float) rot.m_7096_(), 0.0F, 0.0F);
                    cubePose.rotate(q);
                    cubeNormal.rotate(q);
                }
                if (ntx != 0.0F || nty != 0.0F || ntz != 0.0F) {
                    cubePose.translate(ntx, nty, ntz);
                }
            }

            for (GeoQuad quad : quads) {
                if (quad == null) {
                    continue;
                }
                Vector3f qn = quad.normal();
                if (rotated) {
                    normalTmp.set(qn);
                    cubeNormal.transform(normalTmp);
                    quadData[out++] = normalTmp.x();
                    quadData[out++] = normalTmp.y();
                    quadData[out++] = normalTmp.z();
                } else {
                    quadData[out++] = qn.x();
                    quadData[out++] = qn.y();
                    quadData[out++] = qn.z();
                }
                GeoVertex[] verts = quad.vertices();
                for (int v = 0; v < 4; v++) {
                    GeoVertex vert = verts[v];
                    Vector3f vp = vert.position();
                    if (rotated) {
                        posTmp.set(vp.x(), vp.y(), vp.z(), 1.0F);
                        cubePose.transform(posTmp);
                        quadData[out++] = posTmp.x();
                        quadData[out++] = posTmp.y();
                        quadData[out++] = posTmp.z();
                    } else {
                        quadData[out++] = vp.x();
                        quadData[out++] = vp.y();
                        quadData[out++] = vp.z();
                    }
                    quadData[out++] = vert.texU();
                    quadData[out++] = vert.texV();
                }
            }
        }

        int totalVertices = totalQuads * 4;
        NativeEntityArena.GeometryHandle handle = NativeEntityArena.uploadExpandedPart(quadData, totalQuads);
        if (handle == null || !handle.isValid() || handle.vertexCount() != totalVertices) {
            if (handle != null) {
                handle.close();
            }
            return null;
        }
        return new BakedBoneEntry(true, hasFlatCube, totalQuads, totalVertices, snapshot, handle);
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
            BONE_CACHE.remove(stale);
        }
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("geckolibNativeArena", site, failure);
        }
    }

    public static void clearNativeArenaCache() {
        BONE_CACHE.clear();
        drainArenaQueue();
    }

    static final class BakedBoneEntry {
        final boolean supported;
        final boolean hasFlatCube;
        final int quadCount;
        final int vertexCount;
        final GeoCube[] cubeSnapshot;
        final NativeEntityArena.GeometryHandle handle;

        BakedBoneEntry(boolean supported, boolean hasFlatCube, int quadCount, int vertexCount,
                       GeoCube[] cubeSnapshot, NativeEntityArena.GeometryHandle handle) {
            this.supported = supported;
            this.hasFlatCube = hasFlatCube;
            this.quadCount = quadCount;
            this.vertexCount = vertexCount;
            this.cubeSnapshot = cubeSnapshot;
            this.handle = handle;
        }

        static BakedBoneEntry unsupported(List<GeoCube> cubes) {
            int n = cubes.size();
            GeoCube[] snap = new GeoCube[n];
            for (int i = 0; i < n; i++) {
                snap[i] = cubes.get(i);
            }
            return new BakedBoneEntry(false, false, 0, 0, snap, null);
        }

        boolean matches(List<GeoCube> cubes) {
            if (cubes.size() != cubeSnapshot.length) {
                return false;
            }
            for (int i = 0; i < cubeSnapshot.length; i++) {
                if (cubes.get(i) != cubeSnapshot[i]) {
                    return false;
                }
            }
            if (!supported || quadCount == 0) {
                return true;
            }
            return handle != null && handle.isValid() && handle.vertexCount() == vertexCount;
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
