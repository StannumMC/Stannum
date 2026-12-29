package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageAgriculturePatches {
    private StorageAgriculturePatches() {}

    private static final String CACHE = "com.blakebr0.mysticalagriculture.api.lib.AbilityCache";
    private static final String BLOCK = "com.blakebr0.mysticalagriculture.block.GrowthAcceleratorBlock";
    static final String HELPER = "io/github/stannummc/stannum/compat/storage/AgriculturalQueries";
    private static final String LEVEL = "Lnet/minecraft/server/level/ServerLevel;";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String RANDOM = "Lnet/minecraft/util/RandomSource;";

    static MixinModule module() {
        return MixinModule.forMod("mysticalagriculture", "mysticalagriculture", "Mystical Agriculture", "mysticalagriculture")
                .anchors(BLOCK, CACHE)
                .serverPatch("AbilitySnapshotMixin", "stannum.abilitySnapshot",
                        p -> ABILITIES.matches(p, CACHE), n -> ABILITIES.edit(n, true))
                .serverPatch("AcceleratedGrowthMixin", "stannum.growthAccelerator",
                        p -> StoragePositionPatches.canScan(p, BLOCK, GROW), n -> GROW.edit(n, true))
                .build();
    }

    static final Edit ABILITIES = (target, apply) -> {
        var get = method(target, "getCachedAbilities", "(Lnet/minecraft/world/entity/player/Player;)Ljava/util/Set;");
        if (!original(get, "1ce1c599fed19b412ad245e3")
                || !original(method(target, "lambda$getCachedAbilities$1", "(Ljava/lang/String;Ljava/util/Map$Entry;)Z"),
                        "8693e2241473973642a98f05")
                || !original(method(target, "<clinit>", "()V"), "39264ad4069c469e5aff0198")) return false;
        if (apply) {
            // Do not cache the player key or delete entries during traversal. The returned set
            // remains a new mutable snapshot, including when no ability matched.
            var code = BytecodeInstructions.of(get).code();
            get.instructions.insertBefore(code[5], code[7].clone(null));
            get.instructions.insertBefore(code[5], new MethodInsnNode(INVOKESTATIC, HELPER, "abilities",
                    "(Ljava/util/Map;Ljava/lang/String;)Ljava/util/Set;", false));
            for (int i = 5; i <= 14; i++) get.instructions.remove(code[i]);
        }
        return true;
    };

    static final Edit GROW = (target, apply) -> {
        boolean neo = target.version >= V21;
        var tick = method(target, neo ? "tick" : "m_213897_",
                "(Lnet/minecraft/world/level/block/state/BlockState;" + LEVEL + POS + RANDOM + ")V");
        if (!original(tick, neo ? "46a4959e7aff04fb09935695" : "a25ea9d9da7205b8817a8556")
                || !original(method(target, "lambda$tick$0", "(" + LEVEL + POS + ")Z"),
                        neo ? "32f637f8c4af62677326b4a6" : "49a088b1538ae54a0de4933b")
                || !original(method(target, "lambda$tick$1", "(" + LEVEL + RANDOM + POS + ")V"),
                        neo ? "51d147d0a9ba0d08e33172fd" : "8df0e429b2fd8c71f11555c2")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(tick).code();
            var positions = (MethodInsnNode) code[11];
            positions.name = neo ? "betweenClosed" : "m_121940_";
            positions.desc = "(" + POS + POS + ")Ljava/lang/Iterable;";
            tick.instructions.remove(code[14]);
            tick.instructions.remove(code[15]);
            tick.instructions.set(code[19], new MethodInsnNode(INVOKESTATIC, HELPER, "grow",
                    "(Ljava/lang/Iterable;Ljava/util/function/Predicate;Ljava/util/function/Consumer;)V", false));
            tick.maxStack = Math.max(4, tick.maxStack);
        }
        return true;
    };
}
