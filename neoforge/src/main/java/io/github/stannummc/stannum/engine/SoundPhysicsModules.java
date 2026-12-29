package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class SoundPhysicsModules {
    private static final String ROOT = "com.sonicether.soundphysics.";
    private static final String INDEX = "io/github/stannummc/stannum/compat/SoundChunkIndex";
    private static final String RAYS = "io/github/stannummc/stannum/compat/InitialSoundRays";
    private static final String MAP = "Ljava/util/HashMap;";
    private static final String FIELD = "stannum$soundIndex";

    private SoundPhysicsModules() {}

    static MixinModule module() {
        var snapshot = new RenderTarget(ROOT + "world.ClonedClientLevel", SoundPhysicsModules::chunkIndex);
        var audio = new RenderTarget(ROOT + "SoundPhysics", SoundPhysicsModules::rays);
        return MixinModule.forMod("soundphysics_sampling", "soundphysics", "Sound Physics Remastered", "sound_physics_remastered")
                .anchors(snapshot.owner(), audio.owner())
                .optInPatch("SoundChunkIndexMixin", "stannum.soundChunkIndex", p -> snapshot.matches(p)
                        && MixinModules.matchesBody(p, "net.minecraft.world.level.ChunkPos", "<init>,hashCode,equals",
                        "348a9ede086166edce4d1f848e7c026320093f924b261f0252a0463dfdde76c9"), snapshot::patch)
                .optInPatch("InitialSoundRaysMixin", "stannum.initialSoundRays", audio::matches, audio::patch)
                .build();
    }

    private static Runnable chunkIndex(ClassNode n) {
        var create = method(n, "<init>", "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/core/BlockPos;JI)V",
                "a5a6983663297a623fdeb828aca63cdd1fad168f9ee323394927f604815d4fea");
        var chunk = method(n, "getChunk", "(II)Lcom/sonicether/soundphysics/world/ClonedLevelChunk;",
                "00e73a422c410ffe518ff5000fa61c9f6f2d6d11e712514a0bc66b2f9c75cdc5");
        String pos = "(Lnet/minecraft/core/BlockPos;)";
        var block = method(n, "getBlockState", pos + "Lnet/minecraft/world/level/block/state/BlockState;",
                "0ff6175c759e835e1aa0d2bc719e26e5c3eb79cd62721bd4877d38f81fb621b1");
        var fluid = method(n, "getFluidState", pos + "Lnet/minecraft/world/level/material/FluidState;",
                "b4f42d7d5c6b4371747af421cfa98cd77b6029ad99cba22c7f5e036ca3bb9b93");
        var entity = method(n, "getBlockEntity", pos + "Lnet/minecraft/world/level/block/entity/BlockEntity;",
                "293e9cf2337fa6a2127a2353919a9346efee07deaa0ae03a5f455f970a70458d");
        if (create == null || chunk == null || block == null || fluid == null || entity == null
                || n.fields.stream().anyMatch(f -> f.name.equals(FIELD))
                || n.fields.stream().noneMatch(f -> f.name.equals("clonedLevelChunks") && MAP.equals(f.desc)
                && (f.access & (ACC_PRIVATE | ACC_FINAL | ACC_STATIC)) == (ACC_PRIVATE | ACC_FINAL))) return null;
        for (var m : n.methods) {
            if (m == create || m == chunk || m == block || m == fluid || m == entity) continue;
            for (var op : m.instructions) {
                if (op instanceof FieldInsnNode field && n.name.equals(field.owner) && "clonedLevelChunks".equals(field.name)) return null;
            }
        }
        return () -> {
            n.fields.add(new FieldNode(ACC_PRIVATE | ACC_FINAL | ACC_SYNTHETIC, FIELD, "L" + INDEX + ";", null, null));
            var build = new InsnList();
            build.add(new VarInsnNode(ALOAD, 0));
            build.add(new VarInsnNode(ALOAD, 8));
            build.add(new VarInsnNode(ALOAD, 9));
            build.add(new VarInsnNode(ILOAD, 5));
            build.add(new MethodInsnNode(INVOKESTATIC, INDEX, "build",
                    "(" + MAP + "Lnet/minecraft/world/level/ChunkPos;I)L" + INDEX + ";", false));
            build.add(new FieldInsnNode(PUTFIELD, n.name, FIELD, "L" + INDEX + ";"));
            create.instructions.insertBefore(BytecodeInstructions.of(create).code()[90], build);
            for (var m : List.of(block, fluid)) lookup(n.name, m, 7, 17);
            lookup(n.name, chunk, 0, 4);
            lookup(n.name, entity, 0, 10);
        };
    }

    private static void lookup(String owner, MethodNode m, int start, int constructor) {
        var code = BytecodeInstructions.of(m).code();
        var in = m.instructions;
        in.set(code[start], new VarInsnNode(ALOAD, 0));
        in.set(code[start + 1], new FieldInsnNode(GETFIELD, owner, FIELD, "L" + INDEX + ";"));
        in.insertBefore(code[start + 2], new VarInsnNode(ALOAD, 0));
        in.insertBefore(code[start + 2], new FieldInsnNode(GETFIELD, owner, "clonedLevelChunks", MAP));
        // Keep the original coordinate getters and arithmetic. Only remove the temporary key and Map.get.
        for (int i = constructor; i < constructor + 5; i++) in.remove(code[i]);
        in.set(code[constructor + 5], new MethodInsnNode(INVOKESTATIC, INDEX, "get",
                "(L" + INDEX + ";" + MAP + "II)Ljava/lang/Object;", false));
        m.maxStack = Math.max(5, m.maxStack);
        // The key's store vanished. Remove its type from both compressed APPEND and expanded frames.
        for (var op : in) {
            if (op instanceof FrameNode frame && frame.local != null)
                frame.local.replaceAll(t -> "net/minecraft/world/level/ChunkPos".equals(t) ? TOP : t);
        }
        if (m.localVariables != null) m.localVariables.removeIf(v -> "Lnet/minecraft/world/level/ChunkPos;".equals(v.desc));
    }

    private static Runnable rays(ClassNode n) {
        String args = "(IDDDLnet/minecraft/sounds/SoundSource;Lnet/minecraft/resources/ResourceLocation;F)Lnet/minecraft/world/phys/Vec3;";
        var method = method(n, "evaluateEnvironment", args, "acbeb93f6becf8f9f18ab419ec59f8702c7e0724e22cbd08c10d7bd415da8fe9");
        if (method == null) method = method(n, "evaluateEnvironment", args, "f1592a4149a4cfd3ffba8d40ecdb5e0ac15b493e829203c5298ba07b3982a043");
        if (method == null) return null;
        var original = method;
        return () -> {
            var copy = RenderLocals.expanded(n, original);
            var graph = BytecodeInstructions.of(copy);
            var code = graph.code();
            int first = code.length == 1078 ? 330 : 336;
            int exit = graph.labels().get(((JumpInsnNode) code[first + 4]).label);
            int slot = copy.maxLocals++;
            RenderLocals.append(copy, first + 1, exit - 1, slot, RAYS);
            copy.instructions.insertBefore(code[first], new VarInsnNode(ILOAD, 34));
            copy.instructions.insertBefore(code[first], new MethodInsnNode(INVOKESTATIC, RAYS, "select", "(I)L" + RAYS + ";", false));
            copy.instructions.insertBefore(code[first], new VarInsnNode(ASTORE, slot));
            var sample = new InsnList();
            // Slot 44 is dead after direction construction, but is still typed float by the original loop frames.
            sample.add(new InsnNode(FCONST_0));
            sample.add(new VarInsnNode(FSTORE, 44));
            sample.add(new VarInsnNode(ALOAD, slot));
            sample.add(new VarInsnNode(ILOAD, 41));
            sample.add(new VarInsnNode(FLOAD, 42));
            sample.add(new VarInsnNode(FLOAD, 43));
            sample.add(new MethodInsnNode(INVOKESTATIC, RAYS, "direction", "(L" + RAYS + ";IFF)Lnet/minecraft/world/phys/Vec3;", false));
            copy.instructions.insertBefore(code[first + 18], sample);
            for (int i = first + 18; i <= first + 46; i++) copy.instructions.remove(code[i]);
            n.methods.set(n.methods.indexOf(original), copy);
        };
    }
}
