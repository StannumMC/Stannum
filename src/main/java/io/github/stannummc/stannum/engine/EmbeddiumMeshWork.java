package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class EmbeddiumMeshWork {
    private static final String COMPAT = "io/github/stannummc/stannum/compat/embeddium/";
    private static final String LIST = "Lit/unimi/dsi/fastutil/floats/FloatArrayList;";

    private EmbeddiumMeshWork() {}

    static MixinModule.Builder module(String analyzer, String world, boolean neo) {
        var centers = new RenderTarget(analyzer, node -> centers(node, neo));
        var air = new RenderTarget(world + ".WorldSlice", node -> emptySection(node, world, neo));
        var slices = neo ? BiomeSliceModules.target(world + ".biome.BiomeColorCache",
                "46a64d4c287388d616b4e03564bd010658a5781dd73a193bc704a6d5998b3c95",
                "640eac2967a5b83fcd0015e55cd63eb5af5680630c42ceaf766057767ebb2cfd",
                "bb65b8a8c5659d46a8d927848c82c43d21e9bfb6f2e0cb3b8d5c93ba4db21c1d")
                : BiomeSliceModules.target(world + ".biome.BiomeColorCache",
                "c6084c116618f9104b612a31d9905a630916c1d7e1b3be5c038e92decc098f47",
                "68660b5926ad773d37adcbcac3f22ab7d125ec299e6f2df87019c5103b4fb399",
                "925c2a6dc25d1572f14c0e8f64761e9c3c33a11fe372e1174a87ef85458fb37c");
        String sorting = world.substring(0, world.lastIndexOf('.')) + ".util.sorting.";
        var keys = new RenderTarget(sorting + "VertexSorters$AbstractVertexSorter", node -> sortKeys(node, neo));
        return MixinModule.forMod("embeddium_mesh", "embeddium", "Embeddium mesh building", "embeddium")
                .anchors(analyzer, air.owner())
                .optInPatch("BiomeSliceReadMixin", "stannum.biomeSliceRead", slices::matches, slices::patch)
                .optInPatch("SortKeySlotMixin", "stannum.vertexSortKeys", p -> {
                    var sort = p.findClass(sorting + "MergeSort");
                    return sort != null && method(sort, "mergeSort", "([F)[I",
                            "04eb890e280ef6045dc7169313448cb2d32ee7c1b0f50444162de0e04f73577c") != null
                            && method(sort, "mergeSort", "([I[F)V",
                            "56c8c43229ad84a7b301173d690af9c045ae68d4e80f8a11c161fc13edda7f82") != null
                            && keys.matches(p);
                }, keys::patch)
                .patch("QuadCenterViewMixin", "stannum.translucentCenterCopy", centers::matches, centers::patch)
                .patch("EmptySectionFillMixin", "stannum.emptySectionFill", air::matches, air::patch);
    }

    private static Runnable sortKeys(ClassNode node, boolean neo) {
        var sort = method(node, "mergeSort", "([Lorg/joml/Vector3f;)[I", neo
                ? "6b62a54bdbb29d9738cfe8909693089a0fec75515ab23e60187cf794de30a90e"
                : "0ec3c0cb6205466726020104ab03c6dc7a7fa239c125df5317e99c9524d22fca");
        if (sort == null) return null;
        return () -> {
            var code = BytecodeInstructions.of(sort).code();
            String keys = COMPAT + "VertexSortKeys";
            sort.instructions.set(code[2], new MethodInsnNode(INVOKESTATIC, keys, "take", "(I)[F", false));
            sort.instructions.insertBefore(code[22], new VarInsnNode(ALOAD, 2));
            sort.instructions.insertBefore(code[22], new MethodInsnNode(INVOKESTATIC, keys, "release", "([F)V", false));
        };
    }

    private static Runnable centers(ClassNode node, boolean neo) {
        if (node.fields.stream().noneMatch(f -> "quadCenters".equals(f.name) && LIST.equals(f.desc)
                && (f.access & (ACC_PRIVATE | ACC_STATIC | ACC_FINAL)) == (ACC_PRIVATE | ACC_FINAL))) return null;
        if (method(node, "<init>", "()V", "8f441e09cc15660d835e5328b01a0ce6bcb8d760328cca707c95749185ed517f") == null) {
            return null;
        }
        var plane = method(node, "areAllQuadsOnSamePlane", "([F)Z", neo
                ? "37bddc988f5f7e9409be77a8d65f535d91d90fff49963a020eaff9ca2ed0d637"
                : "6d0f9ac5a8637c4c5ffcd24fd14f12c9f8c8ba253206373bed6f0f6c09ff39af");
        var state = method(node, "getSortState", "()L" + node.name + "$SortState;", neo
                ? "e02185f02137e2f916f67e8c5de6d6902e5af97fc2a2175eb3ba0cab796ebb36"
                : "054aa437c0443f431706177c0da43916479977020a7addc2c60cf1501ba224b5");
        if (plane == null || state == null || (plane.access & (ACC_PRIVATE | ACC_STATIC)) != ACC_PRIVATE
                || (state.access & ACC_STATIC) != 0) return null;
        return () -> {
            // Replace toArray(new float[0]), arraylength and the constructor argument as one unit.
            var s = BytecodeInstructions.of(state).code();
            state.instructions.remove(s[10]);
            state.instructions.remove(s[11]);
            state.instructions.set(s[12], new MethodInsnNode(INVOKESTATIC, COMPAT + "QuadCenterView",
                    "read", "(" + LIST + ")[F", false));
            var length = BytecodeInstructions.of(plane).code()[31];
            plane.instructions.insertBefore(length, useView(node, "length", "I"));
            plane.instructions.remove(length);
            state.instructions.insert(s[36], useView(node, "snapshot", "[F"));
            state.maxStack = Math.max(5, state.maxStack);
        };
    }

    private static InsnList useView(ClassNode node, String operation, String result) {
        var out = new InsnList();
        out.add(new VarInsnNode(ALOAD, 0));
        out.add(new FieldInsnNode(GETFIELD, node.name, "quadCenters", LIST));
        out.add(new MethodInsnNode(INVOKESTATIC, COMPAT + "QuadCenterView", operation, "([F" + LIST + ")" + result, false));
        return out;
    }

    private static Runnable emptySection(ClassNode node, String world, boolean neo) {
        String cloned = "L" + world.replace('.', '/') + "/cloned/";
        String args = "([Lnet/minecraft/world/level/block/state/BlockState;" + cloned + "ChunkRenderContext;"
                + cloned + "ClonedChunkSection;)V";
        var unpack = method(node, "unpackBlockData", args, neo
                ? "5d365930eaa96d131e3a296351330cd5b7eba8ed2a889dbbd2b2164e9449bc82"
                : "2488fd7551bd6fcb9b999691d24bc02d46449c8859eb730be2240af8f564bf25");
        if (unpack == null) return null;
        return () -> ((MethodInsnNode) BytecodeInstructions.of(unpack).code()[5]).owner = COMPAT + "EmptySection";
    }
}
