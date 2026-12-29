package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.RenderWorkModules.body;
import static org.objectweb.asm.Opcodes.*;

final class ChunkSamplingModules {
    private static final String SLICE = "net.caffeinemc.mods.sodium.client.world.biome.LevelBiomeSlice";
    private static final String PENDING = "stannum$biasPending";
    private static final String TEXTURE = "com.supermartijn642.fusion.texture.types.connecting.ConnectingTextureType";

    private ChunkSamplingModules() {}

    static MixinModule fusion() {
        var tiles = new RenderTarget(TEXTURE + "$1", ChunkSamplingModules::tileStates);
        var order = new RenderTarget("com.supermartijn642.fusion.texture.types.connecting.TextureOrientation",
                ChunkSamplingModules::permutations);
        return MixinModule.forMod("fusion_tiles", "fusion", "Fusion connected textures", "fusion")
                .anchors(TEXTURE)
                .patch("VertexPermutationMixin", "stannum.fusionVertexArrays", order::matches, order::patch)
                .patch("EmptyTileProcessorsMixin", "stannum.emptyTileProcessors", p ->
                        MixinModules.matchesBody(p, TEXTURE, "initializeModelQuad",
                                "5ec54b31fe2f23972e1dd8445036fe4e459b9bf4da51df1a201f172fd81664a8")
                                && tiles.matches(p), tiles::patch)
                .build();
    }

    private static Runnable permutations(ClassNode node) {
        String args = "(Lcom/supermartijn642/fusion/api/model/custom/quad/MutableQuad;)V";
        var forward = RenderTarget.method(node, "applyVertexPermutation", args,
                "5db834495311617b1f16f23929862d3173d4bb292c5d6c553ca9103d5216f1b9");
        var inverse = RenderTarget.method(node, "applyInverseVertexPermutation", args,
                "3c6001c7b066e02fcc9dd633d0c3545c1a099bf831a0e64281b93aba3d827a75");
        if (forward == null || inverse == null) return null;
        return () -> {
            compact(forward);
            compact(inverse);
        };
    }

    private static void compact(MethodNode method) {
        // X stays a length-four array. Its first read checks the captured permutation index
        // before any other channel, preserving out-of-range exceptions and all callback order.
        var code = BytecodeInstructions.of(method).code();
        var ins = method.instructions;
        ins.set(code[3], new IntInsnNode(BIPUSH, 16));
        for (int i = 6; i <= 12; i += 3) {
            ins.set(code[i], new VarInsnNode(ALOAD, 3));
            ins.remove(code[i + 1]);
        }
        for (int index : new int[]{33, 39, 45, 71, 78, 81}) {
            int channel = ((VarInsnNode) code[index - 1]).var - 3;
            ins.insertBefore(code[index + 1], new IntInsnNode(BIPUSH, 4 * channel));
            ins.insertBefore(code[index + 1], new InsnNode(IADD));
        }
        method.maxStack++;
    }

    private static Runnable tileStates(ClassNode node) {
        if (!body(node, "extractState,<init>", "489a5b0800547ecc67db1cf131f57761a96c133477ece36ed52affae96f3fd95")) {
            return null;
        }
        for (var method : node.methods) {
            if (!"extractState".equals(method.name) || !method.desc.startsWith("(Lnet/minecraft/world/level/BlockAndTintGetter;")
                    || !method.desc.endsWith(")Lcom/supermartijn642/fusion/api/util/Pair;")) continue;
            return () -> {
                // Reuse the captured count and the original loop exit, including all predicate cache accesses.
                var code = BytecodeInstructions.of(method).code();
                var skip = new InsnList();
                skip.add(new VarInsnNode(ALOAD, 0));
                skip.add(code[1].clone(null));
                skip.add(new JumpInsnNode(IFEQ, ((JumpInsnNode) code[14]).label));
                method.instructions.insert(code[10], skip);
            };
        }
        return null;
    }

    static MixinModule sodium() {
        var slice = new RenderTarget(SLICE, ChunkSamplingModules::lazyBias);
        var color = BiomeSliceModules.target("net.caffeinemc.mods.sodium.client.world.biome.LevelColorCache",
                "b36cb472a2ab863b45cacbb4be75f59cb84fb30c0ac63d4672e65942c54ef382",
                "2c33e39ead352b908d521c59c295fc287c99814070d212040c40c2d72ffc4db5",
                "391023a4947071e5827b5960dfbcf861cfa7224d539c61fdbbfaa80d876efb0e");
        return MixinModule.forMod("sodium_biome", "sodium", "Sodium biome bias", "sodium")
                .anchors(SLICE)
                .optInPatch("BiomeSliceReadMixin", "stannum.biomeSliceRead", color::matches, color::patch)
                .patch("LazyBiomeBiasMixin", "stannum.lazyBiomeBias", p ->
                        MixinModules.matchesBody(p, SLICE + "$BiasMap", "<init>,set,getX,getY,getZ",
                                "200cf299220301a6aff9e5ee2336dde1de723426d36969cfd940010978a94c6e")
                                && slice.matches(p), slice::patch)
                .build();
    }

    private static Runnable lazyBias(ClassNode node) {
        if (!body(node, "<init>,update,copyBiomeData,calculateBias,calculateUniform,getBiome,getBiomeUsingVoronoi",
                "c6a27544e0e66f19a0a8bdc13d2c8340dbb3390e7ff03525d3e3bf184f7abbbd")) return null;
        MethodNode update = null;
        MethodNode lookup = null;
        for (var method : node.methods) {
            if (method.name.equals("update")) update = method;
            if (method.name.equals("getBiomeUsingVoronoi")) lookup = method;
            for (var op : method.instructions) {
                if (op instanceof FieldInsnNode field && node.name.equals(field.owner) && "bias".equals(field.name)
                        && !method.name.equals("<init>") && !method.name.equals("getBiomeUsingVoronoi")
                        && !method.name.equals("calculateBias")) return null;
            }
        }
        if (update == null || lookup == null) return null;
        var read = lookup;
        var write = update;
        return () -> {
            node.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, PENDING, "Z", null, null));
            var compute = BytecodeInstructions.of(write).code()[30];
            // The slice is task-local. Mark only after the source biomes and seed have been copied.
            write.instructions.insertBefore(compute, new InsnNode(ICONST_1));
            write.instructions.set(compute, new FieldInsnNode(PUTFIELD, node.name, PENDING, "Z"));
            var check = new InsnList();
            var done = new LabelNode();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new FieldInsnNode(GETFIELD, node.name, PENDING, "Z"));
            check.add(new JumpInsnNode(IFEQ, done));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(compute);
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new InsnNode(ICONST_0));
            check.add(new FieldInsnNode(PUTFIELD, node.name, PENDING, "Z"));
            check.add(done);
            check.add(RenderTarget.frame(read, node.name, INTEGER, INTEGER, INTEGER));
            read.instructions.insert(check);
        };
    }

    static MixinModule entityCulling() {
        String root = "dev.tr7zw.entityculling.versionless.occlusionculling.";
        var voxel = new RenderTarget(root + "OcclusionCullingInstance", node -> {
            String vector = "L" + root.replace('.', '/') + "util/Vec3d;";
            var method = RenderTarget.method(node, "isVoxelVisible", "(" + vector + vector + "BB)Z",
                    "894fde44a247578867ef9be2392c5767391bc78eac3816db24e59f9e045368df");
            if (method == null) return null;
            var graph = BytecodeInstructions.of(method);
            var code = graph.code();
            if (!graph.jumpsTo(180, 210)) return null;
            return () -> {
                // Invalid masks retain the entire original selector. Both branches build rays in the same order.
                var selection = new InsnList();
                selection.add(new VarInsnNode(ALOAD, 0));
                selection.add(code[3].clone(null));
                selection.add(new VarInsnNode(ILOAD, 3));
                selection.add(new VarInsnNode(ILOAD, 4));
                selection.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/VoxelSamples",
                        "select", "([ZII)Z", false));
                selection.add(new JumpInsnNode(IFNE, ((JumpInsnNode) code[180]).label));
                method.instructions.insertBefore(code[2], selection);
            };
        });
        return MixinModule.forMod("entityculling_voxels", "entityculling", "Entity Culling voxel sampling", "entityculling")
                .anchors(voxel.owner())
                .optInPatch("VoxelPointsMixin", "stannum.voxelSamples", voxel::matches, voxel::patch)
                .build();
    }
}
