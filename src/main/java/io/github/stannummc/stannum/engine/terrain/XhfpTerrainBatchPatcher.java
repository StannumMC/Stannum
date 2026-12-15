package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

/**
 * Bytecode contract verifier and zero-CallbackInfo ASM patcher pairing Oculus/Mekalus
 * {@code XHFPTerrainVertex} with Embeddium {@code ChunkMeshBufferBuilder} for deferred
 * zero-copy AVX2 terrain quad finalization.
 */
public final class XhfpTerrainBatchPatcher {
    public static final String PROPERTY = "stannum.xhfpDeferredBatch";
    public static final String XHFP_TARGET =
            "net.irisshaders.iris.compat.sodium.impl.vertex_format.terrain_xhfp.XHFPTerrainVertex";
    public static final String BUILDER_TARGET =
            "me.jellysquid.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder";
    public static final String XHFP_MIXIN =
            "io.github.stannummc.stannum.mixin.oculus.XhfpTerrainVertexBatchMixin";
    public static final String BUILDER_MIXIN =
            "io.github.stannummc.stannum.mixin.embeddium.ChunkMeshBufferBuilderXhfpMixin";

    private static final String XHFP_INTERNAL = XHFP_TARGET.replace('.', '/');
    private static final String BUILDER_INTERNAL = BUILDER_TARGET.replace('.', '/');
    private static final String HELPER = "io/github/stannummc/stannum/compat/embeddium/XhfpTerrainBatchCompat";
    private static final String ENCODER_ITF = HELPER + "$DeferredXhfpEncoder";
    private static final String DEFER_FIELD = "stannum$deferFinalize";
    private static final String WATERMARK_FIELD = "stannum$finalizedVertices";

    private static final String WRITE_DESC =
            "(JLme/jellysquid/mods/sodium/client/render/chunk/terrain/material/Material;"
                    + "Lme/jellysquid/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)J";
    private static final String QUAD_VIEW_UNSAFE =
            "net/irisshaders/iris/compat/sodium/impl/vertex_format/terrain_xhfp/QuadViewTerrain$QuadViewTerrainUnsafe";
    private static final String ENCODER_DESC =
            "Lme/jellysquid/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder;";

    private XhfpTerrainBatchPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe != null
                && matchesXhfpVertex(probe.findClass(XHFP_TARGET))
                && matchesChunkMeshBufferBuilder(probe.findClass(BUILDER_TARGET));
    }

    public static boolean matchesXhfpVertex(ClassNode node) {
        if (node == null || !XHFP_INTERNAL.equals(node.name)) {
            return false;
        }
        if (!hasField(node, "flipUpcomingNormal", "Z")
                || !hasField(node, "quad", "L" + QUAD_VIEW_UNSAFE + ";")) {
            return false;
        }
        MethodNode write = findMethod(node, "write", WRITE_DESC);
        return findQuadSetupInsn(write) != null;
    }

    public static boolean matchesChunkMeshBufferBuilder(ClassNode node) {
        if (node == null || !BUILDER_INTERNAL.equals(node.name)) {
            return false;
        }
        if (!hasField(node, "encoder", ENCODER_DESC)
                || !hasField(node, "buffer", "Ljava/nio/ByteBuffer;")
                || !hasField(node, "stride", "I")
                || !hasField(node, "count", "I")) {
            return false;
        }
        MethodNode start = findMethod(node, "start", "(I)V");
        MethodNode slice = findMethod(node, "slice", "()Ljava/nio/ByteBuffer;");
        return start != null && start.tryCatchBlocks.isEmpty() && singleReturn(start) != null
                && findSliceCall(slice) != null;
    }

    public static boolean patchXhfpVertex(ClassNode target) {
        if (!matchesXhfpVertex(target)) {
            return false;
        }
        if (hasField(target, DEFER_FIELD, "Z")) {
            return true;
        }
        MethodNode write = findMethod(target, "write", WRITE_DESC);
        AbstractInsnNode quadSetupStart = findQuadSetupInsn(write);
        if (write == null || quadSetupStart == null) {
            return false;
        }

        if (!target.interfaces.contains(ENCODER_ITF)) {
            target.interfaces.add(ENCODER_ITF);
        }
        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, DEFER_FIELD, "Z", null, null));

        MethodNode setter = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$setDeferFinalize", "(Z)V", null, null);
        setter.instructions.add(new VarInsnNode(ALOAD, 0));
        setter.instructions.add(new VarInsnNode(ILOAD, 1));
        setter.instructions.add(new FieldInsnNode(PUTFIELD, target.name, DEFER_FIELD, "Z"));
        setter.instructions.add(new InsnNode(RETURN));
        setter.maxStack = 2;
        setter.maxLocals = 2;
        target.methods.add(setter);

        MethodNode getter = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, "stannum$isDeferFinalize", "()Z", null, null);
        getter.instructions.add(new VarInsnNode(ALOAD, 0));
        getter.instructions.add(new FieldInsnNode(GETFIELD, target.name, DEFER_FIELD, "Z"));
        getter.instructions.add(new InsnNode(IRETURN));
        getter.maxStack = 1;
        getter.maxLocals = 1;
        target.methods.add(getter);

        // Right before `this.quad.setup(ptr, 40)` (after midUV at +20 has already been written and uSum/vSum reset):
        //   if (this.stannum$deferFinalize) {
        //       MemoryUtil.memPutInt(ptr + 28L, this.flipUpcomingNormal ? 1 : 0);
        //       this.flipUpcomingNormal = false;
        //       return ptr + 40L;
        //   }
        LabelNode inlinePath = new LabelNode();
        InsnList deferredBranch = new InsnList();
        deferredBranch.add(new VarInsnNode(ALOAD, 0));
        deferredBranch.add(new FieldInsnNode(GETFIELD, target.name, DEFER_FIELD, "Z"));
        deferredBranch.add(new JumpInsnNode(IFEQ, inlinePath));

        deferredBranch.add(new VarInsnNode(LLOAD, 1));
        deferredBranch.add(new LdcInsnNode(28L));
        deferredBranch.add(new InsnNode(LADD));
        deferredBranch.add(new VarInsnNode(ALOAD, 0));
        deferredBranch.add(new FieldInsnNode(GETFIELD, target.name, "flipUpcomingNormal", "Z"));
        deferredBranch.add(new MethodInsnNode(INVOKESTATIC, "org/lwjgl/system/MemoryUtil", "memPutInt", "(JI)V", false));

        deferredBranch.add(new VarInsnNode(ALOAD, 0));
        deferredBranch.add(new InsnNode(ICONST_0));
        deferredBranch.add(new FieldInsnNode(PUTFIELD, target.name, "flipUpcomingNormal", "Z"));

        deferredBranch.add(new VarInsnNode(LLOAD, 1));
        deferredBranch.add(new LdcInsnNode(40L));
        deferredBranch.add(new InsnNode(LADD));
        deferredBranch.add(new InsnNode(LRETURN));

        deferredBranch.add(inlinePath);
        deferredBranch.add(new FrameNode(F_SAME, 0, null, 0, null));

        write.instructions.insertBefore(quadSetupStart, deferredBranch);
        write.maxStack = Math.max(write.maxStack, 6);
        return true;
    }

    public static boolean patchChunkMeshBufferBuilder(ClassNode target) {
        if (!matchesChunkMeshBufferBuilder(target)) {
            return false;
        }
        if (hasField(target, WATERMARK_FIELD, "I")) {
            return true;
        }
        MethodNode start = findMethod(target, "start", "(I)V");
        MethodNode slice = findMethod(target, "slice", "()Ljava/nio/ByteBuffer;");
        AbstractInsnNode startReturn = singleReturn(start);
        AbstractInsnNode sliceLoad = findSliceCall(slice);
        if (start == null || slice == null || startReturn == null || sliceLoad == null) {
            return false;
        }

        target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, WATERMARK_FIELD, "I", null, null));

        // At start(int): reset watermark = 0 and lock encoder deferred mode for this section.
        InsnList onStart = new InsnList();
        onStart.add(new VarInsnNode(ALOAD, 0));
        onStart.add(new InsnNode(ICONST_0));
        onStart.add(new FieldInsnNode(PUTFIELD, target.name, WATERMARK_FIELD, "I"));
        onStart.add(new VarInsnNode(ALOAD, 0));
        onStart.add(new FieldInsnNode(GETFIELD, target.name, "encoder", ENCODER_DESC));
        onStart.add(new VarInsnNode(ALOAD, 0));
        onStart.add(new FieldInsnNode(GETFIELD, target.name, "stride", "I"));
        onStart.add(new MethodInsnNode(INVOKESTATIC, HELPER, "onStart", "(Ljava/lang/Object;I)V", false));
        start.instructions.insertBefore(startReturn, onStart);
        start.maxStack = Math.max(start.maxStack, 3);

        // At slice(): flush deferred XHFP quads before MemoryUtil.memSlice(buffer, 0, stride * count).
        InsnList flush = new InsnList();
        flush.add(new VarInsnNode(ALOAD, 0));
        flush.add(new VarInsnNode(ALOAD, 0));
        flush.add(new FieldInsnNode(GETFIELD, target.name, "encoder", ENCODER_DESC));
        flush.add(new VarInsnNode(ALOAD, 0));
        flush.add(new FieldInsnNode(GETFIELD, target.name, "buffer", "Ljava/nio/ByteBuffer;"));
        flush.add(new VarInsnNode(ALOAD, 0));
        flush.add(new FieldInsnNode(GETFIELD, target.name, "stride", "I"));
        flush.add(new VarInsnNode(ALOAD, 0));
        flush.add(new FieldInsnNode(GETFIELD, target.name, WATERMARK_FIELD, "I"));
        flush.add(new VarInsnNode(ALOAD, 0));
        flush.add(new FieldInsnNode(GETFIELD, target.name, "count", "I"));
        flush.add(new MethodInsnNode(INVOKESTATIC, HELPER, "flushOnSlice",
                "(Ljava/lang/Object;Ljava/nio/ByteBuffer;III)I", false));
        flush.add(new FieldInsnNode(PUTFIELD, target.name, WATERMARK_FIELD, "I"));
        slice.instructions.insertBefore(sliceLoad, flush);
        slice.maxStack = Math.max(slice.maxStack, 6);
        return true;
    }

    private static AbstractInsnNode findQuadSetupInsn(MethodNode write) {
        if (write == null || !write.tryCatchBlocks.isEmpty()) {
            return null;
        }
        var body = BytecodeInstructions.of(write);
        var code = body.code();
        AbstractInsnNode found = null;
        for (int i = 0; i + 4 < code.length; i++) {
            if (body.matches(i, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, XHFP_INTERNAL, "quad", "L" + QUAD_VIEW_UNSAFE + ";"),
                    variable(LLOAD, 1),
                    n -> n instanceof IntInsnNode ii && ii.getOpcode() == BIPUSH && ii.operand == 40,
                    member(INVOKEVIRTUAL, QUAD_VIEW_UNSAFE, "setup", "(JI)V")))) {
                if (found != null) {
                    return null;
                }
                found = code[i];
            }
        }
        return found;
    }

    private static AbstractInsnNode findSliceCall(MethodNode slice) {
        if (slice == null || !slice.tryCatchBlocks.isEmpty()) {
            return null;
        }
        var body = BytecodeInstructions.of(slice);
        var code = body.code();
        for (int i = 0; i + 8 < code.length; i++) {
            if (body.matches(i, List.of(
                    variable(ALOAD, 0),
                    member(GETFIELD, BUILDER_INTERNAL, "buffer", "Ljava/nio/ByteBuffer;"),
                    opcode(ICONST_0),
                    variable(ALOAD, 0),
                    member(GETFIELD, BUILDER_INTERNAL, "stride", "I"),
                    variable(ALOAD, 0),
                    member(GETFIELD, BUILDER_INTERNAL, "count", "I"),
                    opcode(IMUL),
                    member(INVOKESTATIC, "org/lwjgl/system/MemoryUtil", "memSlice",
                            "(Ljava/nio/ByteBuffer;II)Ljava/nio/ByteBuffer;")))) {
                return code[i];
            }
        }
        return null;
    }

    private static AbstractInsnNode singleReturn(MethodNode method) {
        AbstractInsnNode found = null;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn.getOpcode() == RETURN) {
                if (found != null) {
                    return null;
                }
                found = insn;
            }
        }
        return found;
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node.fields == null) {
            return false;
        }
        for (FieldNode f : node.fields) {
            if (name.equals(f.name) && desc.equals(f.desc)) {
                return true;
            }
        }
        return false;
    }

    private static MethodNode findMethod(ClassNode node, String name, String desc) {
        if (node == null || node.methods == null) {
            return null;
        }
        for (MethodNode m : node.methods) {
            if (name.equals(m.name) && desc.equals(m.desc)) {
                return m;
            }
        }
        return null;
    }
}
