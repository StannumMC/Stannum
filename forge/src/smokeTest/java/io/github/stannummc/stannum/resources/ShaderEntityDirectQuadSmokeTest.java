package io.github.stannummc.stannum.resources;

import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils;
import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockCubePerFace;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import com.tacz.guns.client.model.bedrock.BedrockVertex;
import com.tacz.guns.client.resource.pojo.model.FaceItem;
import com.tacz.guns.client.resource.pojo.model.FaceUVsItem;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;
import io.github.stannummc.stannum.compat.oculus.OculusCompat;
import io.github.stannummc.stannum.compat.tacz.TacZDirectVertices;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.irisshaders.iris.vertices.BufferBuilderPolygonView;
import net.irisshaders.iris.vertices.NormI8;
import net.irisshaders.iris.vertices.NormalHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Offline byte-for-byte parity, fallback safety, shaderpack-transition, and {@link BytecodeProbe}
 * verification suite for the 56-byte {@code IrisVertexFormats.ENTITY} direct quad writer.
 */
public final class ShaderEntityDirectQuadSmokeTest {
    private static final int ENTITY_STRIDE = 56;
    private static final int POSITION_TEX_STRIDE = 20;

    // Offline exact equivalents of IrisVertexFormats constants (since vanilla VertexFormatElement.<init>
    // rejects non-zero GENERIC indices without MixinVertexFormatElement applied at runtime).
    private static VertexFormatElement ENTITY_ID_ELEMENT;
    private static VertexFormatElement MID_TEXTURE_ELEMENT;
    private static VertexFormatElement TANGENT_ELEMENT;
    private static VertexFormatElement PADDING_SHORT;
    private static VertexFormat ENTITY_FORMAT;
    private static VertexFormat TERRAIN_FORMAT;
    private static VertexFormat GLYPH_FORMAT;

    public static void main(String[] args) throws Exception {
        if ("checkDisabledFlag".equals(args.length > 0 ? args[0] : "")) {
            check(!OculusCompat.SHADER_ENTITY_DIRECT_ENABLED,
                    "Expected SHADER_ENTITY_DIRECT_ENABLED=false when -Dstannum.shaderEntityDirectQuads=false");
            check(!OculusCompat.isShaderEntityDirectAvailable(),
                    "Expected isShaderEntityDirectAvailable()=false when disabled via system property");
            System.out.println("PASS: -Dstannum.shaderEntityDirectQuads=false cleanly disables shader direct quads.");
            return;
        }

        initOfflineIrisFormats();
        verifyEntityLayoutValidation();
        verifyBytecodeProbeContracts();
        int mathQuads = verifyRawQuadMathAgainstMekalus();
        int citadelVertices = verifyCitadelShaderParityAndDualStreams();
        int taczVertices = verifyTacZShaderParityAndPerFaceCubes();
        verifyReservePreconditionsAndTransitions();
        int faultCheckedVertices = verifyFaultInjectionAndCircuitBreaker();

        System.out.println("PASS: 56B IrisVertexFormats.ENTITY direct quad writer verified byte-for-byte: "
                + mathQuads + " raw/edge quads, "
                + citadelVertices + " Citadel vertices (single + dual + fallback), "
                + taczVertices + " TacZ vertices (shared + per-face 0..6 + expanded + mixed + dual), "
                + faultCheckedVertices + " fault-injected mid-batch fallback vertices, "
                + "plus real Mekalus BytecodeProbe, wrapper rejection, shaderpack-switch & circuit-breaker checks.");
    }

    private static void initOfflineIrisFormats() throws Exception {
        ENTITY_ID_ELEMENT = createFormatElement(11, VertexFormatElement.Type.USHORT, VertexFormatElement.Usage.UV, 3);
        MID_TEXTURE_ELEMENT = createFormatElement(12, VertexFormatElement.Type.FLOAT, VertexFormatElement.Usage.GENERIC, 2);
        TANGENT_ELEMENT = createFormatElement(13, VertexFormatElement.Type.BYTE, VertexFormatElement.Usage.GENERIC, 4);
        VertexFormatElement entityBlockEl = createFormatElement(11, VertexFormatElement.Type.SHORT, VertexFormatElement.Usage.GENERIC, 2);
        VertexFormatElement midBlockEl = createFormatElement(14, VertexFormatElement.Type.BYTE, VertexFormatElement.Usage.GENERIC, 3);
        PADDING_SHORT = createFormatElement(1, VertexFormatElement.Type.SHORT, VertexFormatElement.Usage.PADDING, 1);

        ENTITY_FORMAT = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
                .put("Position", DefaultVertexFormat.f_85804_)
                .put("Color", DefaultVertexFormat.f_85805_)
                .put("UV0", DefaultVertexFormat.f_85806_)
                .put("UV1", DefaultVertexFormat.f_85807_)
                .put("UV2", DefaultVertexFormat.f_85808_)
                .put("Normal", DefaultVertexFormat.f_85809_)
                .put("Padding", DefaultVertexFormat.f_85810_)
                .put("iris_Entity", ENTITY_ID_ELEMENT)
                .put("mc_midTexCoord", MID_TEXTURE_ELEMENT)
                .put("at_tangent", TANGENT_ELEMENT)
                .put("Padding2", PADDING_SHORT)
                .build());
        TERRAIN_FORMAT = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
                .put("Position", DefaultVertexFormat.f_85804_)
                .put("Color", DefaultVertexFormat.f_85805_)
                .put("UV0", DefaultVertexFormat.f_85806_)
                .put("UV2", DefaultVertexFormat.f_85808_)
                .put("Normal", DefaultVertexFormat.f_85809_)
                .put("Padding", DefaultVertexFormat.f_85810_)
                .put("mc_Entity", entityBlockEl)
                .put("mc_midTexCoord", MID_TEXTURE_ELEMENT)
                .put("at_tangent", TANGENT_ELEMENT)
                .put("at_midBlock", midBlockEl)
                .put("Padding2", DefaultVertexFormat.f_85810_)
                .build());
        GLYPH_FORMAT = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
                .put("Position", DefaultVertexFormat.f_85804_)
                .put("Color", DefaultVertexFormat.f_85805_)
                .put("UV0", DefaultVertexFormat.f_85806_)
                .put("UV2", DefaultVertexFormat.f_85808_)
                .put("Normal", DefaultVertexFormat.f_85809_)
                .put("Padding", DefaultVertexFormat.f_85810_)
                .put("iris_Entity", ENTITY_ID_ELEMENT)
                .put("mc_midTexCoord", MID_TEXTURE_ELEMENT)
                .put("at_tangent", TANGENT_ELEMENT)
                .put("Padding2", PADDING_SHORT)
                .build());
    }

    private static VertexFormatElement createFormatElement(int index,
                                                           VertexFormatElement.Type type,
                                                           VertexFormatElement.Usage usage,
                                                           int count) throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Method allocateInstance = unsafeClass.getMethod("allocateInstance", Class.class);
        VertexFormatElement el = (VertexFormatElement) allocateInstance.invoke(unsafe, VertexFormatElement.class);
        setField(VertexFormatElement.class, el, "f_86030_", type);
        setField(VertexFormatElement.class, el, "f_86031_", usage);
        setField(VertexFormatElement.class, el, "f_86032_", index);
        setField(VertexFormatElement.class, el, "f_86033_", count);
        setField(VertexFormatElement.class, el, "f_86034_", type.m_86074_() * count);
        return el;
    }

    private static void setField(Class<?> cls, Object target, String name, Object value) throws Exception {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static void verifyEntityLayoutValidation() {
        check(OculusCompat.matchesEntityLayout(
                        ENTITY_FORMAT,
                        ENTITY_ID_ELEMENT,
                        MID_TEXTURE_ELEMENT,
                        TANGENT_ELEMENT),
                "Exact 56B ENTITY_FORMAT layout must match");
        check(!OculusCompat.matchesEntityLayout(
                        TERRAIN_FORMAT,
                        ENTITY_ID_ELEMENT,
                        MID_TEXTURE_ELEMENT,
                        TANGENT_ELEMENT),
                "TERRAIN_FORMAT must NOT match entity layout");
        check(!OculusCompat.matchesEntityLayout(
                        GLYPH_FORMAT,
                        ENTITY_ID_ELEMENT,
                        MID_TEXTURE_ELEMENT,
                        TANGENT_ELEMENT),
                "GLYPH_FORMAT must NOT match entity layout");
        check(!OculusCompat.matchesEntityLayout(
                        DefaultVertexFormat.f_85812_,
                        ENTITY_ID_ELEMENT,
                        MID_TEXTURE_ELEMENT,
                        TANGENT_ELEMENT),
                "Vanilla NEW_ENTITY (36B) must NOT match 56B entity layout");

        // Altered element order must be rejected.
        VertexFormat altered = new VertexFormat(ImmutableMap.<String, VertexFormatElement>builder()
                .put("Position", DefaultVertexFormat.f_85804_)
                .put("Color", DefaultVertexFormat.f_85805_)
                .put("UV0", DefaultVertexFormat.f_85806_)
                .put("UV1", DefaultVertexFormat.f_85807_)
                .put("UV2", DefaultVertexFormat.f_85808_)
                .put("Normal", DefaultVertexFormat.f_85809_)
                .put("Padding", DefaultVertexFormat.f_85810_)
                .put("mc_midTexCoord", MID_TEXTURE_ELEMENT)
                .put("iris_Entity", ENTITY_ID_ELEMENT)
                .put("at_tangent", TANGENT_ELEMENT)
                .put("Padding2", PADDING_SHORT)
                .build());
        check(!OculusCompat.matchesEntityLayout(
                        altered,
                        ENTITY_ID_ELEMENT,
                        MID_TEXTURE_ELEMENT,
                        TANGENT_ELEMENT),
                "Reordered 56B entity format must be rejected");
    }

    private static void verifyBytecodeProbeContracts() {
        ClassLoader cl = ShaderEntityDirectQuadSmokeTest.class.getClassLoader();
        BytecodeProbe realProbe = BytecodeProbe.fromClassLoader(cl);
        check(OculusCompat.matchesBytecodeContract(realProbe),
                "Real mekalus-mc1.20.1-1.8.0.1.jar must satisfy OculusCompat.matchesBytecodeContract");

        // Verify TacZModelBufferMixin's BufferBuilder fields including f_85655_ on real MC 1.20.1 BufferBuilder.
        String bb = "com.mojang.blaze3d.vertex.BufferBuilder";
        check(realProbe.hasField(bb, "f_85648_", "Ljava/nio/ByteBuffer;")
                        && realProbe.hasField(bb, "f_85652_", "I")
                        && realProbe.hasField(bb, "f_85654_", "I")
                        && realProbe.hasField(bb, "f_85655_", "Lcom/mojang/blaze3d/vertex/VertexFormatElement;")
                        && realProbe.hasField(bb, "f_85656_", "I")
                        && realProbe.hasField(bb, "f_85657_", "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;")
                        && realProbe.hasField(bb, "f_85658_", "Lcom/mojang/blaze3d/vertex/VertexFormat;")
                        && realProbe.hasField(bb, "f_85661_", "Z")
                        && realProbe.hasField(bb, "f_166762_", "Z")
                        && realProbe.hasMethod(bb, "m_85722_", "(I)V"),
                "Real MC 1.20.1 BufferBuilder must expose all shadowed fields/methods");

        // Negative #1: Missing MixinBufferBuilder (e.g. Oculus absent).
        BytecodeProbe missingMixin = new BytecodeProbe(name ->
                "net.irisshaders.iris.mixin.vertices.MixinBufferBuilder".equals(name) ? null : realProbe.findClass(name));
        check(!OculusCompat.matchesBytecodeContract(missingMixin),
                "Missing MixinBufferBuilder must fail contract");

        // Negative #2: Missing IrisExtendedBufferBuilder.iris$vertexCount method.
        BytecodeProbe missingAccessor = new BytecodeProbe(name -> {
            ClassNode node = cloneClassNode(realProbe, name);
            if (node != null && "net.irisshaders.iris.vertices.IrisExtendedBufferBuilder".equals(name)) {
                node.methods.removeIf(m -> "iris$vertexCount".equals(m.name));
            }
            return node;
        });
        check(!OculusCompat.matchesBytecodeContract(missingAccessor),
                "Missing IrisExtendedBufferBuilder.iris$vertexCount must fail contract");

        // Negative #3: Mutated non-terrain entity offset (14 -> 16) in MixinBufferBuilder.fillExtendedData.
        BytecodeProbe mutatedOffsets = new BytecodeProbe(name -> {
            ClassNode node = cloneClassNode(realProbe, name);
            if (node != null && "net.irisshaders.iris.mixin.vertices.MixinBufferBuilder".equals(name)) {
                for (MethodNode method : node.methods) {
                    if ("fillExtendedData".equals(method.name) && "(I)V".equals(method.desc)) {
                        for (AbstractInsnNode insn : method.instructions) {
                            if (insn instanceof IntInsnNode intInsn && intInsn.operand == 14) {
                                intInsn.operand = 16;
                            }
                        }
                    }
                }
            }
            return node;
        });
        check(!OculusCompat.matchesBytecodeContract(mutatedOffsets),
                "Altered entity byte offsets in MixinBufferBuilder.fillExtendedData must fail contract");

        // Negative #4: Mutated MixinSodiumBufferBuilder.fillExtendedData missing computeFaceNormal.
        BytecodeProbe mutatedSodium = new BytecodeProbe(name -> {
            ClassNode node = cloneClassNode(realProbe, name);
            if (node != null && "net.irisshaders.iris.compat.sodium.mixin.vertex_format.MixinSodiumBufferBuilder".equals(name)) {
                for (MethodNode method : node.methods) {
                    if ("fillExtendedData".equals(method.name) && "(I)V".equals(method.desc)) {
                        for (AbstractInsnNode insn : method.instructions.toArray()) {
                            if (insn instanceof MethodInsnNode call && "computeFaceNormal".equals(call.name)) {
                                method.instructions.remove(call);
                            }
                        }
                    }
                }
            }
            return node;
        });
        check(!OculusCompat.matchesBytecodeContract(mutatedSodium),
                "Altered MixinSodiumBufferBuilder.fillExtendedData must fail contract");
    }

    private static ClassNode cloneClassNode(BytecodeProbe probe, String dotName) {
        ClassNode orig = probe.findClass(dotName);
        if (orig == null) {
            return null;
        }
        ClassNode copy = new ClassNode();
        orig.accept(copy);
        return copy;
    }

    private static int verifyRawQuadMathAgainstMekalus() {
        Random rng = new Random(0x5EED_56BL);
        short[][] entityIdCases = {
                {-1, -1, -1},
                {0, 0, 0},
                {1, 274, -30412},
                {32767, -32768, 12345},
                {(short) 0xBEEF, (short) 0xCAFE, (short) 0x8001}
        };
        int[] lightCases = {0, 0x00F000F0, 0x00F000A0, 0x00000010, 0xFFFFFFFF};
        int[] overlayCases = {0, 0x000A0003, 0x000A0000, 0x0003000F, 0xFFFFFFFF};

        int quadCount = 0;

        // 1. Random general quads
        for (int trial = 0; trial < 512; trial++) {
            float[] q = new float[20];
            for (int i = 0; i < 4; i++) {
                q[i * 5] = (rng.nextFloat() - 0.5f) * 40.0f;
                q[i * 5 + 1] = (rng.nextFloat() - 0.5f) * 40.0f;
                q[i * 5 + 2] = (rng.nextFloat() - 0.5f) * 40.0f;
                q[i * 5 + 3] = rng.nextFloat();
                q[i * 5 + 4] = rng.nextFloat();
            }
            float r = rng.nextFloat();
            float g = rng.nextFloat();
            float b = rng.nextFloat();
            float a = rng.nextFloat();
            int light = lightCases[trial % lightCases.length];
            int overlay = overlayCases[(trial / 3) % overlayCases.length];
            short[] ids = entityIdCases[trial % entityIdCases.length];
            assertQuadByteParity("random-" + trial, q, r, g, b, a, overlay, light, ids[0], ids[1], ids[2]);
            quadCount++;
        }

        // 2. Edge cases: zero-area, degenerate UVs, -0.0f UVs, coincident vertices, mirrored winding
        float[][] edgeQuads = {
                // Zero-area collapsed to a point
                {1, 2, 3, 0.25f, 0.5f, 1, 2, 3, 0.75f, 0.5f, 1, 2, 3, 0.75f, 0.75f, 1, 2, 3, 0.25f, 0.75f},
                // Degenerate UVs (all identical -> fdenom == 0.0)
                {0, 0, 0, 0.5f, 0.5f, 1, 0, 0, 0.5f, 0.5f, 1, 1, 0, 0.5f, 0.5f, 0, 1, 0, 0.5f, 0.5f},
                // Collinear UVs (fdenom == 0.0)
                {0, 0, 0, 0.1f, 0.2f, 2, 0, 0, 0.3f, 0.6f, 2, 2, 0, 0.5f, 1.0f, 0, 2, 0, 0.3f, 0.6f},
                // All -0.0f UVs (tests 0.0f + u0 IEEE-754 parity!)
                {0, 0, 0, -0.0f, -0.0f, 1, 0, 0, -0.0f, -0.0f, 1, 1, 0, -0.0f, -0.0f, 0, 1, 0, -0.0f, -0.0f},
                // Flipped U/V handedness (tangentW == -1.0f)
                {0, 0, 0, 1, 0, 1, 0, 0, 0, 0, 1, 1, 0, 0, 1, 0, 1, 0, 1, 1},
                // Opposite handedness (tangentW == +1.0f)
                {0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 1, 0, 1, 1, 0, 1, 0, 0, 1},
                // Tiny sub-millimeter quad
                {1e-4f, 0, 0, 0, 0, 2e-4f, 0, 0, 1e-3f, 0, 2e-4f, 1e-4f, 0, 1e-3f, 1e-3f, 1e-4f, 1e-4f, 0, 0, 1e-3f},
                // Large coordinates
                {5000f, -3000f, 12000f, 0.125f, 0.875f, 5002f, -3000f, 12000f, 0.25f, 0.875f,
                        5002f, -2998f, 12001f, 0.25f, 0.5f, 5000f, -2998f, 12001f, 0.125f, 0.5f}
        };
        for (int i = 0; i < edgeQuads.length; i++) {
            assertQuadByteParity("edge-" + i, edgeQuads[i], 0.33f, 0.66f, 0.99f, 0.5f,
                    0x000A0003, 0x00F00080, (short) -1, (short) 42, (short) -7);
            quadCount++;
        }
        return quadCount;
    }

    private static void assertQuadByteParity(String label, float[] q,
                                             float r, float g, float b, float a,
                                             int overlay, int light,
                                             short entityId, short blockEntityId, short itemId) {
        int cap = 4 * ENTITY_STRIDE + 64;
        ByteBuffer refBuf = allocateSentinelBuffer(cap);
        ByteBuffer optBuf = allocateSentinelBuffer(cap);

        int startOffset = 24; // non-zero start offset to catch offset bugs
        MekalusReferenceEntityConsumer ref = new MekalusReferenceEntityConsumer(
                refBuf, startOffset, entityId, blockEntityId, itemId);
        for (int i = 0; i < 4; i++) {
            // Deliberately feed arbitrary dummy input normal to prove Iris QUADS overwrites it with computeFaceNormal.
            ref.m_5954_(q[i * 5], q[i * 5 + 1], q[i * 5 + 2], r, g, b, a,
                    q[i * 5 + 3], q[i * 5 + 4], overlay, light, 0.123f, -0.456f, 0.789f);
        }

        int color = ColorABGR.pack(r, g, b, a);
        int entityAndBe = (entityId & 0xFFFF) | ((blockEntityId & 0xFFFF) << 16);
        long startAddr = MemoryUtil.memAddress(optBuf, startOffset);
        long endAddr = ShaderEntityQuadWriter.writeQuad(startAddr,
                q[0], q[1], q[2], q[3], q[4],
                q[5], q[6], q[7], q[8], q[9],
                q[10], q[11], q[12], q[13], q[14],
                q[15], q[16], q[17], q[18], q[19],
                color, overlay, light, entityAndBe, itemId);
        check(endAddr == startAddr + 4L * ENTITY_STRIDE, "Unexpected end address on " + label);
        check(ref.nextByte == startOffset + 4 * ENTITY_STRIDE, "Reference nextByte mismatch on " + label);
        assertBuffersEqual(label, refBuf, optBuf, cap);
    }

    private static int verifyCitadelShaderParityAndDualStreams() throws Exception {
        List<PoseStack.Pose> poses = createTestPoses();
        AdvancedModelBox dummyBox = allocateDummyAdvancedModelBox();
        Method doRender = AdvancedModelBox.class.getDeclaredMethod("doRender",
                PoseStack.Pose.class, VertexConsumer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        doRender.setAccessible(true);

        Random rng = new Random(0xC17A_56L);
        List<PackedTestBox> boxes = new ArrayList<>();
        int checkedVertices = 0;

        for (int trial = 0; trial < 40; trial++) {
            int texOffX = rng.nextInt(128);
            int texOffY = rng.nextInt(128);
            float x = (rng.nextFloat() - 0.5f) * 32.0f;
            float y = (rng.nextFloat() - 0.5f) * 32.0f;
            float z = (rng.nextFloat() - 0.5f) * 32.0f;
            float w = (trial == 0) ? 0.0f : rng.nextInt(16) + rng.nextFloat();
            float h = rng.nextInt(16) + rng.nextFloat();
            float d = rng.nextInt(16) + rng.nextFloat();
            float dx = (rng.nextFloat() - 0.5f) * 2.0f;
            float dy = (rng.nextFloat() - 0.5f) * 2.0f;
            float dz = (rng.nextFloat() - 0.5f) * 2.0f;
            boolean mirror = (trial & 1) == 1;
            float texW = 64.0f * (1 + rng.nextInt(4));
            float texH = 64.0f * (1 + rng.nextInt(4));
            PackedTestBox box = new PackedTestBox(texOffX, texOffY, x, y, z, w, h, d, dx, dy, dz, mirror, texW, texH);
            boxes.add(box);

            dummyBox.cubeList.clear();
            dummyBox.cubeList.add(box);
            ObjectArrayList<TabulaModelRenderUtils.ModelBox> singleList = new ObjectArrayList<>();
            singleList.add(box);

            short entityId = (short) (trial - 10);
            short beId = (short) (trial * 17);
            short itemId = (short) (-500 + trial);
            int entityAndBe = (entityId & 0xFFFF) | ((beId & 0xFFFF) << 16);

            for (PoseStack.Pose pose : poses) {
                int light = 0x00F000A0;
                int overlay = 0x000A0003;
                float r = 0.25f, g = 0.55f, b = 0.85f, a = 0.95f;
                int cap = 24 * ENTITY_STRIDE + 128;

                ByteBuffer refBuf = allocateSentinelBuffer(cap);
                MekalusReferenceEntityConsumer ref = new MekalusReferenceEntityConsumer(
                        refBuf, 0, entityId, beId, itemId);
                doRender.invoke(dummyBox, pose, ref, light, overlay, r, g, b, a);

                MockQuadBuffer optTarget = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
                MekalusReferenceEntityConsumer fallbackGuard = new MekalusReferenceEntityConsumer(
                        allocateSentinelBuffer(cap), 0, entityId, beId, itemId);
                boolean ok = PackedCitadelGeometry.renderShaderCubes(
                        singleList, pose, fallbackGuard, optTarget,
                        ENTITY_FORMAT, entityAndBe, itemId, light, overlay, r, g, b, a);
                check(ok, "Citadel shader render must handle packed box");
                check(fallbackGuard.vertices == 0, "Direct shader path must not invoke slow consumer");
                check(optTarget.vertices == 24 && optTarget.nextByte == 24 * ENTITY_STRIDE,
                        "Citadel vertex/byte commit count mismatch");
                assertBuffersEqual("citadel-trial-" + trial + "-mirror=" + mirror, refBuf, optTarget.buffer, cap);
                checkedVertices += optTarget.vertices;
            }
        }

        // Multi-cube batching across batch boundaries (1, 5, 10, 12, 25) + capacity growth!
        int[] counts = {1, 5, 10, 12, 25};
        for (int count : counts) {
            ObjectArrayList<TabulaModelRenderUtils.ModelBox> cubes = new ObjectArrayList<>(count);
            for (int i = 0; i < count; i++) {
                cubes.add(boxes.get(i % boxes.size()));
            }
            dummyBox.cubeList.clear();
            dummyBox.cubeList.addAll(cubes);
            PoseStack.Pose pose = poses.get(1);
            int totalVerts = count * 24;
            int cap = totalVerts * ENTITY_STRIDE + 256;

            short entityId = 42, beId = -1, itemId = 99;
            int entityAndBe = (entityId & 0xFFFF) | ((beId & 0xFFFF) << 16);

            ByteBuffer refBuf = allocateSentinelBuffer(cap);
            MekalusReferenceEntityConsumer ref = new MekalusReferenceEntityConsumer(refBuf, 0, entityId, beId, itemId);
            doRender.invoke(dummyBox, pose, ref, 0x00C000E0, 0x000A0001, 0.9f, 0.7f, 0.4f, 0.8f);

            // Start intentionally small to force grow during batching!
            MockQuadBuffer optTarget = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, 512);
            boolean ok = PackedCitadelGeometry.renderShaderCubes(
                    cubes, pose, ref, optTarget, ENTITY_FORMAT, entityAndBe, itemId,
                    0x00C000E0, 0x000A0001, 0.9f, 0.7f, 0.4f, 0.8f);
            check(ok, "Citadel batch shader render failed");
            check(optTarget.vertices == totalVerts, "Batch vertex count mismatch");
            check(optTarget.buffer.capacity() >= (totalVerts + 1) * ENTITY_STRIDE,
                    "Spare +1 vertex capacity must be preserved");
            assertBufferPrefixEqual("citadel-batch-" + count, refBuf, optTarget.buffer, totalVerts * ENTITY_STRIDE);
            checkedVertices += totalVerts;

            // Dual stream Case A: both first (20B POSITION_TEX glint) and second (56B ENTITY) direct!
            ByteBuffer refGlint = allocateSentinelBuffer(totalVerts * POSITION_TEX_STRIDE + 64);
            PositionTexReferenceConsumer glintRef = new PositionTexReferenceConsumer(refGlint, 0);
            ByteBuffer refEntity = allocateSentinelBuffer(cap);
            MekalusReferenceEntityConsumer entityRef = new MekalusReferenceEntityConsumer(
                    refEntity, 0, entityId, beId, itemId);
            doRender.invoke(dummyBox, pose, dualReferenceConsumer(glintRef, entityRef),
                    0x00C000E0, 0x000A0001, 0.9f, 0.7f, 0.4f, 0.8f);

            MockQuadBuffer directGlint = new MockQuadBuffer(
                    DefaultVertexFormat.f_85817_, POSITION_TEX_STRIDE, totalVerts * POSITION_TEX_STRIDE + 64);
            MockQuadBuffer directEntity = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
            MekalusReferenceEntityConsumer unused = new MekalusReferenceEntityConsumer(
                    allocateSentinelBuffer(128), 0, entityId, beId, itemId);
            ok = PackedCitadelGeometry.renderDualShaderCubes(
                    cubes, pose, unused, directGlint, true, unused, directEntity,
                    ENTITY_FORMAT, entityAndBe, itemId,
                    0x00C000E0, 0x000A0001, 0.9f, 0.7f, 0.4f, 0.8f);
            check(ok, "Dual shader direct render failed");
            check(unused.vertices == 0, "Dual direct path must not touch slow fallback consumers");
            check(directGlint.vertices == totalVerts && directEntity.vertices == totalVerts,
                    "Dual direct vertex counts mismatch");
            assertBufferPrefixEqual("citadel-dual-glint-" + count, refGlint, directGlint.buffer,
                    totalVerts * POSITION_TEX_STRIDE);
            assertBufferPrefixEqual("citadel-dual-entity-" + count, refEntity, directEntity.buffer,
                    totalVerts * ENTITY_STRIDE);

            // Dual stream Case B: first is non-direct consumer, second is 56B direct!
            ByteBuffer firstFallbackBuf = allocateSentinelBuffer(totalVerts * POSITION_TEX_STRIDE + 64);
            PositionTexReferenceConsumer firstFallback = new PositionTexReferenceConsumer(firstFallbackBuf, 0);
            MockQuadBuffer secondDirectOnly = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
            ok = PackedCitadelGeometry.renderDualShaderCubes(
                    cubes, pose, firstFallback, null, true, unused, secondDirectOnly,
                    ENTITY_FORMAT, entityAndBe, itemId,
                    0x00C000E0, 0x000A0001, 0.9f, 0.7f, 0.4f, 0.8f);
            check(ok && firstFallback.vertices == totalVerts && secondDirectOnly.vertices == totalVerts,
                    "Dual mixed (consumer first + direct second) failed");
            assertBufferPrefixEqual("citadel-dual-mixed-glint-" + count, refGlint, firstFallbackBuf,
                    totalVerts * POSITION_TEX_STRIDE);
            assertBufferPrefixEqual("citadel-dual-mixed-entity-" + count, refEntity, secondDirectOnly.buffer,
                    totalVerts * ENTITY_STRIDE);

            // Dual stream Case C: second reserve fails after 1st batch -> clean mid-stream fallback without corrupting first!
            if (count == 12) {
                ByteBuffer fbGlintBuf = allocateSentinelBuffer(totalVerts * POSITION_TEX_STRIDE + 64);
                PositionTexReferenceConsumer fbGlint = new PositionTexReferenceConsumer(fbGlintBuf, 0);
                ByteBuffer fbEntityBuf = allocateSentinelBuffer(cap);
                MekalusReferenceEntityConsumer fbEntity = new MekalusReferenceEntityConsumer(
                        fbEntityBuf, 0, entityId, beId, itemId);
                MockQuadBuffer failSecond = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
                failSecond.failAfterReserves = 0; // immediate reserve failure!
                MockQuadBuffer goodFirst = new MockQuadBuffer(
                        DefaultVertexFormat.f_85817_, POSITION_TEX_STRIDE, totalVerts * POSITION_TEX_STRIDE + 64);
                ok = PackedCitadelGeometry.renderDualShaderCubes(
                        cubes, pose, fbGlint, goodFirst, true, fbEntity, failSecond,
                        ENTITY_FORMAT, entityAndBe, itemId,
                        0x00C000E0, 0x000A0001, 0.9f, 0.7f, 0.4f, 0.8f);
                check(ok, "Dual fallback on second reserve failure failed");
                check(goodFirst.vertices == 0 && failSecond.vertices == 0,
                        "Uncommitted buffers must have 0 committed vertices when second reserve fails");
                check(fbGlint.vertices == totalVerts && fbEntity.vertices == totalVerts,
                        "Fallback consumers must receive all vertices when second reserve fails");
                assertBufferPrefixEqual("citadel-dual-fallback-glint", refGlint, fbGlintBuf,
                        totalVerts * POSITION_TEX_STRIDE);
                assertBufferPrefixEqual("citadel-dual-fallback-entity", refEntity, fbEntityBuf,
                        totalVerts * ENTITY_STRIDE);
            }
        }

        // Dual stream Case D: reversed order (first is 56B direct, second is consumer)
        {
            ObjectArrayList<TabulaModelRenderUtils.ModelBox> cubes = new ObjectArrayList<>();
            cubes.add(boxes.get(0));
            cubes.add(boxes.get(1));
            dummyBox.cubeList.clear();
            dummyBox.cubeList.addAll(cubes);
            PoseStack.Pose pose = poses.get(2);
            int totalVerts = 48;
            int cap = totalVerts * ENTITY_STRIDE + 128;
            short entityId = 7, beId = 8, itemId = 9;
            int entityAndBe = (entityId & 0xFFFF) | ((beId & 0xFFFF) << 16);

            ByteBuffer refEntity = allocateSentinelBuffer(cap);
            MekalusReferenceEntityConsumer entityRef = new MekalusReferenceEntityConsumer(
                    refEntity, 0, entityId, beId, itemId);
            ByteBuffer refGlint = allocateSentinelBuffer(totalVerts * POSITION_TEX_STRIDE + 64);
            PositionTexReferenceConsumer glintRef = new PositionTexReferenceConsumer(refGlint, 0);
            doRender.invoke(dummyBox, pose, dualReferenceConsumer(entityRef, glintRef),
                    0x00F000F0, 0x000A0000, 1f, 0.8f, 0.6f, 0.9f);

            MockQuadBuffer firstDirect = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
            ByteBuffer secondGlintBuf = allocateSentinelBuffer(totalVerts * POSITION_TEX_STRIDE + 64);
            PositionTexReferenceConsumer secondGlint = new PositionTexReferenceConsumer(secondGlintBuf, 0);
            MekalusReferenceEntityConsumer unusedFirst = new MekalusReferenceEntityConsumer(
                    allocateSentinelBuffer(128), 0, entityId, beId, itemId);
            boolean ok = PackedCitadelGeometry.renderDualFirstShaderCubes(
                    cubes, pose, unusedFirst, firstDirect, secondGlint, true,
                    ENTITY_FORMAT, entityAndBe, itemId,
                    0x00F000F0, 0x000A0000, 1f, 0.8f, 0.6f, 0.9f);
            check(ok && unusedFirst.vertices == 0 && firstDirect.vertices == totalVerts && secondGlint.vertices == totalVerts,
                    "Reversed dual shader path failed");
            assertBufferPrefixEqual("citadel-dual-first-entity", refEntity, firstDirect.buffer,
                    totalVerts * ENTITY_STRIDE);
            assertBufferPrefixEqual("citadel-dual-first-glint", refGlint, secondGlintBuf,
                    totalVerts * POSITION_TEX_STRIDE);
        }

        return checkedVertices;
    }

    private static int verifyTacZShaderParityAndPerFaceCubes() throws Exception {
        List<PoseStack.Pose> poses = createTestPoses();

        // Build cubes covering: standard box, mirrored box, 0-width -0.0f mirrored box,
        // BedrockCubePerFace with FaceItem.EMPTY (origin-collapsed missing faces),
        // AND BedrockCubePerFace with 0..6 non-null active faces (shared lengths 0, 40, 52, 64, 76, 88, 100)!
        List<BedrockCube> cubes = new ArrayList<>();
        cubes.add(new BedrockCubeBox(1, 2, -3, 4, 5, 6, 7, 8, 0.25f, false, 32, 64));
        cubes.add(new BedrockCubeBox(1, 2, -3, 4, 5, 6, 7, 8, 0.25f, true, 32, 64));
        cubes.add(new BedrockCubeBox(1, 2, -0.0f, 2, -3, 0, 8, 7, 0, true, 16, 16));
        cubes.add(new BedrockCubePerFace(-1, 2, 3, 4, 5, 6, 0.25f, 32, 64, FaceUVsItem.singleSouthFace()));
        Field perFacePolys = BedrockCubePerFace.class.getDeclaredField("polygons");
        perFacePolys.setAccessible(true);
        for (int activeFaces = 0; activeFaces <= 6; activeFaces++) {
            BedrockCubePerFace perFace = new BedrockCubePerFace(
                    -1.5f, 2.25f, 3.5f, 4f, 5f, 6f, 0.125f, 64, 64, createPerFaceUVs(6));
            BedrockPolygon[] polys = (BedrockPolygon[]) perFacePolys.get(perFace);
            for (int fIdx = activeFaces; fIdx < 6; fIdx++) {
                polys[fIdx] = null;
            }
            cubes.add(perFace);
        }

        // Also build an expanded (non-shared) 5-polygon cube!
        BedrockCubeBox expandedSource = new BedrockCubeBox(0, 1, 2, 3, 4, 5, 6, 7, 0f, false, 32, 32);
        Field polyField = BedrockCubeBox.class.getDeclaredField("polygons");
        polyField.setAccessible(true);
        BedrockPolygon[] fivePolys = Arrays.copyOf((BedrockPolygon[]) polyField.get(expandedSource), 5);
        polyField.set(expandedSource, fivePolys);
        float[] expandedPacked = PackedTacZGeometry.pack(fivePolys);
        check(expandedPacked != null && !PackedTacZGeometry.isSharedGeometry(expandedPacked),
                "Expected expanded layout for 5-polygon cube");

        List<TestPackedCube> packedCubes = new ArrayList<>();
        int checkedVertices = 0;
        short entityId = 123, beId = -45, itemId = 6789;
        int entityAndBe = (entityId & 0xFFFF) | ((beId & 0xFFFF) << 16);

        for (int idx = 0; idx < cubes.size(); idx++) {
            BedrockCube cube = cubes.get(idx);
            Field f = cube.getClass().getDeclaredField("polygons");
            f.setAccessible(true);
            BedrockPolygon[] polygons = (BedrockPolygon[]) f.get(cube);
            float[] packed = PackedTacZGeometry.pack(polygons);
            check(packed != null, "Expected packed TacZ geometry for cube " + idx);
            packedCubes.add(new TestPackedCube(cube, polygons, packed));

            for (PoseStack.Pose pose : poses) {
                int expectedVerts = PackedTacZGeometry.packedVertexCount(packed);
                int cap = Math.max(256, expectedVerts * ENTITY_STRIDE + 128);
                ByteBuffer refBuf = allocateSentinelBuffer(cap);
                MekalusReferenceEntityConsumer ref = new MekalusReferenceEntityConsumer(
                        refBuf, 0, entityId, beId, itemId);
                compileCubeReference(cube, polygons, pose, ref, 0x00F00040, 0x000A0002, 0.2f, 0.4f, 0.6f, 0.8f);
                check(ref.vertices == expectedVerts, "Reference TacZ vertex count mismatch on cube " + idx);

                MockQuadBuffer optTarget = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
                MekalusReferenceEntityConsumer guard = new MekalusReferenceEntityConsumer(
                        allocateSentinelBuffer(128), 0, entityId, beId, itemId);
                PackedTacZGeometry.renderShader(packed, pose, guard, optTarget,
                        ENTITY_FORMAT, entityAndBe, itemId,
                        0x00F00040, 0x000A0002, 0.2f, 0.4f, 0.6f, 0.8f);
                check(guard.vertices == 0, "Direct TacZ shader render must not call slow consumer");
                check(optTarget.vertices == expectedVerts, "Direct TacZ vertex count mismatch on cube " + idx);
                assertBuffersEqual("tacz-single-" + idx, refBuf, optTarget.buffer, cap);
                checkedVertices += expectedVerts;
            }
        }

        // Expanded single-cube shader direct write parity
        for (PoseStack.Pose pose : poses) {
            int expectedVerts = 20;
            int cap = expectedVerts * ENTITY_STRIDE + 128;
            ByteBuffer refBuf = allocateSentinelBuffer(cap);
            MekalusReferenceEntityConsumer ref = new MekalusReferenceEntityConsumer(refBuf, 0, entityId, beId, itemId);
            expandedSource.compile(pose, ref, 0x00D000B0, 0x000A0004, 0.7f, 0.3f, 0.5f, 1.0f);

            MockQuadBuffer optTarget = new MockQuadBuffer(ENTITY_FORMAT, ENTITY_STRIDE, cap);
            MekalusReferenceEntityConsumer guard = new MekalusReferenceEntityConsumer(
                    allocateSentinelBuffer(128), 0, entityId, beId, itemId);
            PackedTacZGeometry.renderShader(expandedPacked, pose, guard, optTarget,
                    ENTITY_FORMAT, entityAndBe, itemId,
                    0x00D000B0, 0x000A0004, 0.7f, 0.3f, 0.5f, 1.0f);
            check(guard.vertices == 0 && optTarget.vertices == expectedVerts,
                    "Expanded TacZ shader render failed");
            assertBuffersEqual("tacz-expanded", refBuf, optTarget.buffer, cap);
            checkedVertices += expectedVerts;
        }

        // Mixed list batching: [shared6, singleSouthEmpty, 0face, perFace1..6, expanded5, unpackedRaw, 15x shared6 (crosses 256-vert cap!)]
        List<BedrockCube> mixed = new ArrayList<>();
        mixed.add(packedCubes.get(0));
        mixed.add(packedCubes.get(3)); // singleSouthFace with FaceItem.EMPTY
        mixed.add(packedCubes.get(4)); // 0 active faces (null polygons)
        mixed.add(packedCubes.get(5)); // 1 active face (4 verts, len 40)
        mixed.add(packedCubes.get(6)); // 2 active faces (8 verts, len 52)
        mixed.add(packedCubes.get(7)); // 3 active faces (12 verts, len 64)
        mixed.add(packedCubes.get(8)); // 4 active faces (16 verts, len 76)
        mixed.add(packedCubes.get(9)); // 5 active faces (20 verts, len 88)
        mixed.add(packedCubes.get(10)); // 6 active faces (24 verts, len 100)
        check(packedCubes.get(4).packed.length == 0
                        && packedCubes.get(5).packed.length == 40
                        && packedCubes.get(6).packed.length == 52
                        && packedCubes.get(7).packed.length == 64
                        && packedCubes.get(8).packed.length == 76
                        && packedCubes.get(9).packed.length == 88
                        && packedCubes.get(10).packed.length == 100,
                "Expected all 0..6 active-face shared lengths 0,40,52,64,76,88,100");
        mixed.add(new TestPackedCube(expandedSource, fivePolys, expandedPacked));
        mixed.add(cubes.get(1)); // unpacked raw BedrockCubeBox!
        for (int k = 0; k < 15; k++) {
            mixed.add(packedCubes.get(k % 3));
        }

        PoseStack.Pose pose = poses.get(1);
        int maxCap = 1024 * ENTITY_STRIDE;
        ByteBuffer refBuf = allocateSentinelBuffer(maxCap);
        MekalusReferenceEntityConsumer ref = new MekalusReferenceEntityConsumer(refBuf, 0, entityId, beId, itemId);
        for (BedrockCube c : mixed) {
            if (c instanceof TestPackedCube tp) {
                compileCubeReference(tp.delegate, tp.polygons, pose, ref, 0x00A000F0, 0x000A0001, 0.8f, 0.6f, 0.4f, 0.9f);
            } else {
                c.compile(pose, ref, 0x00A000F0, 0x000A0001, 0.8f, 0.6f, 0.4f, 0.9f);
            }
        }

        // Share one underlying ByteBuffer between direct target and consumer (just like real BufferBuilder!)
        UnifiedMockEntityBuffer unified = new UnifiedMockEntityBuffer(maxCap, entityId, beId, itemId);
        PackedTacZGeometry.renderPartCubesShader(mixed, mixed.size(), pose, unified, unified,
                ENTITY_FORMAT, entityAndBe, itemId,
                0x00A000F0, 0x000A0001, 0.8f, 0.6f, 0.4f, 0.9f);
        check(unified.vertices == ref.vertices, "Mixed TacZ total vertex count mismatch: "
                + unified.vertices + " vs " + ref.vertices);
        check(unified.directReserves >= 3, "Expected multiple batched reserves across unpacked boundary and 256-vert limit");
        check(unified.consumerVertices == 24, "Only the single unpacked cube (24 verts) should use slow consumer");
        assertBufferPrefixEqual("tacz-mixed-batch", refBuf, unified.buffer, ref.vertices * ENTITY_STRIDE);
        checkedVertices += ref.vertices;

        // Dual TacZ part cubes (20B glint + 56B entity) including 3-active-face BedrockCubePerFace!
        List<BedrockCube> dualList = List.of(packedCubes.get(0), packedCubes.get(1), packedCubes.get(7));
        int dualVerts = 24 + 24 + 12;
        ByteBuffer refGlint = allocateSentinelBuffer(dualVerts * POSITION_TEX_STRIDE + 64);
        PositionTexReferenceConsumer glintRef = new PositionTexReferenceConsumer(refGlint, 0);
        ByteBuffer refEntity = allocateSentinelBuffer(dualVerts * ENTITY_STRIDE + 128);
        MekalusReferenceEntityConsumer entityRef = new MekalusReferenceEntityConsumer(
                refEntity, 0, entityId, beId, itemId);
        for (BedrockCube c : dualList) {
            TestPackedCube tp = (TestPackedCube) c;
            compileCubeReference(tp.delegate, tp.polygons, pose, dualReferenceConsumer(glintRef, entityRef),
                    0x00F000F0, 0x000A0000, 0.9f, 0.8f, 0.7f, 1.0f);
        }

        MockQuadBuffer directGlint = new MockQuadBuffer(
                DefaultVertexFormat.f_85817_, POSITION_TEX_STRIDE, dualVerts * POSITION_TEX_STRIDE + 64);
        MockQuadBuffer directEntity = new MockQuadBuffer(
                ENTITY_FORMAT, ENTITY_STRIDE, dualVerts * ENTITY_STRIDE + 128);
        MekalusReferenceEntityConsumer unused = new MekalusReferenceEntityConsumer(
                allocateSentinelBuffer(128), 0, entityId, beId, itemId);
        PackedTacZGeometry.renderDualPartCubesShader(dualList, dualList.size(), pose,
                unused, directGlint, unused, directEntity,
                ENTITY_FORMAT, entityAndBe, itemId,
                0x00F000F0, 0x000A0000, 0.9f, 0.8f, 0.7f, 1.0f);
        check(unused.vertices == 0 && directGlint.vertices == dualVerts && directEntity.vertices == dualVerts,
                "TacZ dual shader direct render failed");
        assertBufferPrefixEqual("tacz-dual-glint", refGlint, directGlint.buffer, dualVerts * POSITION_TEX_STRIDE);
        assertBufferPrefixEqual("tacz-dual-entity", refEntity, directEntity.buffer, dualVerts * ENTITY_STRIDE);
        checkedVertices += dualVerts;

        return checkedVertices;
    }

    private static void verifyReservePreconditionsAndTransitions() {
        // Test every invariant enforced by TacZModelBufferMixin.stannum$reserveQuads & OculusCompat.
        SimulatedBufferBuilderState state = new SimulatedBufferBuilderState();
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) != 0,
                "Clean 56B ENTITY_FORMAT QUADS buffer must succeed");

        // Non-QUADS modes rejected
        state.mode = VertexFormat.Mode.TRIANGLES;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "TRIANGLES must be rejected");
        state.mode = VertexFormat.Mode.LINES;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "LINES must be rejected");
        state.mode = VertexFormat.Mode.TRIANGLE_STRIP;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "TRIANGLE_STRIP must be rejected");
        state.mode = VertexFormat.Mode.QUADS;

        // Wrong formats rejected
        state.format = TERRAIN_FORMAT;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "TERRAIN format must be rejected");
        state.format = GLYPH_FORMAT;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "GLYPH format must be rejected");
        state.format = DefaultVertexFormat.f_85812_;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "NEW_ENTITY must be rejected for 56B");
        state.format = ENTITY_FORMAT;

        // Mid-vertex or mid-quad or special states rejected
        state.elementIndex = 1;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "elementIndex!=0 must be rejected");
        state.elementIndex = 0;

        state.currentElement = DefaultVertexFormat.f_85805_;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "currentElement!=POSITION must be rejected");
        state.currentElement = DefaultVertexFormat.f_85804_;

        state.building = false;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "!building must be rejected");
        state.building = true;

        state.indexOnly = true;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "indexOnly must be rejected");
        state.indexOnly = false;

        state.defaultColorSet = true;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "defaultColorSet must be rejected");
        state.defaultColorSet = false;

        // Iris-specific invariants
        state.irisExtending = false;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "!irisExtending must be rejected");
        state.irisExtending = true;

        state.irisIsTerrain = true;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "irisIsTerrain must be rejected");
        state.irisIsTerrain = false;

        state.irisInjectNormalAndUV1 = true;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "injectNormalAndUV1 must be rejected");
        state.irisInjectNormalAndUV1 = false;

        for (int partial = 1; partial <= 3; partial++) {
            state.irisVertexCount = partial;
            check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0,
                    "Partial quad irisVertexCount=" + partial + " must be rejected");
        }
        state.irisVertexCount = 0;

        // Sodium partial attributes rejected
        state.sodiumWrittenAttributes = 1;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0,
                "Sodium writtenAttributes!=0 must be rejected");
        state.sodiumWrittenAttributes = 0;

        // Vertex count bounds & non-multiple-of-4 rejected
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 0) == 0, "0 vertices must be rejected");
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, -4) == 0, "negative vertices must be rejected");
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 3) == 0, "non-quad count 3 must be rejected");
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 1028) == 0, ">1024 vertices must be rejected");

        // Big-endian & heap buffers rejected
        ByteBuffer origBuf = state.buffer;
        state.buffer = ByteBuffer.allocateDirect(4096).order(ByteOrder.BIG_ENDIAN);
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "Big-endian ByteBuffer must be rejected");
        state.buffer = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0, "Heap ByteBuffer must be rejected");
        state.buffer = origBuf;

        // Shaderpack switch lifecycle: Off (36B) -> Pack A Main (56B) -> Pack A Shadow (56B) -> Pack B Minimal (36B) -> Pack C (56B)
        state.format = DefaultVertexFormat.f_85812_;
        state.irisExtending = false;
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0,
                "No-shader 36B state must not enter 56B path");

        // Switch to Shaderpack A (Main Pass + Shadow Pass)
        state.format = ENTITY_FORMAT;
        state.irisExtending = true;
        long mainAddr = state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24);
        check(mainAddr != 0, "Shaderpack A Main Pass 56B must activate");
        state.nextElementByte += 24 * ENTITY_STRIDE;
        state.vertices += 24;

        // Shadow pass (separate fresh buffer with same 56B format)
        SimulatedBufferBuilderState shadow = new SimulatedBufferBuilderState();
        long shadowAddr = shadow.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24);
        check(shadowAddr != 0, "Shaderpack A Shadow Pass 56B must activate");

        // Hot-reload to minimal shaderpack B (non-extended 36B)
        state.reset(DefaultVertexFormat.f_85812_, false);
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) == 0,
                "Minimal non-extended shaderpack B must decline 56B path");

        // Hot-reload to shaderpack C (extended 56B again, different entityId)
        state.reset(ENTITY_FORMAT, true);
        check(state.tryReserve(ENTITY_FORMAT, ENTITY_STRIDE, 24) != 0,
                "Reloaded shaderpack C 56B must re-activate cleanly");

        // Unknown / wrapper VertexConsumer rejection (e.g. SpriteCoordinateExpander, UnshadedVertexConsumer, custom consumers)
        VertexConsumer customConsumer = new PositionTexReferenceConsumer(allocateSentinelBuffer(128), 0);
        check(OculusCompat.unwrapCleanBufferBuilder(null) == null, "null consumer must unwrap to null");
        check(OculusCompat.unwrapCleanBufferBuilder(customConsumer) == null,
                "Non-BufferBuilder consumer must not unwrap");
        check(OculusCompat.resolvePositionTexBuffer(customConsumer) == null,
                "Non-BufferBuilder consumer must not resolve as POSITION_TEX");
        check(TacZDirectVertices.target(customConsumer) == null,
                "TacZDirectVertices.target must reject non-BufferBuilder wrapper");
        check(TacZDirectVertices.positionTexTarget(customConsumer) == null,
                "TacZDirectVertices.positionTexTarget must reject non-BufferBuilder wrapper");
        check(TacZDirectVertices.shaderTarget(null) == null,
                "TacZDirectVertices.shaderTarget must reject null");
    }

    private static int verifyFaultInjectionAndCircuitBreaker() throws Exception {
        check(!OculusCompat.isShaderEntityDirectTripped(),
                "Circuit breaker must not be tripped before fault-injection tests");

        List<PoseStack.Pose> poses = createTestPoses();
        PoseStack.Pose pose = poses.get(1);
        short entityId = 31, beId = -12, itemId = 55;
        int entityAndBe = (entityId & 0xFFFF) | ((beId & 0xFFFF) << 16);
        int light = 0x00F00080, overlay = 0x000A0002;
        float r = 0.85f, g = 0.65f, b = 0.45f, a = 0.9f;
        int checkedVertices = 0;

        // 1. Citadel single-stream mid-batch Throwable (batch 1 = 10 cubes direct, batch 2 throws -> fallback remaining 5 cubes)
        AdvancedModelBox dummyBox = allocateDummyAdvancedModelBox();
        Method doRender = AdvancedModelBox.class.getDeclaredMethod("doRender",
                PoseStack.Pose.class, VertexConsumer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        doRender.setAccessible(true);

        ObjectArrayList<TabulaModelRenderUtils.ModelBox> citadelCubes = new ObjectArrayList<>(15);
        for (int i = 0; i < 15; i++) {
            citadelCubes.add(new PackedTestBox(i * 4, i * 2, i - 5f, -3f, 2f,
                    4f + (i % 3), 5f, 3f, 0.1f, 0.1f, 0.1f, (i & 1) == 1, 64f, 64f));
        }
        dummyBox.cubeList.addAll(citadelCubes);
        int citadelVerts = 15 * 24;
        int citadelCap = citadelVerts * ENTITY_STRIDE + 128;

        ByteBuffer refCitadel = allocateSentinelBuffer(citadelCap);
        MekalusReferenceEntityConsumer refCitadelConsumer = new MekalusReferenceEntityConsumer(
                refCitadel, 0, entityId, beId, itemId);
        doRender.invoke(dummyBox, pose, refCitadelConsumer, light, overlay, r, g, b, a);

        UnifiedMockEntityBuffer citadelFault = new UnifiedMockEntityBuffer(citadelCap, entityId, beId, itemId);
        citadelFault.throwAfterReserves = 1; // batch 1 (240 verts) commits directly, batch 2 throws LinkageError!
        boolean ok = PackedCitadelGeometry.renderShaderCubes(
                citadelCubes, pose, citadelFault, citadelFault, ENTITY_FORMAT,
                entityAndBe, itemId, light, overlay, r, g, b, a);
        check(ok, "Citadel mid-batch fault must recover cleanly");
        check(OculusCompat.isShaderEntityDirectTripped(),
                "Unexpected Throwable must trip OculusCompat circuit breaker");
        check(hasWarning("shaderEntityDirectQuads"),
                "Circuit breaker must report once via OptimizationWarnings");
        check(citadelFault.directReserves == 1 && citadelFault.consumerVertices == 5 * 24
                        && citadelFault.vertices == citadelVerts,
                "Expected 240 direct + 120 fallback Citadel verts, got directReserves="
                        + citadelFault.directReserves + " consumerVerts=" + citadelFault.consumerVertices
                        + " total=" + citadelFault.vertices);
        assertBufferPrefixEqual("fault-citadel-single-midbatch", refCitadel, citadelFault.buffer,
                citadelVerts * ENTITY_STRIDE);
        checkedVertices += citadelVerts;

        // 2. Citadel dual-stream fault (both direct: throws on batch 2 second reserve -> no double-emit of first!)
        ByteBuffer refGlint = allocateSentinelBuffer(citadelVerts * POSITION_TEX_STRIDE + 64);
        PositionTexReferenceConsumer glintRef = new PositionTexReferenceConsumer(refGlint, 0);
        ByteBuffer refEntity2 = allocateSentinelBuffer(citadelCap);
        MekalusReferenceEntityConsumer entityRef2 = new MekalusReferenceEntityConsumer(
                refEntity2, 0, entityId, beId, itemId);
        doRender.invoke(dummyBox, pose, dualReferenceConsumer(glintRef, entityRef2), light, overlay, r, g, b, a);

        UnifiedMockPositionTexBuffer dualGlint = new UnifiedMockPositionTexBuffer(citadelVerts * POSITION_TEX_STRIDE + 64);
        UnifiedMockEntityBuffer dualEntity = new UnifiedMockEntityBuffer(citadelCap, entityId, beId, itemId);
        dualEntity.throwAfterReserves = 1; // batch 1 commits both streams; batch 2 throws before commit!
        ok = PackedCitadelGeometry.renderDualShaderCubes(
                citadelCubes, pose, dualGlint, dualGlint, true, dualEntity, dualEntity,
                ENTITY_FORMAT, entityAndBe, itemId, light, overlay, r, g, b, a);
        check(ok && dualGlint.vertices == citadelVerts && dualEntity.vertices == citadelVerts,
                "Citadel dual mid-batch fault must preserve exact vertex counts on both streams");
        assertBufferPrefixEqual("fault-citadel-dual-glint", refGlint, dualGlint.buffer,
                citadelVerts * POSITION_TEX_STRIDE);
        assertBufferPrefixEqual("fault-citadel-dual-entity", refEntity2, dualEntity.buffer,
                citadelVerts * ENTITY_STRIDE);
        checkedVertices += citadelVerts;

        // 3. Citadel dual mixed-second fault (first emitted via consumer, second throws on cube 2 -> never double-emits first!)
        ByteBuffer mixedGlintBuf = allocateSentinelBuffer(citadelVerts * POSITION_TEX_STRIDE + 64);
        PositionTexReferenceConsumer mixedGlint = new PositionTexReferenceConsumer(mixedGlintBuf, 0);
        UnifiedMockEntityBuffer mixedEntity = new UnifiedMockEntityBuffer(citadelCap, entityId, beId, itemId);
        mixedEntity.throwAfterReserves = 2; // 2 cubes direct, 3rd throws -> disables activeSecond, remaining 13 via consumer
        ok = PackedCitadelGeometry.renderDualShaderCubes(
                citadelCubes, pose, mixedGlint, null, true, mixedEntity, mixedEntity,
                ENTITY_FORMAT, entityAndBe, itemId, light, overlay, r, g, b, a);
        check(ok && mixedGlint.vertices == citadelVerts && mixedEntity.vertices == citadelVerts
                        && mixedEntity.directReserves == 2 && mixedEntity.consumerVertices == 13 * 24,
                "Citadel dual mixed-second fault must not double-emit first or corrupt second");
        assertBufferPrefixEqual("fault-citadel-mixed-glint", refGlint, mixedGlintBuf,
                citadelVerts * POSITION_TEX_STRIDE);
        assertBufferPrefixEqual("fault-citadel-mixed-entity", refEntity2, mixedEntity.buffer,
                citadelVerts * ENTITY_STRIDE);
        checkedVertices += citadelVerts;

        // 4. TacZ part cubes mid-batch fault (14 boxes = 336 verts: batch 1 commits 240 verts, batch 2 throws -> fallback 96 verts)
        BedrockCubeBox taczBox = new BedrockCubeBox(1, 2, -3, 4, 5, 6, 7, 8, 0.25f, false, 32, 64);
        Field boxPolysField = BedrockCubeBox.class.getDeclaredField("polygons");
        boxPolysField.setAccessible(true);
        BedrockPolygon[] taczPolys = (BedrockPolygon[]) boxPolysField.get(taczBox);
        float[] taczPacked = PackedTacZGeometry.pack(taczPolys);
        List<BedrockCube> taczList = new ArrayList<>(14);
        for (int i = 0; i < 14; i++) {
            taczList.add(new TestPackedCube(taczBox, taczPolys, taczPacked));
        }
        int taczVerts = 14 * 24;
        int taczCap = taczVerts * ENTITY_STRIDE + 128;

        ByteBuffer refTacz = allocateSentinelBuffer(taczCap);
        MekalusReferenceEntityConsumer refTaczConsumer = new MekalusReferenceEntityConsumer(
                refTacz, 0, entityId, beId, itemId);
        for (BedrockCube c : taczList) {
            taczBox.compile(pose, refTaczConsumer, light, overlay, r, g, b, a);
        }

        UnifiedMockEntityBuffer taczFault = new UnifiedMockEntityBuffer(taczCap, entityId, beId, itemId);
        taczFault.throwAfterReserves = 1; // batch 1 (10 cubes = 240 verts) direct, batch 2 (4 cubes = 96 verts) throws!
        PackedTacZGeometry.renderPartCubesShader(taczList, taczList.size(), pose, taczFault, taczFault,
                ENTITY_FORMAT, entityAndBe, itemId, light, overlay, r, g, b, a);
        check(taczFault.directReserves == 1 && taczFault.consumerVertices == 4 * 24
                        && taczFault.vertices == taczVerts,
                "TacZ mid-batch fault must commit batch 1 and fallback batch 2 cleanly");
        assertBufferPrefixEqual("fault-tacz-part-midbatch", refTacz, taczFault.buffer, taczVerts * ENTITY_STRIDE);
        checkedVertices += taczVerts;

        // 5. TacZ dual part cubes mid-batch fault + single cube renderShader fault
        ByteBuffer refTaczGlint = allocateSentinelBuffer(taczVerts * POSITION_TEX_STRIDE + 64);
        PositionTexReferenceConsumer taczGlintRef = new PositionTexReferenceConsumer(refTaczGlint, 0);
        ByteBuffer refTaczEnt = allocateSentinelBuffer(taczCap);
        MekalusReferenceEntityConsumer taczEntRef = new MekalusReferenceEntityConsumer(
                refTaczEnt, 0, entityId, beId, itemId);
        for (int i = 0; i < taczList.size(); i++) {
            taczBox.compile(pose, dualReferenceConsumer(taczGlintRef, taczEntRef), light, overlay, r, g, b, a);
        }
        UnifiedMockPositionTexBuffer taczDualGlint = new UnifiedMockPositionTexBuffer(taczVerts * POSITION_TEX_STRIDE + 64);
        UnifiedMockEntityBuffer taczDualEnt = new UnifiedMockEntityBuffer(taczCap, entityId, beId, itemId);
        taczDualEnt.throwAfterReserves = 1;
        PackedTacZGeometry.renderDualPartCubesShader(taczList, taczList.size(), pose,
                taczDualGlint, taczDualGlint, taczDualEnt, taczDualEnt,
                ENTITY_FORMAT, entityAndBe, itemId, light, overlay, r, g, b, a);
        check(taczDualGlint.vertices == taczVerts && taczDualEnt.vertices == taczVerts,
                "TacZ dual mid-batch fault must preserve exact vertex counts on both streams");
        assertBufferPrefixEqual("fault-tacz-dual-glint", refTaczGlint, taczDualGlint.buffer,
                taczVerts * POSITION_TEX_STRIDE);
        assertBufferPrefixEqual("fault-tacz-dual-entity", refTaczEnt, taczDualEnt.buffer,
                taczVerts * ENTITY_STRIDE);
        checkedVertices += taczVerts;

        UnifiedMockEntityBuffer taczSingleFault = new UnifiedMockEntityBuffer(24 * ENTITY_STRIDE + 128,
                entityId, beId, itemId);
        taczSingleFault.throwAfterReserves = 0;
        PackedTacZGeometry.renderShader(taczPacked, pose, taczSingleFault, taczSingleFault,
                ENTITY_FORMAT, entityAndBe, itemId, light, overlay, r, g, b, a);
        check(taczSingleFault.vertices == 24 && taczSingleFault.consumerVertices == 24,
                "TacZ single renderShader fault must fall back cleanly");
        assertBufferPrefixEqual("fault-tacz-single", refTacz, taczSingleFault.buffer, 24 * ENTITY_STRIDE);
        checkedVertices += 24;

        // 6. Post-trip circuit breaker lockout verification
        check(OculusCompat.isShaderEntityDirectTripped(), "Circuit breaker must remain tripped");
        check(!OculusCompat.isShaderEntityDirectAvailable(),
                "isShaderEntityDirectAvailable() must return false once tripped");
        check(OculusCompat.entityVertexFormat() == null,
                "entityVertexFormat() must return null once tripped");
        check(OculusCompat.captureEntityRenderIds() < 0L,
                "captureEntityRenderIds() must return < 0L sentinel once tripped");
        check(OculusCompat.resolveShaderEntityBuffer(taczFault) == null,
                "resolveShaderEntityBuffer() must return null once tripped");
        check(OculusCompat.resolvePositionTexBuffer(taczDualGlint) == null,
                "resolvePositionTexBuffer() must return null once tripped");

        return checkedVertices;
    }

    private static boolean hasWarning(String optimization) {
        for (OptimizationWarnings.Notice notice : OptimizationWarnings.snapshot()) {
            if (optimization.equals(notice.optimization())) {
                return true;
            }
        }
        return false;
    }

    private static void compileCubeReference(BedrockCube cube, BedrockPolygon[] polygons,
                                             PoseStack.Pose pose, VertexConsumer consumer,
                                             int light, int overlay,
                                             float red, float green, float blue, float alpha) {
        boolean hasNull = false;
        if (polygons != null) {
            for (BedrockPolygon polygon : polygons) {
                if (polygon == null) {
                    hasNull = true;
                    break;
                }
            }
        }
        if (!hasNull) {
            cube.compile(pose, consumer, light, overlay, red, green, blue, alpha);
            return;
        }
        // Replicates TacZ 1.2.0+ BedrockCubePerFace.compile skipping null culled faces.
        Matrix4f poseMat = pose.m_252922_();
        Matrix3f normalMat = pose.m_252943_();
        for (BedrockPolygon polygon : polygons) {
            if (polygon == null) {
                continue;
            }
            Vector3f normal = new Vector3f(polygon.normal).mul(normalMat);
            float nx = normal.x(), ny = normal.y(), nz = normal.z();
            for (BedrockVertex vertex : polygon.vertices) {
                Vector4f pos = new Vector4f(
                        vertex.pos.x() / 16.0f, vertex.pos.y() / 16.0f, vertex.pos.z() / 16.0f, 1.0f).mul(poseMat);
                consumer.m_5954_(pos.x(), pos.y(), pos.z(), red, green, blue, alpha,
                        vertex.u, vertex.v, overlay, light, nx, ny, nz);
            }
        }
    }

    private static FaceUVsItem createPerFaceUVs(int activeFaces) throws Exception {
        Field uvField = FaceItem.class.getDeclaredField("uv");
        Field uvSizeField = FaceItem.class.getDeclaredField("uvSize");
        uvField.setAccessible(true);
        uvSizeField.setAccessible(true);
        String[] faceNames = {"north", "east", "south", "west", "up", "down"};
        FaceUVsItem uvs = new FaceUVsItem();
        for (int i = 0; i < 6; i++) {
            FaceItem face;
            if (i < activeFaces) {
                face = new FaceItem();
                uvField.set(face, new float[] {i * 4.0f, i * 3.0f});
                uvSizeField.set(face, new float[] {8.0f + i, 6.0f + i});
            } else {
                face = FaceItem.EMPTY;
            }
            Field f = FaceUVsItem.class.getDeclaredField(faceNames[i]);
            f.setAccessible(true);
            f.set(uvs, face);
        }
        return uvs;
    }

    private static List<PoseStack.Pose> createTestPoses() throws Exception {
        var ctor = PoseStack.Pose.class.getDeclaredConstructor(Matrix4f.class, Matrix3f.class);
        ctor.setAccessible(true);
        return List.of(
                ctor.newInstance(new Matrix4f(), new Matrix3f()),
                ctor.newInstance(
                        new Matrix4f().translation(-3.2f, 1.8f, 9.5f).rotateXYZ(0.35f, -0.82f, 1.14f).scale(1.4f, 0.8f, -1.2f),
                        new Matrix3f().rotationXYZ(0.35f, -0.82f, 1.14f).scale(0.71f, 1.25f, -0.83f)),
                ctor.newInstance(
                        new Matrix4f().perspective(1.05f, 1.77f, 0.05f, 256.0f),
                        new Matrix3f().rotationY(-1.9f)));
    }

    private static ByteBuffer allocateSentinelBuffer(int capacity) {
        ByteBuffer buf = ByteBuffer.allocateDirect(capacity).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < capacity; i++) {
            buf.put(i, (byte) ((i * 31 + 0xA5) & 0xFF));
        }
        return buf;
    }

    private static void assertBuffersEqual(String label, ByteBuffer expected, ByteBuffer actual, int length) {
        assertBufferPrefixEqual(label, expected, actual, length);
    }

    private static void assertBufferPrefixEqual(String label, ByteBuffer expected, ByteBuffer actual, int length) {
        for (int i = 0; i < length; i++) {
            byte eb = expected.get(i);
            byte ab = actual.get(i);
            if (eb != ab) {
                int vertex = i / ENTITY_STRIDE;
                int offset = i % ENTITY_STRIDE;
                throw new AssertionError("Byte mismatch (" + label + ") at byte " + i
                        + " (v=" + vertex + ", off=" + offset + "): expected=0x"
                        + Integer.toHexString(eb & 0xFF) + " actual=0x" + Integer.toHexString(ab & 0xFF));
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static AdvancedModelBox allocateDummyAdvancedModelBox() throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Method allocateInstance = unsafeClass.getMethod("allocateInstance", Class.class);
        AdvancedModelBox box = (AdvancedModelBox) allocateInstance.invoke(unsafe, AdvancedModelBox.class);
        box.cubeList = new ObjectArrayList<>();
        box.childModels = new ObjectArrayList<>();
        return box;
    }

    private static VertexConsumer dualReferenceConsumer(VertexConsumer first, VertexConsumer second) {
        return new VertexConsumer() {
            @Override public VertexConsumer m_5483_(double x, double y, double z) { first.m_5483_(x, y, z); second.m_5483_(x, y, z); return this; }
            @Override public VertexConsumer m_6122_(int r, int g, int b, int a) { first.m_6122_(r, g, b, a); second.m_6122_(r, g, b, a); return this; }
            @Override public VertexConsumer m_7421_(float u, float v) { first.m_7421_(u, v); second.m_7421_(u, v); return this; }
            @Override public VertexConsumer m_7122_(int u, int v) { first.m_7122_(u, v); second.m_7122_(u, v); return this; }
            @Override public VertexConsumer m_7120_(int u, int v) { first.m_7120_(u, v); second.m_7120_(u, v); return this; }
            @Override public VertexConsumer m_5601_(float x, float y, float z) { first.m_5601_(x, y, z); second.m_5601_(x, y, z); return this; }
            @Override public void m_5752_() { first.m_5752_(); second.m_5752_(); }
            @Override public void m_7404_(int r, int g, int b, int a) { first.m_7404_(r, g, b, a); second.m_7404_(r, g, b, a); }
            @Override public void m_141991_() { first.m_141991_(); second.m_141991_(); }
            @Override public void m_5954_(float x, float y, float z, float r, float g, float b, float a,
                                          float u, float v, int overlay, int light, float nx, float ny, float nz) {
                first.m_5954_(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
                second.m_5954_(x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
            }
        };
    }

    /**
     * Exact instruction-for-instruction replica of vanilla {@code BufferBuilder} + Mekalus
     * {@code MixinBufferBuilder.iris$beforeNext} + {@code fillExtendedData(4)} calling real
     * Mekalus {@link BufferBuilderPolygonView}, {@link NormalHelper}, and {@link NormI8}.
     */
    private static class MekalusReferenceEntityConsumer implements VertexConsumer {
        ByteBuffer buffer;
        int nextByte;
        int vertices;
        int irisVertexCount;
        final short entityId;
        final short blockEntityId;
        final short itemId;
        private final BufferBuilderPolygonView polygon = new BufferBuilderPolygonView();
        private final Vector3f normal = new Vector3f();

        MekalusReferenceEntityConsumer(ByteBuffer buffer, int startByte,
                                       short entityId, short blockEntityId, short itemId) {
            this.buffer = buffer;
            this.nextByte = startByte;
            this.entityId = entityId;
            this.blockEntityId = blockEntityId;
            this.itemId = itemId;
        }

        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            buffer.putFloat(nextByte, (float) x);
            buffer.putFloat(nextByte + 4, (float) y);
            buffer.putFloat(nextByte + 8, (float) z);
            nextByte += 12;
            return this;
        }

        @Override
        public VertexConsumer m_6122_(int r, int g, int b, int a) {
            buffer.put(nextByte, (byte) r);
            buffer.put(nextByte + 1, (byte) g);
            buffer.put(nextByte + 2, (byte) b);
            buffer.put(nextByte + 3, (byte) a);
            nextByte += 4;
            return this;
        }

        @Override
        public VertexConsumer m_7421_(float u, float v) {
            buffer.putFloat(nextByte, u);
            buffer.putFloat(nextByte + 4, v);
            nextByte += 8;
            return this;
        }

        @Override
        public VertexConsumer m_7122_(int u, int v) {
            buffer.putShort(nextByte, (short) u);
            buffer.putShort(nextByte + 2, (short) v);
            nextByte += 4;
            return this;
        }

        @Override
        public VertexConsumer m_7120_(int u, int v) {
            buffer.putShort(nextByte, (short) u);
            buffer.putShort(nextByte + 2, (short) v);
            nextByte += 4;
            return this;
        }

        @Override
        public VertexConsumer m_5601_(float x, float y, float z) {
            buffer.put(nextByte, packNormalByte(x));
            buffer.put(nextByte + 1, packNormalByte(y));
            buffer.put(nextByte + 2, packNormalByte(z));
            nextByte += 4; // 3B Normal + 1B Padding
            return this;
        }

        private static byte packNormalByte(float v) {
            float clamped = v < -1.0f ? -1.0f : Math.min(v, 1.0f);
            return (byte) (((int) (clamped * 127.0f)) & 0xFF);
        }

        @Override
        public void m_5752_() {
            // Exact MixinBufferBuilder.iris$beforeNext on non-terrain ENTITY_FORMAT:
            buffer.putShort(nextByte, entityId);
            buffer.putShort(nextByte + 2, blockEntityId);
            buffer.putShort(nextByte + 4, itemId);
            nextByte += 6;
            buffer.putFloat(nextByte, 0.0f);
            buffer.putFloat(nextByte + 4, 0.0f);
            nextByte += 8;
            buffer.putInt(nextByte, 0);
            nextByte += 6; // 4B Tangent + 2B Padding2 (left untouched)

            irisVertexCount++;
            if (irisVertexCount == 4) {
                fillExtendedData();
            }
            vertices++;
        }

        private void fillExtendedData() {
            irisVertexCount = 0;
            polygon.setup(buffer, nextByte, ENTITY_STRIDE, 4);
            float midU = 0.0f;
            float midV = 0.0f;
            for (int i = 0; i < 4; i++) {
                midU += polygon.u(i);
                midV += polygon.v(i);
            }
            midU /= 4.0f;
            midV /= 4.0f;

            NormalHelper.computeFaceNormal(normal, polygon);
            int packedNormal = NormI8.pack(normal.x, normal.y, normal.z, 0.0f);
            int tangent = NormalHelper.computeTangent(normal.x, normal.y, normal.z, polygon);
            for (int i = 0; i < 4; i++) {
                buffer.putFloat(nextByte - 14 - ENTITY_STRIDE * i, midU);
                buffer.putFloat(nextByte - 10 - ENTITY_STRIDE * i, midV);
                buffer.putInt(nextByte - 24 - ENTITY_STRIDE * i, packedNormal);
                buffer.putInt(nextByte - 6 - ENTITY_STRIDE * i, tangent);
            }
        }

        @Override public void m_7404_(int r, int g, int b, int a) { throw new UnsupportedOperationException(); }
        @Override public void m_141991_() {}
    }

    private static class PositionTexReferenceConsumer implements VertexConsumer {
        final ByteBuffer buffer;
        int nextByte;
        int vertices;

        PositionTexReferenceConsumer(ByteBuffer buffer, int startByte) {
            this.buffer = buffer;
            this.nextByte = startByte;
        }

        @Override
        public VertexConsumer m_5483_(double x, double y, double z) {
            buffer.putFloat(nextByte, (float) x);
            buffer.putFloat(nextByte + 4, (float) y);
            buffer.putFloat(nextByte + 8, (float) z);
            nextByte += 12;
            return this;
        }

        @Override public VertexConsumer m_6122_(int r, int g, int b, int a) { return this; }

        @Override
        public VertexConsumer m_7421_(float u, float v) {
            buffer.putFloat(nextByte, u);
            buffer.putFloat(nextByte + 4, v);
            nextByte += 8;
            return this;
        }

        @Override public VertexConsumer m_7122_(int u, int v) { return this; }
        @Override public VertexConsumer m_7120_(int u, int v) { return this; }
        @Override public VertexConsumer m_5601_(float x, float y, float z) { return this; }
        @Override public void m_5752_() { vertices++; }
        @Override public void m_7404_(int r, int g, int b, int a) {}
        @Override public void m_141991_() {}
    }

    private static final class MockQuadBuffer implements ShaderEntityBufferAccess {
        final VertexFormat expectedFormat;
        final int expectedStride;
        ByteBuffer buffer;
        int nextByte;
        int vertices;
        int reserves;
        int failAfterReserves = Integer.MAX_VALUE;

        MockQuadBuffer(VertexFormat expectedFormat, int expectedStride, int initialCapacity) {
            this.expectedFormat = expectedFormat;
            this.expectedStride = expectedStride;
            this.buffer = allocateSentinelBuffer(initialCapacity);
        }

        @Override
        public long stannum$reserveQuads(VertexFormat format, int stride, int count) {
            if (reserves >= failAfterReserves || format != expectedFormat || stride != expectedStride
                    || count <= 0 || (count & 3) != 0 || count > 1024) {
                return 0;
            }
            reserves++;
            int needed = (count + 1) * stride;
            if (nextByte + needed > buffer.capacity()) {
                int newCap = Math.max(buffer.capacity() * 2, nextByte + needed);
                ByteBuffer grown = allocateSentinelBuffer(newCap);
                for (int i = 0; i < nextByte; i++) {
                    grown.put(i, buffer.get(i));
                }
                buffer = grown;
            }
            return MemoryUtil.memAddress(buffer, nextByte);
        }

        @Override
        public void stannum$commitQuads(int stride, int count) {
            check(stride == expectedStride, "Unexpected commit stride");
            nextByte += count * stride;
            vertices += count;
        }
    }

    private static final class UnifiedMockEntityBuffer extends MekalusReferenceEntityConsumer
            implements ShaderEntityBufferAccess {
        int directReserves;
        int consumerVertices;
        int throwAfterReserves = Integer.MAX_VALUE;

        UnifiedMockEntityBuffer(int capacity, short entityId, short blockEntityId, short itemId) {
            super(allocateSentinelBuffer(capacity), 0, entityId, blockEntityId, itemId);
        }

        @Override
        public void m_5752_() {
            super.m_5752_();
            consumerVertices++;
        }

        @Override
        public long stannum$reserveQuads(VertexFormat format, int stride, int count) {
            if (directReserves >= throwAfterReserves) {
                throw new LinkageError("Simulated runtime Oculus/BufferBuilder fault");
            }
            if (format != ENTITY_FORMAT || stride != ENTITY_STRIDE
                    || count <= 0 || (count & 3) != 0 || count > 1024 || irisVertexCount != 0) {
                return 0;
            }
            directReserves++;
            return MemoryUtil.memAddress(buffer, nextByte);
        }

        @Override
        public void stannum$commitQuads(int stride, int count) {
            nextByte += count * stride;
            vertices += count;
        }
    }

    private static final class UnifiedMockPositionTexBuffer extends PositionTexReferenceConsumer
            implements ShaderEntityBufferAccess {
        int directReserves;

        UnifiedMockPositionTexBuffer(int capacity) {
            super(allocateSentinelBuffer(capacity), 0);
        }

        @Override
        public long stannum$reserveQuads(VertexFormat format, int stride, int count) {
            if (format != DefaultVertexFormat.f_85817_ || stride != POSITION_TEX_STRIDE
                    || count <= 0 || (count & 3) != 0 || count > 1024) {
                return 0;
            }
            directReserves++;
            return MemoryUtil.memAddress(buffer, nextByte);
        }

        @Override
        public void stannum$commitQuads(int stride, int count) {
            nextByte += count * stride;
            vertices += count;
        }
    }

    private static final class SimulatedBufferBuilderState {
        ByteBuffer buffer = ByteBuffer.allocateDirect(4096).order(ByteOrder.LITTLE_ENDIAN);
        int nextElementByte;
        int vertices;
        VertexFormatElement currentElement = DefaultVertexFormat.f_85804_;
        int elementIndex;
        VertexFormat format = ENTITY_FORMAT;
        VertexFormat.Mode mode = VertexFormat.Mode.QUADS;
        boolean building = true;
        boolean indexOnly;
        boolean defaultColorSet;
        boolean irisExtending = true;
        boolean irisIsTerrain;
        boolean irisInjectNormalAndUV1;
        int irisVertexCount;
        int sodiumWrittenAttributes;

        void reset(VertexFormat newFormat, boolean extending) {
            nextElementByte = 0;
            vertices = 0;
            currentElement = DefaultVertexFormat.f_85804_;
            elementIndex = 0;
            format = newFormat;
            mode = VertexFormat.Mode.QUADS;
            building = true;
            indexOnly = false;
            defaultColorSet = false;
            irisExtending = extending;
            irisIsTerrain = false;
            irisInjectNormalAndUV1 = false;
            irisVertexCount = 0;
            sodiumWrittenAttributes = 0;
        }

        long tryReserve(VertexFormat expectedFormat, int stride, int count) {
            if (sodiumWrittenAttributes != 0) return 0;
            if (!irisExtending || irisIsTerrain || irisInjectNormalAndUV1 || irisVertexCount != 0) return 0;
            if (ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN || expectedFormat == null || stride <= 0
                    || count <= 0 || (count & 3) != 0 || count > 1024
                    || !building || indexOnly || defaultColorSet
                    || elementIndex != 0 || currentElement != DefaultVertexFormat.f_85804_
                    || mode != VertexFormat.Mode.QUADS || format != expectedFormat
                    || nextElementByte < 0 || buffer == null || !buffer.isDirect()
                    || buffer.order() != ByteOrder.LITTLE_ENDIAN) {
                return 0;
            }
            long bytes = (long) (count + 1) * stride;
            long end = (long) nextElementByte + bytes;
            if (bytes > Integer.MAX_VALUE || end > Integer.MAX_VALUE || end > buffer.capacity()) {
                return 0;
            }
            return MemoryUtil.memAddress(buffer, nextElementByte);
        }
    }

    private static final class PackedTestBox extends TabulaModelRenderUtils.ModelBox
            implements PackedCitadelGeometry.Holder {
        private final float[] packed;

        private PackedTestBox(int texOffX, int texOffY, float x, float y, float z,
                              float w, float h, float d, float dx, float dy, float dz,
                              boolean mirror, float texW, float texH) {
            super(texOffX, texOffY, x, y, z, w, h, d, dx, dy, dz, mirror, texW, texH);
            this.packed = PackedCitadelGeometry.pack(
                    texOffX, texOffY, x, y, z, w, h, d, dx, dy, dz, mirror, texW, texH);
        }

        @Override
        public float[] stannum$packedGeometry() {
            return packed;
        }
    }

    private record TestPackedCube(BedrockCube delegate, BedrockPolygon[] polygons, float[] packed)
            implements BedrockCube, PackedTacZGeometry.Holder {
        @Override
        public float[] stannum$packedGeometry() {
            return packed;
        }

        @Override
        public void compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                            float red, float green, float blue, float alpha) {
            PackedTacZGeometry.render(packed, pose, consumer, light, overlay, red, green, blue, alpha);
        }
    }
}
