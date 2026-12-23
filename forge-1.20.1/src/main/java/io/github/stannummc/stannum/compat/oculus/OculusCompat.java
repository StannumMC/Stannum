package io.github.stannummc.stannum.compat.oculus;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.compat.ShaderEntityBufferAccess;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.mixin.embeddium.TacZSodiumConsumerAccess;
import me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import net.irisshaders.iris.vertices.IrisExtendedBufferBuilder;
import net.irisshaders.iris.vertices.IrisVertexFormats;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.MethodNode;

import java.nio.ByteOrder;
import java.util.List;

/**
 * Classloader-safe bridge for Oculus / Mekalus shader state, 56-byte {@code IrisVertexFormats.ENTITY}
 * contract verification, and {@link BufferBuilder} / {@link SodiumBufferBuilder} unwrapping.
 *
 * All {@code net.irisshaders.*} and {@code me.jellysquid.mods.sodium.*} references are isolated
 * inside dedicated nested bridge classes so this class can be safely loaded when Oculus/Mekalus
 * or Embeddium/Sodium is absent.
 */
public final class OculusCompat {
    public static final boolean SHADER_ENTITY_DIRECT_ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.shaderEntityDirectQuads", "true"));

    public static final int ENTITY_STRIDE = 56;
    public static final int POSITION_TEX_STRIDE = 20;

    private static final boolean NATIVE_LITTLE_ENDIAN = ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN;
    private static final boolean LOADED = detectOculus();
    private static final boolean SODIUM_LOADED = isResourcePresent(
            "me/jellysquid/mods/sodium/client/render/vertex/buffer/SodiumBufferBuilder.class");

    private static volatile boolean shaderEntityTripped;
    private static volatile boolean sodiumUnwrapTripped;
    private static volatile boolean irisApiTripped;
    private static volatile boolean irisExtendedTripped;

    private static final String MIXIN_BUFFER_BUILDER = "net.irisshaders.iris.mixin.vertices.MixinBufferBuilder";
    private static final String MIXIN_SODIUM_BUFFER_BUILDER =
            "net.irisshaders.iris.compat.sodium.mixin.vertex_format.MixinSodiumBufferBuilder";
    private static final String IRIS_VERTEX_FORMATS = "net.irisshaders.iris.vertices.IrisVertexFormats";
    private static final String IRIS_EXTENDED_BUILDER = "net.irisshaders.iris.vertices.IrisExtendedBufferBuilder";
    private static final String NORMAL_HELPER = "net.irisshaders.iris.vertices.NormalHelper";
    private static final String NORM_I8 = "net.irisshaders.iris.vertices.NormI8";
    private static final String CAPTURED_STATE = "net.irisshaders.iris.uniforms.CapturedRenderingState";
    private static final String FORMAT_DESC = "Lcom/mojang/blaze3d/vertex/VertexFormat;";
    private static final String MODE_DESC = "Lcom/mojang/blaze3d/vertex/VertexFormat$Mode;";
    private static final String ELEMENT_DESC = "Lcom/mojang/blaze3d/vertex/VertexFormatElement;";
    private static final String CALLBACK_DESC = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    private OculusCompat() {}

    private static boolean detectOculus() {
        try {
            ModList modList = ModList.get();
            if (modList != null && modList.isLoaded("oculus")) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            LoadingModList loading = FMLLoader.getLoadingModList();
            if (loading != null && loading.getModFileById("oculus") != null) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        ClassLoader cl = OculusCompat.class.getClassLoader();
        return cl != null && cl.getResource("net/irisshaders/iris/api/v0/IrisApi.class") != null;
    }

    private static boolean isResourcePresent(String resourcePath) {
        ClassLoader cl = OculusCompat.class.getClassLoader();
        return cl != null && cl.getResource(resourcePath) != null;
    }

    public static boolean isLoaded() {
        return LOADED;
    }

    public static boolean isShaderEntityDirectTripped() {
        return shaderEntityTripped;
    }

    public static void tripShaderEntityDirect(String target, Throwable failure) {
        shaderEntityTripped = true;
        if (failure != null) {
            OptimizationWarnings.fallback("shaderEntityDirectQuads", target, failure);
        }
    }

    public static boolean isShaderPackInUse() {
        if (!LOADED || irisApiTripped) {
            return false;
        }
        try {
            return IrisApiBridge.isShaderPackInUse();
        } catch (Throwable failure) {
            return handleIrisApiFailure(failure);
        }
    }

    private static boolean handleIrisApiFailure(Throwable failure) {
        irisApiTripped = true;
        OptimizationWarnings.fallback("oculusShaderState", "IrisApi.isShaderPackInUse", failure);
        return false;
    }

    public static boolean isShaderEntityDirectAvailable() {
        if (!SHADER_ENTITY_DIRECT_ENABLED || !NATIVE_LITTLE_ENDIAN || !LOADED || shaderEntityTripped) {
            return false;
        }
        try {
            return IrisEntityBridge.DIRECT_AVAILABLE;
        } catch (Throwable failure) {
            tripShaderEntityDirect("OculusCompat.init", failure);
            return false;
        }
    }

    public static VertexFormat entityVertexFormat() {
        if (!isShaderEntityDirectAvailable()) {
            return null;
        }
        try {
            return IrisEntityBridge.ENTITY_FORMAT;
        } catch (Throwable failure) {
            tripShaderEntityDirect("OculusCompat.entityVertexFormat", failure);
            return null;
        }
    }

    /**
     * Captures {@code (entityId, blockEntityId, itemId)} in a single non-negative 48-bit {@code long}:
     * low 32 bits = {@code (entity & 0xFFFF) | ((blockEntity & 0xFFFF) << 16)}, bits 32..47 = {@code item & 0xFFFF}.
     * Returns {@code -1L} and trips the circuit breaker on any unexpected failure.
     */
    public static long captureEntityRenderIds() {
        if (!isShaderEntityDirectAvailable()) {
            return -1L;
        }
        try {
            return IrisEntityBridge.captureEntityRenderIds();
        } catch (Throwable failure) {
            tripShaderEntityDirect("OculusCompat.captureEntityRenderIds", failure);
            return -1L;
        }
    }

    public static int capturedEntityAndBlockEntity() {
        if (!isShaderEntityDirectAvailable()) {
            return 0;
        }
        try {
            return IrisEntityBridge.capturedEntityAndBlockEntity();
        } catch (Throwable failure) {
            tripShaderEntityDirect("OculusCompat.capturedEntityAndBlockEntity", failure);
            return 0;
        }
    }

    public static short capturedItem() {
        if (!isShaderEntityDirectAvailable()) {
            return 0;
        }
        try {
            return IrisEntityBridge.capturedItem();
        } catch (Throwable failure) {
            tripShaderEntityDirect("OculusCompat.capturedItem", failure);
            return 0;
        }
    }

    /**
     * Unwraps an exact {@link BufferBuilder} or clean {@link SodiumBufferBuilder} (with
     * {@code writtenAttributes == 0}). Never unwraps arbitrary wrappers such as
     * {@code SpriteCoordinateExpander}, {@code UnshadedVertexConsumer}, or {@code SheetedDecalTextureGenerator}.
     */
    public static BufferBuilder unwrapCleanBufferBuilder(VertexConsumer consumer) {
        if (consumer == null) {
            return null;
        }
        if (consumer.getClass() == BufferBuilder.class) {
            return (BufferBuilder) consumer;
        }
        if (SODIUM_LOADED && !sodiumUnwrapTripped) {
            try {
                return SodiumBridge.unwrapClean(consumer);
            } catch (Throwable failure) {
                sodiumUnwrapTripped = true;
                OptimizationWarnings.fallback("shaderEntitySodiumUnwrap",
                        "SodiumBufferBuilder.unwrapClean", failure);
            }
        }
        return null;
    }

    /**
     * Resolves a clean 56-byte {@code IrisVertexFormats.ENTITY} direct quad target on either
     * Main Pass or Shadow Pass. Returns {@code null} on any invariant mismatch or fault.
     */
    public static ShaderEntityBufferAccess resolveShaderEntityBuffer(VertexConsumer consumer) {
        if (!isShaderEntityDirectAvailable()) {
            return null;
        }
        BufferBuilder builder = unwrapCleanBufferBuilder(consumer);
        if (builder == null || !(builder instanceof ShaderEntityBufferAccess access)) {
            return null;
        }
        try {
            return IrisEntityBridge.isCleanEntityQuadBuilder(builder) ? access : null;
        } catch (Throwable failure) {
            tripShaderEntityDirect("OculusCompat.resolveShaderEntityBuffer", failure);
            return null;
        }
    }

    /**
     * Resolves a clean 20-byte {@code DefaultVertexFormat.POSITION_TEX} direct quad target
     * (e.g. enchanted glint stream in {@code VertexMultiConsumer$Double}) when not Iris-extended.
     */
    public static ShaderEntityBufferAccess resolvePositionTexBuffer(VertexConsumer consumer) {
        if (!NATIVE_LITTLE_ENDIAN || shaderEntityTripped) {
            return null;
        }
        BufferBuilder builder = unwrapCleanBufferBuilder(consumer);
        if (builder == null || !(builder instanceof ShaderEntityBufferAccess access)) {
            return null;
        }
        if (LOADED && isExtendedBufferBuilder(builder)) {
            return null;
        }
        return access;
    }

    public static boolean isExtendedBuffer(VertexConsumer consumer) {
        if (!LOADED) {
            return false;
        }
        BufferBuilder builder = unwrapCleanBufferBuilder(consumer);
        if (builder == null) {
            return isShaderPackInUse();
        }
        return isExtendedBufferBuilder(builder);
    }

    public static boolean isExtendedBufferBuilder(BufferBuilder builder) {
        if (!LOADED) {
            return false;
        }
        if (irisExtendedTripped) {
            return true;
        }
        if (builder == null) {
            return isShaderPackInUse();
        }
        try {
            return IrisExtendedBridge.isExtendingOrUnknown(builder);
        } catch (Throwable failure) {
            irisExtendedTripped = true;
            OptimizationWarnings.fallback("oculusExtendedCheck",
                    "IrisExtendedBufferBuilder.iris$extending", failure);
            return true;
        }
    }

    /**
     * Verifies the runtime {@code IrisVertexFormats.ENTITY} layout has exact 56-byte stride
     * and exact 11 elements at byte offsets 0, 12, 16, 24, 28, 32, 35, 36, 42, 50, 54.
     */
    public static boolean matchesEntityLayout(VertexFormat format,
                                              VertexFormatElement entityIdElement,
                                              VertexFormatElement midTextureElement,
                                              VertexFormatElement tangentElement) {
        if (format == null || entityIdElement == null || midTextureElement == null || tangentElement == null) {
            return false;
        }
        var elements = format.m_86023_();
        return format.m_86020_() == ENTITY_STRIDE
                && elements.size() == 11
                && elements.get(0) == DefaultVertexFormat.f_85804_ && elements.get(0).m_86050_() == 12
                && elements.get(1) == DefaultVertexFormat.f_85805_ && elements.get(1).m_86050_() == 4
                && elements.get(2) == DefaultVertexFormat.f_85806_ && elements.get(2).m_86050_() == 8
                && elements.get(3) == DefaultVertexFormat.f_85807_ && elements.get(3).m_86050_() == 4
                && elements.get(4) == DefaultVertexFormat.f_85808_ && elements.get(4).m_86050_() == 4
                && elements.get(5) == DefaultVertexFormat.f_85809_ && elements.get(5).m_86050_() == 3
                && elements.get(6) == DefaultVertexFormat.f_85810_ && elements.get(6).m_86050_() == 1
                && elements.get(7) == entityIdElement && elements.get(7).m_86050_() == 6
                && elements.get(8) == midTextureElement && elements.get(8).m_86050_() == 8
                && elements.get(9) == tangentElement && elements.get(9).m_86050_() == 4
                && elements.get(10).m_86048_() == VertexFormatElement.Usage.PADDING
                && elements.get(10).m_86050_() == 2;
    }

    /**
     * Verifies the Mekalus/Oculus bytecode contract required for bit-exact 56-byte entity quad writing.
     * Used both at lazy runtime initialization and in offline {@link BytecodeProbe} tests.
     */
    public static boolean matchesBytecodeContract(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        boolean coreFields = probe.hasField(IRIS_VERTEX_FORMATS, "ENTITY", FORMAT_DESC)
                && probe.hasField(IRIS_VERTEX_FORMATS, "ENTITY_ID_ELEMENT", ELEMENT_DESC)
                && probe.hasField(IRIS_VERTEX_FORMATS, "MID_TEXTURE_ELEMENT", ELEMENT_DESC)
                && probe.hasField(IRIS_VERTEX_FORMATS, "TANGENT_ELEMENT", ELEMENT_DESC)
                && probe.hasField(IRIS_VERTEX_FORMATS, "PADDING_SHORT", ELEMENT_DESC)
                && probe.hasField(CAPTURED_STATE, "INSTANCE", "Lnet/irisshaders/iris/uniforms/CapturedRenderingState;")
                && probe.hasMethod(CAPTURED_STATE, "getCurrentRenderedEntity", "()I")
                && probe.hasMethod(CAPTURED_STATE, "getCurrentRenderedBlockEntity", "()I")
                && probe.hasMethod(CAPTURED_STATE, "getCurrentRenderedItem", "()I");
        if (!coreFields) {
            return false;
        }

        boolean extendedInterface = probe.hasMethod(IRIS_EXTENDED_BUILDER, "iris$format", "()" + FORMAT_DESC)
                && probe.hasMethod(IRIS_EXTENDED_BUILDER, "iris$mode", "()" + MODE_DESC)
                && probe.hasMethod(IRIS_EXTENDED_BUILDER, "iris$extending", "()Z")
                && probe.hasMethod(IRIS_EXTENDED_BUILDER, "iris$isTerrain", "()Z")
                && probe.hasMethod(IRIS_EXTENDED_BUILDER, "iris$injectNormalAndUV1", "()Z")
                && probe.hasMethod(IRIS_EXTENDED_BUILDER, "iris$vertexCount", "()I");
        if (!extendedInterface) {
            return false;
        }

        boolean normalMath = probe.hasMethod(NORMAL_HELPER, "computeFaceNormal",
                "(Lorg/joml/Vector3f;Lnet/irisshaders/iris/vertices/views/QuadView;)V")
                && probe.hasMethod(NORMAL_HELPER, "computeTangent",
                "(FFFLnet/irisshaders/iris/vertices/views/TriView;)I")
                && probe.hasMethod(NORM_I8, "pack", "(FFFF)I");
        if (!normalMath) {
            return false;
        }

        boolean beforeNextOk = probe.methodCalls(MIXIN_BUFFER_BUILDER, "iris$beforeNext", CALLBACK_DESC,
                CAPTURED_STATE, "getCurrentRenderedEntity", "()I")
                && probe.methodCalls(MIXIN_BUFFER_BUILDER, "iris$beforeNext", CALLBACK_DESC,
                CAPTURED_STATE, "getCurrentRenderedBlockEntity", "()I")
                && probe.methodCalls(MIXIN_BUFFER_BUILDER, "iris$beforeNext", CALLBACK_DESC,
                CAPTURED_STATE, "getCurrentRenderedItem", "()I")
                && probe.methodCalls(MIXIN_BUFFER_BUILDER, "iris$beforeNext", CALLBACK_DESC,
                MIXIN_BUFFER_BUILDER, "fillExtendedData", "(I)V");
        if (!beforeNextOk) {
            return false;
        }

        boolean fillExtendedOk = probe.methodCalls(MIXIN_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                NORMAL_HELPER, "computeFaceNormal",
                "(Lorg/joml/Vector3f;Lnet/irisshaders/iris/vertices/views/QuadView;)V")
                && probe.methodCalls(MIXIN_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                NORM_I8, "pack", "(FFFF)I")
                && probe.methodCalls(MIXIN_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                NORMAL_HELPER, "computeTangent",
                "(FFFLnet/irisshaders/iris/vertices/views/TriView;)I")
                && probe.resolveMethod(MIXIN_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                OculusCompat::hasEntityFillOffsets) != null;
        if (!fillExtendedOk) {
            return false;
        }

        if (probe.hasClass(MIXIN_SODIUM_BUFFER_BUILDER)) {
            boolean sodiumOk = probe.methodCalls(MIXIN_SODIUM_BUFFER_BUILDER, "onEndVertex", CALLBACK_DESC,
                    MIXIN_SODIUM_BUFFER_BUILDER, "fillExtendedData", "(I)V")
                    && probe.methodCalls(MIXIN_SODIUM_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                    NORMAL_HELPER, "computeFaceNormal",
                    "(Lorg/joml/Vector3f;Lnet/irisshaders/iris/vertices/views/QuadView;)V")
                    && probe.methodCalls(MIXIN_SODIUM_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                    NORM_I8, "pack", "(FFFF)I")
                    && probe.methodCalls(MIXIN_SODIUM_BUFFER_BUILDER, "fillExtendedData", "(I)V",
                    NORMAL_HELPER, "computeTangent",
                    "(FFFLnet/irisshaders/iris/vertices/views/TriView;)I");
            if (!sodiumOk) {
                return false;
            }
        }
        return true;
    }

    /**
     * Verifies the non-terrain entity offset block in {@code MixinBufferBuilder.fillExtendedData(int)}:
     * {@code midUOffset = 14 (56-14=42)}, {@code midVOffset = 10 (56-10=46)},
     * {@code normalOffset = 24 (56-24=32)}, {@code tangentOffset = 6 (56-6=50)}.
     */
    private static boolean hasEntityFillOffsets(MethodNode method) {
        BytecodeInstructions body = BytecodeInstructions.of(method);
        var sequence = List.<java.util.function.Predicate<org.objectweb.asm.tree.AbstractInsnNode>>of(
                insn -> BytecodeInstructions.isInt(insn, 14),
                BytecodeInstructions.opcode(Opcodes.ISTORE),
                insn -> BytecodeInstructions.isInt(insn, 10),
                BytecodeInstructions.opcode(Opcodes.ISTORE),
                insn -> BytecodeInstructions.isInt(insn, 24),
                BytecodeInstructions.opcode(Opcodes.ISTORE),
                insn -> BytecodeInstructions.isInt(insn, 6),
                BytecodeInstructions.opcode(Opcodes.ISTORE));
        for (int i = 0; i < body.code().length; i++) {
            if (body.matches(i, sequence)) {
                return true;
            }
        }
        return false;
    }

    private static final class SodiumBridge {
        private static BufferBuilder unwrapClean(VertexConsumer consumer) {
            if (consumer.getClass() != SodiumBufferBuilder.class) {
                return null;
            }
            SodiumBufferBuilder sodium = (SodiumBufferBuilder) consumer;
            if (!((Object) sodium instanceof TacZSodiumConsumerAccess access)
                    || access.stannum$writtenAttributes() != 0) {
                return null;
            }
            BufferBuilder original = sodium.getOriginalBufferBuilder();
            return original != null && original.getClass() == BufferBuilder.class ? original : null;
        }
    }

    private static final class IrisApiBridge {
        private static boolean isShaderPackInUse() {
            return IrisApi.getInstance().isShaderPackInUse();
        }
    }

    private static final class IrisExtendedBridge {
        private static boolean isExtendingOrUnknown(BufferBuilder builder) {
            if (builder instanceof IrisExtendedBufferBuilder iris) {
                return iris.iris$extending();
            }
            return OculusCompat.isShaderPackInUse();
        }
    }

    private static final class IrisEntityBridge {
        private static final VertexFormat ENTITY_FORMAT = IrisVertexFormats.ENTITY;
        private static final boolean LAYOUT_VALID = matchesEntityLayout(
                ENTITY_FORMAT,
                IrisVertexFormats.ENTITY_ID_ELEMENT,
                IrisVertexFormats.MID_TEXTURE_ELEMENT,
                IrisVertexFormats.TANGENT_ELEMENT);
        private static final boolean BYTECODE_VALID = verifyRuntimeBytecode();
        private static final boolean DIRECT_AVAILABLE = LAYOUT_VALID
                && BYTECODE_VALID
                && IrisExtendedBufferBuilder.class.isAssignableFrom(BufferBuilder.class);

        private static boolean verifyRuntimeBytecode() {
            try {
                BytecodeProbe probe = BytecodeProbe.fromClassLoader(IrisVertexFormats.class.getClassLoader());
                return matchesBytecodeContract(probe);
            } catch (Throwable failure) {
                OptimizationWarnings.fallback("shaderEntityDirectQuads",
                        "OculusCompat.verifyRuntimeBytecode", failure);
                return false;
            }
        }

        private static boolean isCleanEntityQuadBuilder(BufferBuilder builder) {
            if (!(builder instanceof IrisExtendedBufferBuilder iris)) {
                return false;
            }
            return iris.iris$extending()
                    && !iris.iris$isTerrain()
                    && !iris.iris$injectNormalAndUV1()
                    && iris.iris$vertexCount() == 0
                    && iris.iris$mode() == VertexFormat.Mode.QUADS
                    && iris.iris$format() == ENTITY_FORMAT;
        }

        private static long captureEntityRenderIds() {
            CapturedRenderingState state = CapturedRenderingState.INSTANCE;
            long entity = ((short) state.getCurrentRenderedEntity()) & 0xFFFFL;
            long blockEntity = ((short) state.getCurrentRenderedBlockEntity()) & 0xFFFFL;
            long item = ((short) state.getCurrentRenderedItem()) & 0xFFFFL;
            return entity | (blockEntity << 16) | (item << 32);
        }

        private static int capturedEntityAndBlockEntity() {
            CapturedRenderingState state = CapturedRenderingState.INSTANCE;
            int entity = ((short) state.getCurrentRenderedEntity()) & 0xFFFF;
            int blockEntity = ((short) state.getCurrentRenderedBlockEntity()) & 0xFFFF;
            return entity | (blockEntity << 16);
        }

        private static short capturedItem() {
            return (short) CapturedRenderingState.INSTANCE.getCurrentRenderedItem();
        }
    }
}
