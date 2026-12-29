package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Guards the complete control flow, including callbacks and branch targets, before editing small windows. */
final class GameplayCollectionPatcher {
    static final String CURIOS = "top.theillusivec4.curios.common.capability.CurioInventoryCapability$CurioInventoryWrapper";
    static final String MAID = "com.github.tartaricacid.touhoulittlemaid.init.registry.MobSpawnInfoRegistry";
    static final String MODELS = "com.moepus.flerovium.functions.FastSimpleBakedModelRenderer";
    static final String DART = "com.aetherteam.aether.client.renderer.player.layer.DartLayer";
    private static final String HELPER = "io/github/stannummc/stannum/compat/GameplayCollections";

    private GameplayCollectionPatcher() {}

    // Curios 5.11.0 and 5.14.1 use the same two reads of local 1. Never skip the equipment scan.
    static boolean modifiers(ClassNode node, boolean apply) {
        var m = method(node, "clearCachedSlotModifiers", "()V");
        if (!original(m, "964eab51b6df439183ceefc3")) return false;
        var put = uniqueCall(m, INVOKEINTERFACE, "com/google/common/collect/Multimap", "putAll",
                "(Ljava/lang/Object;Ljava/lang/Iterable;)Z");
        var view = uniqueCall(m, INVOKEINTERFACE, "com/google/common/collect/Multimap", "asMap", "()Ljava/util/Map;");
        var code = of(m).code();
        if (code[100] != put || code[107] != view) return false;
        if (!apply) return true;
        var instructions = m.instructions;
        var ready = new LabelNode();
        var firstWrite = new InsnList();
        firstWrite.add(new VarInsnNode(ALOAD, 1));
        firstWrite.add(new JumpInsnNode(IFNONNULL, ready));
        firstWrite.add(code[0].clone(null));
        firstWrite.add(new VarInsnNode(ASTORE, 1));
        firstWrite.add(ready);
        instructions.set(code[0], new InsnNode(ACONST_NULL));
        instructions.insertBefore(code[94], firstWrite);
        var done = new LabelNode();
        instructions.insertBefore(code[151], done);
        instructions.insertBefore(code[106], new VarInsnNode(ALOAD, 1));
        instructions.insertBefore(code[106], new JumpInsnNode(IFNULL, done));
        return true;
    }

    // Flerovium 1.2.14 and 1.2.19. Both loops must still evaluate the original pose and sprite callbacks.
    static boolean quads(ClassNode node, boolean apply) {
        var m = method(node, "renderQuadList", "(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;"
                + "Lnet/caffeinemc/mods/sodium/api/vertex/buffer/VertexBufferWriter;ILjava/util/List;"
                + "IILnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/color/item/ItemColor;)V");
        if (!original(m, "94af6190c1db753821a37f33")) return false;
        if (!apply) return true;
        var code = of(m).code();
        for (int i : new int[]{1, 49}) {
            m.instructions.set(code[i], new MethodInsnNode(INVOKESTATIC, HELPER, "quadIterator",
                    "(Ljava/util/List;)Ljava/util/Iterator;", false));
        }
        return true;
    }

    static boolean regularGuava(BytecodeProbe probe) {
        var list = probe.findClass("com.google.common.collect.RegularImmutableList");
        return original(method(list, "size", "()I"), "04a708543ebf6e747073b403")
                && original(method(list, "get", "(I)Ljava/lang/Object;"), "d11c9c75cd1d5effc4b95187")
                && original(method(list, "spliterator", "()Ljava/util/Spliterator;"), "d57eedc7e953702cf0ac1b61");
    }

    static boolean directionsCompatible(BytecodeProbe p) {
        var direction = p.findClass("net.minecraft.core.Direction");
        return directions(p.findClass(MODELS), false) && direction != null
                && direction.fields.stream().filter(f -> (f.access & ACC_ENUM) != 0).count() == 6
                && original(method(direction, "values", "()[Lnet/minecraft/core/Direction;"), "ba8e240037386e5e60f66cdb")
                && p.hasClass("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter");
    }

    static boolean directions(ClassNode node, boolean apply) {
        var render = method(node, "render", "(Lnet/minecraft/client/resources/model/SimpleBakedModel;"
                + "ILnet/minecraft/world/item/ItemStack;IILcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/caffeinemc/mods/sodium/api/vertex/buffer/VertexBufferWriter;Lnet/minecraft/client/color/item/ItemColors;)V");
        String field = "stannum$itemDirections";
        if (!original(render, "711dd7defe30dbdc484e3bd6") || node.fields.stream().anyMatch(f -> field.equals(f.name))) return false;
        if (!apply) return true;
        String desc = "[Lnet/minecraft/core/Direction;";
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_VOLATILE | ACC_SYNTHETIC, field, desc, null, null));
        var values = of(render).code()[17];
        var ready = new LabelNode();
        var read = new InsnList();
        read.add(new FieldInsnNode(GETSTATIC, node.name, field, desc));
        read.add(new InsnNode(DUP));
        read.add(new JumpInsnNode(IFNONNULL, ready));
        read.add(new InsnNode(POP));
        read.add(values.clone(null));
        read.add(new InsnNode(DUP));
        read.add(new FieldInsnNode(PUTSTATIC, node.name, field, desc));
        read.add(ready);
        render.instructions.insertBefore(values, read);
        render.instructions.remove(values);
        return true;
    }

    // Keep custom stream implementations and the exact order of stream() and predicate resolution on fallback.
    static boolean spawns(ClassNode node, boolean apply) {
        var m = method(node, "addMobSpawnInfo", "(Lnet/minecraftforge/event/level/LevelEvent$PotentialSpawns;)V");
        var predicate = method(node, "lambda$addMobSpawnInfo$0",
                "(Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;)Z");
        if (!original(m, "3a24f3c6fb9a459f8ef41382") || !original(predicate, "2bc502c53f09317c7ff77802")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var slow = new LabelNode();
        var result = new LabelNode();
        var guard = new InsnList();
        guard.add(new InsnNode(DUP));
        guard.add(new MethodInsnNode(INVOKESTATIC, HELPER, "standardSpawnList", "(Ljava/util/List;)Z", false));
        guard.add(new JumpInsnNode(IFEQ, slow));
        guard.add(code[33].clone(null)); // reuse the exact upstream lambda handle
        guard.add(new MethodInsnNode(INVOKESTATIC, HELPER, "hasSpawn", "(Ljava/util/List;Ljava/util/function/Predicate;)Z", false));
        guard.add(new JumpInsnNode(GOTO, result));
        guard.add(slow);
        m.instructions.insertBefore(code[32], guard);
        m.instructions.insert(code[34], result);
        return true;
    }

    static boolean seededRandom(BytecodeProbe probe) {
        var factory = method(probe.findClass("net.minecraft.util.RandomSource"), "m_216335_", "(J)Lnet/minecraft/util/RandomSource;");
        return original(factory, "087012660688914aeea5e204");
    }

    // Aether 1.5.1 / 1.5.2. Wait until after the observable entity ID read and original seed arithmetic.
    static boolean dart(ClassNode node, boolean apply) {
        var m = method(node, "m_6494_", "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
                + "ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V");
        if (!original(m, "e496fb263da76ecc43a4a03d")) return false;
        var factory = uniqueCall(m, INVOKESTATIC, "net/minecraft/util/RandomSource", "m_216335_",
                "(J)Lnet/minecraft/util/RandomSource;");
        if (factory == null) return false;
        if (!apply) return true;
        var positive = new LabelNode();
        var guard = new InsnList();
        guard.add(new VarInsnNode(ILOAD, 11));
        guard.add(new JumpInsnNode(IFGT, positive));
        guard.add(new InsnNode(POP2));
        guard.add(new InsnNode(RETURN));
        guard.add(positive);
        m.instructions.insertBefore(factory, guard);
        return true;
    }
}
