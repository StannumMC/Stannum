package io.github.stannummc.stannum.compat;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCube;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubeBox;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockCubePerFace;
import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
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
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-copy off-heap {@link NativeEntityArena} bridge for Touhou Little Maid / SimpleBedrockModel
 * {@link BedrockPart#compile(PoseStack.Pose, VertexConsumer, int, int, float, float, float, float)}.
 *
 * <p>Bakes each immutable {@link BedrockPart}'s cubes ({@link BedrockCubeBox},
 * {@link BedrockCubePerFace}, and their Embeddium/Sodium subclasses {@code SodiumBedrockCubeBox} /
 * {@code SodiumBedrockCubePerFace}) once into a persistent ABI 8 {@link NativeEntityArena.GeometryHandle}
 * via {@link NativeEntityArena#uploadExpandedPart(float[], int)}, then emits all quads for the part
 * into 56B Iris Entity (+ optional 20B glint) or 36B Vanilla {@code NEW_ENTITY} (+ optional 20B glint)
 * in a single AVX2+FMA JNI call — bypassing per-cube {@code MemoryStack}, {@code prepareVertices},
 * {@code NORMALS[]} setup, and Iris 36B->56B conversion.
 *
 * <p>Safety invariants:
 * <ul>
 *   <li>Only accepts exact {@link BedrockCubeBox}, {@link BedrockCubePerFace},
 *       {@code SodiumBedrockCubeBox}, and {@code SodiumBedrockCubePerFace} classes. Any custom
 *       {@link BedrockCube} implementation marks the part unsupported and falls back cleanly.</li>
 *   <li>Only activates on direct {@link BufferBuilder} (or unwrapped {@code SodiumBufferBuilder})
 *       and standard dual-glint {@link VertexMultiConsumerDoubleAccess} consumers. Non-direct
 *       consumers (such as {@code MaidChessGeometry.Recorder} or outline buffers) seamlessly return
 *       {@code false}.</li>
 *   <li>Weak-identity cache keyed on {@link BedrockPart} with cube-identity snapshot checks and zero
 *       reverse strong references.</li>
 *   <li>One-time MDO miss-branch warmup and cold upload separation prevent first-encounter C2
 *       uncommon traps when fairies/maids enter the frustum.</li>
 * </ul>
 */
public final class PackedMaidBedrockGeometry {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.maidNativeArena", "true"));
    private static final int MIN_ARENA_VERTICES = Integer.getInteger(
            "stannum.maidNativeArenaMinVertices", 4);
    private static final int MAX_ARENA_CACHE_ENTRIES = 16_384;
    private static final int MAX_QUADS_PER_PART = 16_384;
    private static final int FLOATS_PER_EXPANDED_QUAD = 23;
    private static final int FACES = 6;

    // Exact object-space face normals matching BedrockPart.NORMALS[0..5]:
    // 0: DOWN (0,-1,0), 1: UP (0,+1,0), 2: NORTH (0,0,-1), 3: SOUTH (0,0,+1), 4: WEST (-1,0,0), 5: EAST (+1,0,0)
    private static final float[] FACE_NX = { 0.0F,  0.0F,  0.0F,  0.0F, -1.0F,  1.0F };
    private static final float[] FACE_NY = {-1.0F,  1.0F,  0.0F,  0.0F,  0.0F,  0.0F };
    private static final float[] FACE_NZ = { 0.0F,  0.0F, -1.0F,  1.0F,  0.0F,  0.0F };

    private static final boolean ACCELERATED_RENDERING_LOADED = isModLoaded("acceleratedrendering");
    private static final boolean OPTIFINE_INSTALLED = isClassPresent("net.optifine.Config");
    private static final boolean WARMUP_PROFILES = Boolean.parseBoolean(
            System.getProperty("stannum.warmupProfiles", "true"));

    private static final Class<?> SODIUM_BOX_CLASS = findOptionalClass(
            "com.github.tartaricacid.simplebedrockmodel.client.compat.sodium.SodiumBedrockCubeBox");
    private static final Class<?> SODIUM_PER_FACE_CLASS = findOptionalClass(
            "com.github.tartaricacid.simplebedrockmodel.client.compat.sodium.SodiumBedrockCubePerFace");

    private static volatile boolean circuitTripped;
    private static volatile boolean profilesWarmed = !WARMUP_PROFILES;
    private static volatile int warmSink;

    private static final ReferenceQueue<Object> ARENA_REF_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, BakedPartEntry> PART_CACHE =
            new ConcurrentHashMap<>(256);
    private static final ThreadLocal<ProbeKey> PROBE_KEY = ThreadLocal.withInitial(ProbeKey::new);

    private PackedMaidBedrockGeometry() {}

    private static boolean isModLoaded(String modId) {
        try {
            ModList list = ModList.get();
            return list != null && list.isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isClassPresent(String className) {
        return findOptionalClass(className) != null;
    }

    private static Class<?> findOptionalClass(String className) {
        try {
            return Class.forName(className, false, PackedMaidBedrockGeometry.class.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    /**
     * Entry point called from the {@link BedrockPart#compile} bytecode prefix.
     *
     * @return {@code true} if the part was completely rendered (or has zero cubes/faces);
     *         {@code false} to fall back to the original {@link BedrockPart#compile} loop.
     */
    public static boolean compilePart(BedrockPart part, PoseStack.Pose pose, VertexConsumer consumer,
                                      int packedLight, int packedOverlay,
                                      float red, float green, float blue, float alpha) {
        if (!ENABLED || circuitTripped || part == null || pose == null || consumer == null
                || ACCELERATED_RENDERING_LOADED || OPTIFINE_INSTALLED
                || !CubeFields.AVAILABLE || !NativeEntityArena.isAvailable()) {
            return false;
        }
        ObjectList<BedrockCube> cubes = part.cubes;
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
                if (shadersActive) {
                    ShaderEntityBufferAccess firstPosTex = positionTexDirectTarget(first);
                    ShaderEntityBufferAccess secondShader = shaderDirectTarget(second);
                    if (firstPosTex == null || secondShader == null || firstPosTex == secondShader) {
                        return false;
                    }
                    VertexFormat entityFormat = OculusCompat.entityVertexFormat();
                    long renderIds = entityFormat != null ? OculusCompat.captureEntityRenderIds() : -1L;
                    if (renderIds < 0L) {
                        return false;
                    }
                    BakedPartEntry entry = resolveReadyPart(part, cubes);
                    if (entry == null) {
                        return false;
                    }
                    if (entry.quadCount == 0) {
                        return true;
                    }
                    return renderDualShaderPart(entry, pose.m_252922_(),
                            firstPosTex, secondShader, entityFormat,
                            (int) renderIds, (short) (renderIds >>> 32),
                            packedLight, packedOverlay, red, green, blue, alpha);
                }
                ShaderEntityBufferAccess firstPosTex = positionTexDirectTarget(first);
                TacZModelBuffer secondModel = directModelTarget(second);
                if (firstPosTex == null || secondModel == null || (Object) firstPosTex == (Object) secondModel) {
                    return false;
                }
                BakedPartEntry entry = resolveReadyPart(part, cubes);
                if (entry == null) {
                    return false;
                }
                if (entry.quadCount == 0) {
                    return true;
                }
                return renderDualVanillaPart(entry, pose.m_252922_(), pose.m_252943_(),
                        firstPosTex, secondModel, packedLight, packedOverlay, red, green, blue, alpha);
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
                BakedPartEntry entry = resolveReadyPart(part, cubes);
                if (entry == null) {
                    return false;
                }
                if (entry.quadCount == 0) {
                    return true;
                }
                return renderShaderPart(entry, pose.m_252922_(), shaderTarget, entityFormat,
                        (int) renderIds, (short) (renderIds >>> 32),
                        packedLight, packedOverlay, red, green, blue, alpha);
            }

            TacZModelBuffer directTarget = directModelTarget(consumer);
            if (directTarget == null) {
                return false;
            }
            BakedPartEntry entry = resolveReadyPart(part, cubes);
            if (entry == null) {
                return false;
            }
            if (entry.quadCount == 0) {
                return true;
            }
            return renderVanillaPart(entry, pose.m_252922_(), pose.m_252943_(), directTarget,
                    packedLight, packedOverlay, red, green, blue, alpha);
        } catch (Throwable failure) {
            trip("PackedMaidBedrockGeometry.compilePart", failure);
            return false;
        }
    }

    private static BakedPartEntry resolveReadyPart(BedrockPart part, ObjectList<BedrockCube> cubes) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        BakedPartEntry entry = resolveBakedPart(part, cubes);
        if (entry == null || !entry.supported) {
            return null;
        }
        if (entry.quadCount > 0 && entry.vertexCount < MIN_ARENA_VERTICES) {
            return null;
        }
        return entry;
    }

    static boolean renderShaderPart(BakedPartEntry entry, Matrix4f positionMatrix,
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
            OculusCompat.tripShaderEntityDirect("PackedMaidBedrockGeometry.renderShaderPart", failure);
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

    static boolean renderDualShaderPart(BakedPartEntry entry, Matrix4f positionMatrix,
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
            OculusCompat.tripShaderEntityDirect("PackedMaidBedrockGeometry.renderDualShaderPart", failure);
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

    static boolean renderVanillaPart(BakedPartEntry entry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                     TacZModelBuffer target,
                                     int packedLight, int packedOverlay,
                                     float red, float green, float blue, float alpha) {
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

    static boolean renderDualVanillaPart(BakedPartEntry entry, Matrix4f positionMatrix, Matrix3f normalMatrix,
                                         ShaderEntityBufferAccess firstPosTex, TacZModelBuffer secondTarget,
                                         int packedLight, int packedOverlay,
                                         float red, float green, float blue, float alpha) {
        int vertices = entry.vertexCount;
        long firstDest;
        try {
            firstDest = firstPosTex.stannum$reserveQuads(
                    DefaultVertexFormat.f_85817_, ShaderEntityQuadWriter.POSITION_TEX_STRIDE, vertices);
        } catch (Throwable failure) {
            OculusCompat.tripShaderEntityDirect("PackedMaidBedrockGeometry.renderDualVanillaPart", failure);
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

    static BakedPartEntry resolveBakedPart(BedrockPart part, ObjectList<BedrockCube> cubes) {
        if (!profilesWarmed) {
            warmProfilesOnce();
        }
        return resolveBakedPartCore(part, cubes);
    }

    private static BakedPartEntry resolveBakedPartCore(BedrockPart part, ObjectList<BedrockCube> cubes) {
        if (part == null || cubes == null) {
            return null;
        }
        BakedPartEntry cached = lookup(PART_CACHE, part);
        if (cached != null && cached.matches(cubes)) {
            return cached;
        }
        return bakeAndUploadPartCold(part, cubes);
    }

    private static BakedPartEntry bakeAndUploadPartCold(BedrockPart part, ObjectList<BedrockCube> cubes) {
        if (cubes.isEmpty()) {
            return null;
        }
        drainArenaQueue();
        if (PART_CACHE.size() >= MAX_ARENA_CACHE_ENTRIES) {
            return null;
        }
        BakedPartEntry fresh = bakePart(cubes);
        if (fresh == null) {
            return null;
        }
        PART_CACHE.put(new WeakIdentityKey(part, ARENA_REF_QUEUE), fresh);
        return fresh;
    }

    static BakedPartEntry bakePart(ObjectList<BedrockCube> cubes) {
        if (!CubeFields.AVAILABLE) {
            return null;
        }
        int cubeCount = cubes.size();
        BedrockCube[] snapshot = new BedrockCube[cubeCount];
        int totalQuads = 0;

        try {
            for (int c = 0; c < cubeCount; c++) {
                BedrockCube cube = cubes.get(c);
                if (cube == null) {
                    return BakedPartEntry.unsupported(cubes);
                }
                snapshot[c] = cube;
                Class<?> cls = cube.getClass();
                if (isSupportedBoxClass(cls)) {
                    float[] uvs = (float[]) CubeFields.BOX_UVS.get(cube);
                    int[][] uvOrder = (int[][]) CubeFields.BOX_UV_ORDER.get(cube);
                    if (uvs == null || uvs.length < 9 || uvOrder == null || uvOrder.length != FACES) {
                        return BakedPartEntry.unsupported(cubes);
                    }
                    for (int f = 0; f < FACES; f++) {
                        int[] uo = uvOrder[f];
                        if (uo == null || uo.length < 4) {
                            return BakedPartEntry.unsupported(cubes);
                        }
                        for (int k = 0; k < 4; k++) {
                            if (uo[k] < 0 || uo[k] >= uvs.length) {
                                return BakedPartEntry.unsupported(cubes);
                            }
                        }
                    }
                    totalQuads += FACES;
                } else if (isSupportedPerFaceClass(cls)) {
                    float[][] uvs = (float[][]) CubeFields.PF_UVS.get(cube);
                    if (uvs == null || uvs.length != FACES) {
                        return BakedPartEntry.unsupported(cubes);
                    }
                    int emptyMask = CubeFields.PF_EMPTY_MASK.getInt(cube);
                    for (int f = 0; f < FACES; f++) {
                        if ((emptyMask & (1 << f)) != 0) {
                            continue;
                        }
                        if (uvs[f] == null || uvs[f].length < 8) {
                            return BakedPartEntry.unsupported(cubes);
                        }
                        totalQuads++;
                    }
                } else {
                    return BakedPartEntry.unsupported(cubes);
                }
                if (totalQuads > MAX_QUADS_PER_PART) {
                    return BakedPartEntry.unsupported(cubes);
                }
            }

            if (totalQuads == 0) {
                return new BakedPartEntry(true, 0, 0, snapshot, null);
            }

            int[][] vertexOrder = BedrockCube.VERTEX_ORDER;
            if (vertexOrder == null || vertexOrder.length != FACES) {
                return BakedPartEntry.unsupported(cubes);
            }

            float[] quadData = new float[totalQuads * FLOATS_PER_EXPANDED_QUAD];
            float[] cx = new float[8];
            float[] cy = new float[8];
            float[] cz = new float[8];
            int out = 0;

            for (int c = 0; c < cubeCount; c++) {
                BedrockCube cube = snapshot[c];
                Class<?> cls = cube.getClass();
                if (isSupportedBoxClass(cls)) {
                    float x = CubeFields.BOX_X.getFloat(cube);
                    float y = CubeFields.BOX_Y.getFloat(cube);
                    float z = CubeFields.BOX_Z.getFloat(cube);
                    float w = CubeFields.BOX_WIDTH.getFloat(cube);
                    float h = CubeFields.BOX_HEIGHT.getFloat(cube);
                    float d = CubeFields.BOX_DEPTH.getFloat(cube);
                    fillCorners(cx, cy, cz, x, y, z, w, h, d);
                    float[] uvs = (float[]) CubeFields.BOX_UVS.get(cube);
                    int[][] uvOrder = (int[][]) CubeFields.BOX_UV_ORDER.get(cube);
                    for (int f = 0; f < FACES; f++) {
                        int[] vo = vertexOrder[f];
                        int[] uo = uvOrder[f];
                        quadData[out++] = FACE_NX[f];
                        quadData[out++] = FACE_NY[f];
                        quadData[out++] = FACE_NZ[f];

                        int v0 = vo[0];
                        quadData[out++] = cx[v0];
                        quadData[out++] = cy[v0];
                        quadData[out++] = cz[v0];
                        quadData[out++] = uvs[uo[1]];
                        quadData[out++] = uvs[uo[2]];

                        int v1 = vo[1];
                        quadData[out++] = cx[v1];
                        quadData[out++] = cy[v1];
                        quadData[out++] = cz[v1];
                        quadData[out++] = uvs[uo[0]];
                        quadData[out++] = uvs[uo[2]];

                        int v2 = vo[2];
                        quadData[out++] = cx[v2];
                        quadData[out++] = cy[v2];
                        quadData[out++] = cz[v2];
                        quadData[out++] = uvs[uo[0]];
                        quadData[out++] = uvs[uo[3]];

                        int v3 = vo[3];
                        quadData[out++] = cx[v3];
                        quadData[out++] = cy[v3];
                        quadData[out++] = cz[v3];
                        quadData[out++] = uvs[uo[1]];
                        quadData[out++] = uvs[uo[3]];
                    }
                } else {
                    float x = CubeFields.PF_X.getFloat(cube);
                    float y = CubeFields.PF_Y.getFloat(cube);
                    float z = CubeFields.PF_Z.getFloat(cube);
                    float w = CubeFields.PF_WIDTH.getFloat(cube);
                    float h = CubeFields.PF_HEIGHT.getFloat(cube);
                    float d = CubeFields.PF_DEPTH.getFloat(cube);
                    fillCorners(cx, cy, cz, x, y, z, w, h, d);
                    float[][] uvs = (float[][]) CubeFields.PF_UVS.get(cube);
                    int emptyMask = CubeFields.PF_EMPTY_MASK.getInt(cube);
                    for (int f = 0; f < FACES; f++) {
                        if ((emptyMask & (1 << f)) != 0) {
                            continue;
                        }
                        int[] vo = vertexOrder[f];
                        float[] fu = uvs[f];
                        quadData[out++] = FACE_NX[f];
                        quadData[out++] = FACE_NY[f];
                        quadData[out++] = FACE_NZ[f];

                        int v0 = vo[0];
                        quadData[out++] = cx[v0];
                        quadData[out++] = cy[v0];
                        quadData[out++] = cz[v0];
                        quadData[out++] = fu[0];
                        quadData[out++] = fu[1];

                        int v1 = vo[1];
                        quadData[out++] = cx[v1];
                        quadData[out++] = cy[v1];
                        quadData[out++] = cz[v1];
                        quadData[out++] = fu[2];
                        quadData[out++] = fu[3];

                        int v2 = vo[2];
                        quadData[out++] = cx[v2];
                        quadData[out++] = cy[v2];
                        quadData[out++] = cz[v2];
                        quadData[out++] = fu[4];
                        quadData[out++] = fu[5];

                        int v3 = vo[3];
                        quadData[out++] = cx[v3];
                        quadData[out++] = cy[v3];
                        quadData[out++] = cz[v3];
                        quadData[out++] = fu[6];
                        quadData[out++] = fu[7];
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
            return new BakedPartEntry(true, totalQuads, totalVertices, snapshot, handle);
        } catch (Throwable failure) {
            trip("PackedMaidBedrockGeometry.bakePart", failure);
            return null;
        }
    }

    private static void fillCorners(float[] cx, float[] cy, float[] cz,
                                    float x, float y, float z,
                                    float width, float height, float depth) {
        float x2 = x + width;
        float y2 = y + height;
        float z2 = z + depth;
        cx[0] = x;  cy[0] = y;  cz[0] = z;
        cx[1] = x2; cy[1] = y;  cz[1] = z;
        cx[2] = x2; cy[2] = y2; cz[2] = z;
        cx[3] = x;  cy[3] = y2; cz[3] = z;
        cx[4] = x;  cy[4] = y;  cz[4] = z2;
        cx[5] = x2; cy[5] = y;  cz[5] = z2;
        cx[6] = x2; cy[6] = y2; cz[6] = z2;
        cx[7] = x;  cy[7] = y2; cz[7] = z2;
    }

    private static boolean isSupportedBoxClass(Class<?> cls) {
        return cls == BedrockCubeBox.class || (SODIUM_BOX_CLASS != null && cls == SODIUM_BOX_CLASS);
    }

    private static boolean isSupportedPerFaceClass(Class<?> cls) {
        return cls == BedrockCubePerFace.class || (SODIUM_PER_FACE_CLASS != null && cls == SODIUM_PER_FACE_CLASS);
    }

    private static void warmProfilesOnce() {
        if (profilesWarmed) {
            return;
        }
        synchronized (PackedMaidBedrockGeometry.class) {
            if (profilesWarmed) {
                return;
            }
            BedrockPart warmPart = new BedrockPart();
            int sink = 0;
            for (int i = 0; i < 3000; i++) {
                if (resolveBakedPartCore((i & 7) == 0 ? null : warmPart, warmPart.cubes) != null) {
                    sink++;
                }
            }
            warmSink = sink;
            profilesWarmed = true;
        }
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
            PART_CACHE.remove(stale);
        }
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("maidNativeArena", site, failure);
        }
    }

    /** Clears cached persistent geometry handles (e.g. on resource reload or tests). */
    public static void clearNativeArenaCache() {
        PART_CACHE.clear();
        drainArenaQueue();
    }

    private static final class CubeFields {
        static final Field BOX_X;
        static final Field BOX_Y;
        static final Field BOX_Z;
        static final Field BOX_WIDTH;
        static final Field BOX_HEIGHT;
        static final Field BOX_DEPTH;
        static final Field BOX_UVS;
        static final Field BOX_UV_ORDER;

        static final Field PF_X;
        static final Field PF_Y;
        static final Field PF_Z;
        static final Field PF_WIDTH;
        static final Field PF_HEIGHT;
        static final Field PF_DEPTH;
        static final Field PF_UVS;
        static final Field PF_EMPTY_MASK;

        static final boolean AVAILABLE;

        static {
            Field boxX = null, boxY = null, boxZ = null, boxW = null, boxH = null, boxD = null;
            Field boxUvs = null, boxUvOrder = null;
            Field pfX = null, pfY = null, pfZ = null, pfW = null, pfH = null, pfD = null;
            Field pfUvs = null, pfEmptyMask = null;
            boolean ok = false;
            try {
                boxX = accessible(BedrockCubeBox.class, "x");
                boxY = accessible(BedrockCubeBox.class, "y");
                boxZ = accessible(BedrockCubeBox.class, "z");
                boxW = accessible(BedrockCubeBox.class, "width");
                boxH = accessible(BedrockCubeBox.class, "height");
                boxD = accessible(BedrockCubeBox.class, "depth");
                boxUvs = accessible(BedrockCubeBox.class, "uvs");
                boxUvOrder = accessible(BedrockCubeBox.class, "uvOrder");

                pfX = accessible(BedrockCubePerFace.class, "x");
                pfY = accessible(BedrockCubePerFace.class, "y");
                pfZ = accessible(BedrockCubePerFace.class, "z");
                pfW = accessible(BedrockCubePerFace.class, "width");
                pfH = accessible(BedrockCubePerFace.class, "height");
                pfD = accessible(BedrockCubePerFace.class, "depth");
                pfUvs = accessible(BedrockCubePerFace.class, "uvs");
                pfEmptyMask = accessible(BedrockCubePerFace.class, "emptyFacesMask");
                ok = true;
            } catch (Throwable ignored) {
                ok = false;
            }
            BOX_X = boxX;
            BOX_Y = boxY;
            BOX_Z = boxZ;
            BOX_WIDTH = boxW;
            BOX_HEIGHT = boxH;
            BOX_DEPTH = boxD;
            BOX_UVS = boxUvs;
            BOX_UV_ORDER = boxUvOrder;

            PF_X = pfX;
            PF_Y = pfY;
            PF_Z = pfZ;
            PF_WIDTH = pfW;
            PF_HEIGHT = pfH;
            PF_DEPTH = pfD;
            PF_UVS = pfUvs;
            PF_EMPTY_MASK = pfEmptyMask;

            AVAILABLE = ok;
        }

        private static Field accessible(Class<?> owner, String name) throws NoSuchFieldException {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        }
    }

    static final class BakedPartEntry {
        final boolean supported;
        final int quadCount;
        final int vertexCount;
        final BedrockCube[] cubeSnapshot;
        final NativeEntityArena.GeometryHandle handle;

        BakedPartEntry(boolean supported, int quadCount, int vertexCount,
                       BedrockCube[] cubeSnapshot, NativeEntityArena.GeometryHandle handle) {
            this.supported = supported;
            this.quadCount = quadCount;
            this.vertexCount = vertexCount;
            this.cubeSnapshot = cubeSnapshot;
            this.handle = handle;
        }

        static BakedPartEntry unsupported(ObjectList<BedrockCube> cubes) {
            int n = cubes.size();
            BedrockCube[] snap = new BedrockCube[n];
            for (int i = 0; i < n; i++) {
                snap[i] = cubes.get(i);
            }
            return new BakedPartEntry(false, 0, 0, snap, null);
        }

        boolean matches(ObjectList<BedrockCube> cubes) {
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
