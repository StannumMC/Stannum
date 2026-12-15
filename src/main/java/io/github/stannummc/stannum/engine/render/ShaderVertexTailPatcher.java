package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.ShaderEntityVertexTail;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

public final class ShaderVertexTailPatcher {
    public static final String PROPERTY = "stannum.shaderEntityVertexTail";
    private static final String MIXIN = "net/irisshaders/iris/mixin/vertices/MixinBufferBuilder";
    private static final String BUFFER = "com/mojang/blaze3d/vertex/BufferBuilder";
    private static final String FORMAT = "Lcom/mojang/blaze3d/vertex/VertexFormat;";
    private static final String ELEMENT = "Lcom/mojang/blaze3d/vertex/VertexFormatElement;";
    private static final String BYTES = "Ljava/nio/ByteBuffer;";
    private static final String CAPTURED = "net/irisshaders/iris/uniforms/CapturedRenderingState";
    private static final String DEFAULT_FORMAT = "com/mojang/blaze3d/vertex/DefaultVertexFormat";
    private static final String HELPER = "io/github/stannummc/stannum/compat/ShaderEntityVertexTail";
    private static final String CALLBACK = "(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";
    private static final String EMBEDDIUM_MIXIN = "me.jellysquid.mods.sodium.mixin.features.render.immediate.buffer_builder.BufferBuilderMixin";
    private static final String EXTENDED = "me/jellysquid/mods/sodium/client/buffer/ExtendedVertexFormat$Element";
    private static final String CURSOR = "embeddium$currentExtendedElement";
    private static final String ELEMENTS = "embeddium$vertexFormatExtendedElements";

    private record Tail(AbstractInsnNode start, AbstractInsnNode end) {}

    private ShaderVertexTailPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(MIXIN.replace('/', '.'), "iris$beforeNext", CALLBACK,
                method -> tail(method, MIXIN, "putInt") != null) != null
                && probe.hasField("net.irisshaders.iris.vertices.IrisVertexFormats", "ENTITY", FORMAT)
                && probe.hasField("net.irisshaders.iris.vertices.IrisVertexFormats", "ENTITY_ID_ELEMENT", ELEMENT)
                && probe.hasField("net.irisshaders.iris.vertices.IrisVertexFormats", "MID_TEXTURE_ELEMENT", ELEMENT)
                && probe.hasField("net.irisshaders.iris.vertices.IrisVertexFormats", "TANGENT_ELEMENT", ELEMENT);
    }

    public static boolean patch(ClassNode target) {
        if (!BUFFER.equals(target.name)
                || !hasRawWrite(target, "m_5586_", "(IS)V", "putShort", ILOAD)
                || !hasRawWrite(target, "m_5832_", "(IF)V", "putFloat", FLOAD)) return false;
        var advance = target.methods.stream().filter(method -> "m_5751_".equals(method.name) && "()V".equals(method.desc))
                .findFirst().orElse(null);
        if (advance == null) return false;
        boolean usesEmbeddiumCursor = embeddiumAdvance(advance);
        if (!usesEmbeddiumCursor && !vanillaAdvance(advance)) return false;

        var intWriter = target.methods.stream().filter(method -> "(II)V".equals(method.desc)
                && MIXIN.replace('/', '.').equals(BytecodeInstructions.mergedOwner(method))
                && rawWrite(method, "putInt", ILOAD)).findFirst().orElse(null);
        if (intWriter == null) return false;

        for (var method : target.methods) {
            if (!CALLBACK.equals(method.desc) || !MIXIN.replace('/', '.').equals(BytecodeInstructions.mergedOwner(method))) continue;
            Tail tail = tail(method, BUFFER, intWriter.name);
            if (tail == null) continue;

            var fallback = new LabelNode();
            var complete = new LabelNode();
            var code = new InsnList();
            read(code, "f_85658_", FORMAT);
            read(code, "f_85655_", ELEMENT);
            read(code, "f_85648_", BYTES);
            read(code, "f_85652_", "I");
            code.add(new MethodInsnNode(INVOKESTATIC, HELPER, "tryWrite",
                    "(" + FORMAT + ELEMENT + BYTES + "I)Z", false));
            code.add(new JumpInsnNode(IFEQ, fallback));
            code.add(new VarInsnNode(ALOAD, 0));
            read(code, "f_85652_", "I");
            code.add(new IntInsnNode(BIPUSH, ShaderEntityVertexTail.SIZE));
            code.add(new InsnNode(IADD));
            code.add(new FieldInsnNode(PUTFIELD, BUFFER, "f_85652_", "I"));
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new InsnNode(ICONST_0));
            code.add(new FieldInsnNode(PUTFIELD, BUFFER, "f_85656_", "I"));
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new FieldInsnNode(GETSTATIC, DEFAULT_FORMAT, "f_85804_", ELEMENT));
            code.add(new FieldInsnNode(PUTFIELD, BUFFER, "f_85655_", ELEMENT));
            if (usesEmbeddiumCursor) {
                code.add(new VarInsnNode(ALOAD, 0));
                read(code, ELEMENTS, "[L" + EXTENDED + ";");
                code.add(new InsnNode(ICONST_0));
                code.add(new InsnNode(AALOAD));
                code.add(new FieldInsnNode(PUTFIELD, BUFFER, CURSOR, "L" + EXTENDED + ";"));
            }
            code.add(new JumpInsnNode(GOTO, complete));
            code.add(fallback);
            method.instructions.insertBefore(tail.start(), code);
            method.instructions.insertBefore(tail.end(), complete);
            return true;
        }
        return false;
    }

    private static Tail tail(MethodNode method, String owner, String intWriter) {
        var body = BytecodeInstructions.of(method);
        var id = "L" + CAPTURED + ";";
        var ids = List.of(
                self(), opcode(ICONST_0), member(GETSTATIC, CAPTURED, "INSTANCE", id),
                member(INVOKEVIRTUAL, CAPTURED, "getCurrentRenderedEntity", "()I"), opcode(I2S), member(INVOKEVIRTUAL, owner, "m_5586_", "(IS)V"),
                self(), opcode(ICONST_2), member(GETSTATIC, CAPTURED, "INSTANCE", id),
                member(INVOKEVIRTUAL, CAPTURED, "getCurrentRenderedBlockEntity", "()I"), opcode(I2S), member(INVOKEVIRTUAL, owner, "m_5586_", "(IS)V"),
                self(), opcode(ICONST_4), member(GETSTATIC, CAPTURED, "INSTANCE", id),
                member(INVOKEVIRTUAL, CAPTURED, "getCurrentRenderedItem", "()I"), opcode(I2S), member(INVOKEVIRTUAL, owner, "m_5586_", "(IS)V"));
        var next = member(INVOKEVIRTUAL, owner, "m_5751_", "()V");
        var remaining = List.of(
                self(), next, self(), opcode(ICONST_0), opcode(FCONST_0), member(INVOKEVIRTUAL, owner, "m_5832_", "(IF)V"),
                self(), opcode(ICONST_4), opcode(FCONST_0), member(INVOKEVIRTUAL, owner, "m_5832_", "(IF)V"),
                self(), next, self(), opcode(ICONST_0), opcode(ICONST_0), member(-1, owner, intWriter, "(II)V"),
                self(), next, self(), member(GETFIELD, owner, "iris$isTerrain", "Z"));
        Tail match = null;
        for (int start = 0; start < body.code().length; start++) {
            if (!body.matches(start, ids) || !body.matches(start + ids.size(), remaining)) continue;
            if (match != null) return null;
            match = new Tail(body.code()[start], body.code()[start + ids.size() + remaining.size() - 2]);
        }
        return match;
    }

    private static boolean vanillaAdvance(MethodNode method) {
        if (BytecodeInstructions.mergedOwner(method) != null) return false;
        var body = BytecodeInstructions.of(method);
        return body.code().length == 56 && body.matches(0, List.of(
                self(), member(GETFIELD, BUFFER, "f_85658_", FORMAT),
                member(INVOKEVIRTUAL, "com/mojang/blaze3d/vertex/VertexFormat", "m_86023_", "()Lcom/google/common/collect/ImmutableList;"),
                local(ASTORE, 1), self(), self(), member(GETFIELD, BUFFER, "f_85656_", "I"), opcode(ICONST_1),
                opcode(IADD), local(ALOAD, 1), member(INVOKEVIRTUAL, "com/google/common/collect/ImmutableList", "size", "()I"),
                opcode(IREM), member(PUTFIELD, BUFFER, "f_85656_", "I")));
    }

    private static boolean embeddiumAdvance(MethodNode method) {
        if (!EMBEDDIUM_MIXIN.equals(BytecodeInstructions.mergedOwner(method))) return false;
        var body = BytecodeInstructions.of(method);
        var cursor = member(GETFIELD, BUFFER, CURSOR, "L" + EXTENDED + ";");
        var elements = member(GETFIELD, BUFFER, ELEMENTS, "[L" + EXTENDED + ";");
        var index = member(GETFIELD, BUFFER, "f_85656_", "I");
        var setIndex = member(PUTFIELD, BUFFER, "f_85656_", "I");
        return body.code().length == 61 && body.matches(0, List.of(
                self(), opcode(DUP), index, self(), cursor, member(GETFIELD, EXTENDED, "increment", "I"),
                opcode(IADD), opcode(DUP_X1), setIndex, self(), elements, opcode(ARRAYLENGTH), opcode(IF_ICMPLT)))
                && body.matches(13, List.of(self(), opcode(DUP), index, self(), elements, opcode(ARRAYLENGTH), opcode(ISUB), setIndex))
                && body.matches(21, List.of(
                self(), opcode(DUP), member(GETFIELD, BUFFER, "f_85652_", "I"), self(), cursor,
                member(GETFIELD, EXTENDED, "byteLength", "I"), opcode(IADD), member(PUTFIELD, BUFFER, "f_85652_", "I"),
                self(), self(), elements, self(), index, opcode(AALOAD), member(PUTFIELD, BUFFER, CURSOR, "L" + EXTENDED + ";"),
                self(), self(), cursor, member(GETFIELD, EXTENDED, "actual", ELEMENT), member(PUTFIELD, BUFFER, "f_85655_", ELEMENT)));
    }

    private static boolean hasRawWrite(ClassNode node, String name, String descriptor, String method, int loadValue) {
        return node.methods.stream().anyMatch(candidate -> name.equals(candidate.name) && descriptor.equals(candidate.desc)
                && rawWrite(candidate, method, loadValue));
    }

    private static boolean rawWrite(MethodNode method, String name, int loadValue) {
        var body = BytecodeInstructions.of(method);
        return body.code().length == 10 && body.matches(0, List.of(
                self(), member(GETFIELD, BUFFER, "f_85648_", BYTES),
                self(), member(GETFIELD, BUFFER, "f_85652_", "I"), local(ILOAD, 1), opcode(IADD),
                local(loadValue, 2), member(INVOKEVIRTUAL, "java/nio/ByteBuffer", name,
                        method.desc.replace("V", BYTES)), opcode(POP), opcode(RETURN)));
    }

    private static Predicate<AbstractInsnNode> self() {
        return local(ALOAD, 0);
    }

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }

    private static void read(InsnList code, String field, String descriptor) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, BUFFER, field, descriptor));
    }
}
