package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.NativeKernelPatcher;

import java.util.List;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

/** Reuses sort scratch and recognizes the exact numeric comparator for batched terrain sorting. */
public final class EmbeddiumQuadSortPatcher {
    public static final String PROPERTY = "stannum.embeddiumQuadSortScratch";
    static final String VANILLA = "com.mojang.blaze3d.vertex.VertexSorting";
    static final String IMMEDIATE = "org.embeddedt.embeddium.impl.util.sorting.MergeSort";
    static final String CHUNKS = "org.embeddedt.embeddium.impl.render.chunk.compile.ChunkBufferSorter";
    private static final String IMMEDIATE_OWNER = IMMEDIATE.replace('.', '/');
    private static final String INT_ARRAYS = "it/unimi/dsi/fastutil/ints/IntArrays";
    private static final String INT_COMPARATOR = "it/unimi/dsi/fastutil/ints/IntComparator";
    private static final String SCRATCH = "io/github/stannummc/stannum/compat/embeddium/EmbeddiumQuadSortScratch";
    private static final String NATIVE = "io/github/stannummc/stannum/natives/NativeTerrain";
    private static final String MERGE = "mergeSort";
    private static final String IMMEDIATE_ENTRY = "([I[F)V";
    private static final String IMMEDIATE_RECURSIVE = "([I[FII[I)V";
    private static final String COMPARATOR_ENTRY = "([IL" + INT_COMPARATOR + ";)V";
    private static final String COMPARATOR_RANGE = "([IIIL" + INT_COMPARATOR + ";)V";
    private static final String COMPARATOR_RECURSIVE = "([IIIL" + INT_COMPARATOR + ";[I)V";
    private static final String DISTANCE_LAMBDA = "([FII)I";
    private static final String VANILLA_SORT = "(Lcom/mojang/blaze3d/vertex/VertexSorting$DistanceFunction;"
            + "[Lorg/joml/Vector3f;)[I";
    private static final String INSERTION = "org.embeddedt.embeddium.impl.util.sorting.InsertionSort";
    private static final String MERGE_SHAPE = "b33ae0575d1ee8c6ab74e8660be08845878a6a9659e87d2417a768159c472ec2";
    private static final String INSERTION_SHAPE = "5a6c24fa4d9ebe974c197ba127c4a9d42bb1ddc6707c51c93aa1da69d83abc6c";
    private static final String BUFFER = "Lorg/embeddedt/embeddium/impl/util/NativeBuffer;";
    private static final String CHUNK_SORT = "(" + BUFFER
            + "Lorg/embeddedt/embeddium/impl/render/chunk/sorting/TranslucentQuadAnalyzer$SortState;FFF)" + BUFFER;

    private EmbeddiumQuadSortPatcher() {}

    public static boolean matchesImmediate(BytecodeProbe probe) {
        return hasImmediateMerge(probe.findClass(IMMEDIATE));
    }

    public static boolean matchesChunks(BytecodeProbe probe) {
        return chunkCall(probe.findClass(CHUNKS)) != null
                && hasComparatorMerge(probe.findClass(INT_ARRAYS.replace('/', '.')));
    }

    public static boolean matchesVanilla(BytecodeProbe probe) {
        ClassNode target = probe.findClass(VANILLA);
        return numericSort(target, find(target, "lambda$byDistance$2", VANILLA_SORT)) != null
                && hasComparatorMerge(probe.findClass(INT_ARRAYS.replace('/', '.')));
    }

    public static boolean patch(ClassNode target, BytecodeProbe probe) {
        if (target.name.equals(IMMEDIATE_OWNER) && hasImmediateMerge(target)) {
            patchImmediate(find(target, MERGE, IMMEDIATE_ENTRY), primitiveSort(target, probe));
            return true;
        }
        if (target.name.equals(VANILLA.replace('.', '/'))) {
            MethodNode method = find(target, "lambda$byDistance$2", VANILLA_SORT);
            MethodInsnNode call = numericSort(target, method);
            if (call == null) return false;
            replaceNumericSort(method, call);
            return true;
        }
        if (target.name.equals(CHUNKS.replace('.', '/'))) {
            MethodNode method = find(target, "sort", CHUNK_SORT);
            MethodInsnNode call = chunkCall(method);
            if (call != null) {
                if (distanceComparator(target, call.getPrevious())) {
                    replaceNumericSort(method, call);
                } else {
                    call.owner = SCRATCH;
                    call.name = "mergeIndices";
                }
                return true;
            }
        }
        return false;
    }

    private static boolean primitiveSort(ClassNode target, BytecodeProbe probe) {
        if (!MERGE_SHAPE.equals(NativeKernelPatcher.shape(target, find(target, MERGE, IMMEDIATE_RECURSIVE)))) return false;
        ClassNode insertion = probe.findClass(INSERTION);
        MethodNode method = find(insertion, "insertionSort", "([III[F)V");
        return method != null && INSERTION_SHAPE.equals(NativeKernelPatcher.shape(insertion, method));
    }

    private static MethodInsnNode numericSort(ClassNode target, MethodNode method) {
        MethodInsnNode call = chunkCall(method);
        return call != null && distanceComparator(target, call.getPrevious()) ? call : null;
    }

    private static void replaceNumericSort(MethodNode method, MethodInsnNode call) {
        method.instructions.remove(call.getPrevious());
        call.owner = SCRATCH;
        call.name = "mergeDistances";
        call.desc = "([I[F)V";
    }

    private static boolean hasImmediateMerge(ClassNode target) {
        MethodNode entry = find(target, MERGE, IMMEDIATE_ENTRY);
        MethodNode recursive = find(target, MERGE, IMMEDIATE_RECURSIVE);
        if (entry == null || recursive == null) return false;
        var body = BytecodeInstructions.of(entry);
        return body.code().length == 8 && body.matches(0, List.of(
                variable(ALOAD, 0), variable(ALOAD, 1), opcode(ICONST_0), variable(ALOAD, 0),
                opcode(ARRAYLENGTH), opcode(ACONST_NULL),
                member(INVOKESTATIC, IMMEDIATE_OWNER, MERGE, IMMEDIATE_RECURSIVE), opcode(RETURN)))
                && hasAuxiliaryMerge(recursive, false);
    }

    private static boolean hasComparatorMerge(ClassNode target) {
        MethodNode entry = find(target, MERGE, COMPARATOR_ENTRY);
        MethodNode range = find(target, MERGE, COMPARATOR_RANGE);
        MethodNode recursive = find(target, MERGE, COMPARATOR_RECURSIVE);
        if (entry == null || range == null || recursive == null || (recursive.access & ACC_PUBLIC) == 0) return false;
        var body = BytecodeInstructions.of(entry);
        var rangeBody = BytecodeInstructions.of(range);
        return body.code().length == 7 && body.matches(0, List.of(
                variable(ALOAD, 0), opcode(ICONST_0), variable(ALOAD, 0), opcode(ARRAYLENGTH),
                variable(ALOAD, 1), member(INVOKESTATIC, INT_ARRAYS, MERGE, COMPARATOR_RANGE), opcode(RETURN)))
                && rangeBody.code().length == 8 && rangeBody.matches(0, List.of(
                variable(ALOAD, 0), variable(ILOAD, 1), variable(ILOAD, 2), variable(ALOAD, 3),
                opcode(ACONST_NULL), n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && t.desc.equals("[I"),
                member(INVOKESTATIC, INT_ARRAYS, MERGE, COMPARATOR_RECURSIVE), opcode(RETURN)))
                && hasAuxiliaryMerge(recursive, true);
    }

    private static boolean hasAuxiliaryMerge(MethodNode method, boolean fastutil) {
        var body = BytecodeInstructions.of(method);
        int from = fastutil ? 1 : 2;
        int to = from + 1;
        String owner = fastutil ? INT_ARRAYS : IMMEDIATE_OWNER;
        String recursive = fastutil ? COMPARATOR_RECURSIVE : IMMEDIATE_RECURSIVE;
        String insertionOwner = fastutil ? INT_ARRAYS : "org/embeddedt/embeddium/impl/util/sorting/InsertionSort";
        String insertion = fastutil ? COMPARATOR_RANGE : "([III[F)V";
        if (!body.matches(0, List.of(variable(ILOAD, to), variable(ILOAD, from), opcode(ISUB),
                variable(ISTORE, 5), variable(ILOAD, 5), n -> isInt(n, 16), opcode(IF_ICMPGE)))
                || !body.jumpsTo(6, 13)
                || !body.matches(7, List.of(variable(ALOAD, 0), variable(ILOAD, from), variable(ILOAD, to),
                variable(ALOAD, fastutil ? 3 : 1), member(INVOKESTATIC, insertionOwner, "insertionSort", insertion),
                opcode(RETURN)))
                || !body.matches(13, List.of(variable(ALOAD, 4), opcode(IFNONNULL)))
                || !body.jumpsTo(14, 19)) return false;
        if (fastutil) {
            if (!body.matches(15, List.of(variable(ALOAD, 0), variable(ILOAD, to),
                    member(INVOKESTATIC, "java/util/Arrays", "copyOf", "([II)[I"), variable(ASTORE, 4)))) return false;
        } else if (!body.matches(15, List.of(variable(ALOAD, 0),
                member(INVOKEVIRTUAL, "[I", "clone", "()Ljava/lang/Object;"),
                n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && t.desc.equals("[I"),
                variable(ASTORE, 4)))) return false;

        // Only access the two arrays within the supplied range. A scratch array may have a larger capacity.
        int recursions = 0;
        for (int i = 19; i < body.code().length; i++) {
            AbstractInsnNode n = body.code()[i];
            switch (n.getOpcode()) {
                case ALOAD, ILOAD, ISTORE, IADD, ISUB, IUSHR, ICONST_1, IALOAD, IASTORE, FALOAD,
                     FCMPG, IINC, IFGT, IF_ICMPGE, GOTO, RETURN -> { }
                case INVOKESTATIC -> {
                    if (member(INVOKESTATIC, owner, MERGE, recursive).test(n)) recursions++;
                    else if (!member(INVOKESTATIC, "java/lang/System", "arraycopy", "(Ljava/lang/Object;ILjava/lang/Object;II)V")
                            .test(n)) return false;
                }
                case INVOKEINTERFACE -> {
                    if (!fastutil || !member(INVOKEINTERFACE, INT_COMPARATOR, "compare", "(II)I").test(n)) return false;
                }
                default -> { return false; }
            }
        }
        return recursions == 2;
    }

    private static boolean distanceComparator(ClassNode target, AbstractInsnNode previous) {
        if (!(previous instanceof InvokeDynamicInsnNode lambda)
                || !lambda.name.equals("compare") || !lambda.desc.equals("([F)L" + INT_COMPARATOR + ";")
                || !lambda.bsm.equals(BytecodeInstructions.LAMBDA_METAFACTORY) || lambda.bsmArgs.length != 3
                || !Type.getMethodType("(II)I").equals(lambda.bsmArgs[0]) || !lambda.bsmArgs[0].equals(lambda.bsmArgs[2])
                || !(lambda.bsmArgs[1] instanceof Handle body) || body.getTag() != H_INVOKESTATIC
                || !target.name.equals(body.getOwner()) || !DISTANCE_LAMBDA.equals(body.getDesc())) {
            return false;
        }
        MethodNode method = find(target, body.getName(), DISTANCE_LAMBDA);
        if (method == null) return false;
        var code = BytecodeInstructions.of(method);
        return code.code().length == 8 && code.matches(0, List.of(
                variable(ALOAD, 0), variable(ILOAD, 2), opcode(FALOAD),
                variable(ALOAD, 0), variable(ILOAD, 1), opcode(FALOAD),
                member(INVOKESTATIC, "com/google/common/primitives/Floats", "compare", "(FF)I"), opcode(IRETURN)));
    }

    private static MethodInsnNode chunkCall(ClassNode target) {
        return chunkCall(find(target, "sort", CHUNK_SORT));
    }

    private static MethodInsnNode chunkCall(MethodNode method) {
        if (method == null) return null;
        MethodInsnNode found = null;
        for (AbstractInsnNode n : method.instructions) {
            if (member(INVOKESTATIC, INT_ARRAYS, MERGE, COMPARATOR_ENTRY).test(n)) {
                if (found != null) return null;
                found = (MethodInsnNode) n;
            }
        }
        return found;
    }

    private static MethodNode find(ClassNode target, String name, String descriptor) {
        if (target == null) return null;
        for (MethodNode m : target.methods) {
            if (m.name.equals(name) && m.desc.equals(descriptor) && (m.access & ACC_STATIC) != 0
                    && m.tryCatchBlocks.isEmpty()) return m;
        }
        return null;
    }

    private static void patchImmediate(MethodNode method, boolean nativeOrderVerified) {
        var body = BytecodeInstructions.of(method).code();
        var start = new LabelNode();
        var end = new LabelNode();
        var handler = new LabelNode();
        var acquire = new InsnList();
        if (nativeOrderVerified) {
            var fallback = new LabelNode();
            acquire.add(new VarInsnNode(ALOAD, 0));
            acquire.add(new VarInsnNode(ALOAD, 1));
            acquire.add(new MethodInsnNode(INVOKESTATIC, NATIVE, "trySortImmediate", "([I[F)Z", false));
            acquire.add(new JumpInsnNode(IFEQ, fallback));
            acquire.add(new InsnNode(RETURN));
            acquire.add(fallback);
            acquire.add(new FrameNode(F_SAME, 0, null, 0, null));
        }
        acquire.add(new VarInsnNode(ALOAD, 0));
        acquire.add(new MethodInsnNode(INVOKESTATIC, SCRATCH, "borrow", "([I)[I", false));
        acquire.add(new VarInsnNode(ASTORE, 2));
        acquire.add(start);
        method.instructions.insertBefore(body[0], acquire);
        method.instructions.set(body[5], new VarInsnNode(ALOAD, 2));
        method.instructions.insertBefore(body[7], end);
        method.instructions.insertBefore(body[7], release());

        method.instructions.add(handler);
        method.instructions.add(new FrameNode(F_FULL, 3, new Object[]{"[I", "[F", "[I"},
                1, new Object[]{"java/lang/Throwable"}));
        method.instructions.add(new VarInsnNode(ASTORE, 3));
        method.instructions.add(release());
        method.instructions.add(new VarInsnNode(ALOAD, 3));
        method.instructions.add(new InsnNode(ATHROW));
        method.tryCatchBlocks.add(new TryCatchBlockNode(start, end, handler, null));
        method.maxLocals = Math.max(method.maxLocals, 4);
    }

    private static InsnList release() {
        var release = new InsnList();
        release.add(new VarInsnNode(ALOAD, 2));
        release.add(new MethodInsnNode(INVOKESTATIC, SCRATCH, "release", "([I)V", false));
        return release;
    }
}
