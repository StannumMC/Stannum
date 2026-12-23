package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static org.objectweb.asm.Opcodes.*;

/**
 * Installs a zero-CallbackInfo prefix into Embeddium's {@code ChunkBufferSorter.sort} to dispatch
 * {@code Level.DYNAMIC} translucent sorting straight to {@code DirectQuadSortCompat.trySortChunkBuffer}
 * before Embeddium allocates {@code new int[quadCount]} and {@code new float[quadCount]}.
 *
 * <p>Coexists cleanly with {@link EmbeddiumQuadSortPatcher} (does not modify the {@code IntArrays.mergeSort}
 * call site in the fallback path).
 */
public final class DirectQuadSortPatcher {
    public static final String PROPERTY = "stannum.directQuadSort";
    public static final String TARGET = "org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBufferSorter";
    public static final String MIXIN = "io.github.stannummc.stannum.mixin.embeddium.ChunkBufferSorterDirectMixin";

    private static final String TARGET_INTERNAL = TARGET.replace('.', '/');
    private static final String HELPER = "io/github/stannummc/stannum/compat/embeddium/DirectQuadSortCompat";
    private static final String BUFFER = "Lorg/embeddedt/embeddium/impl/util/NativeBuffer;";
    private static final String SORT_STATE =
            "Lorg/embeddedt/embeddium/impl/render/chunk/sorting/TranslucentQuadAnalyzer$SortState;";
    private static final String SORT_DESC = "(" + BUFFER + SORT_STATE + "FFF)" + BUFFER;

    private DirectQuadSortPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        return findSort(probe.findClass(TARGET)) != null
                && probe.hasClass("org.embeddedt.embeddium.impl.render.chunk.sorting.TranslucentQuadAnalyzer$Level");
    }

    public static boolean patch(ClassNode target) {
        if (target == null || !TARGET_INTERNAL.equals(target.name)) {
            return false;
        }
        MethodNode sort = findSort(target);
        if (sort == null) {
            return false;
        }
        // Idempotency check.
        for (var insn : sort.instructions) {
            if (insn instanceof MethodInsnNode call
                    && HELPER.equals(call.owner)
                    && "trySortChunkBuffer".equals(call.name)) {
                return true;
            }
        }
        LabelNode fallback = new LabelNode();
        InsnList prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(FLOAD, 2));
        prefix.add(new VarInsnNode(FLOAD, 3));
        prefix.add(new VarInsnNode(FLOAD, 4));
        prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, "trySortChunkBuffer",
                "(" + BUFFER + SORT_STATE + "FFF)Z", false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new InsnNode(ARETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        sort.instructions.insert(prefix);
        sort.maxStack = Math.max(sort.maxStack, 5);
        return true;
    }

    private static MethodNode findSort(ClassNode target) {
        if (target == null || target.methods == null) {
            return null;
        }
        for (MethodNode m : target.methods) {
            if ("sort".equals(m.name) && SORT_DESC.equals(m.desc)
                    && (m.access & ACC_STATIC) != 0 && m.tryCatchBlocks.isEmpty()) {
                return m;
            }
        }
        return null;
    }
}
