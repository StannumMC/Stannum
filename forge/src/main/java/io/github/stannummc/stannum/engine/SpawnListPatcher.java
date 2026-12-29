package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class SpawnListPatcher {
    private static final String ROOT = "org.embeddedt.modernfix.";
    private static final String SPAWNS = ".mixin.perf.potential_spawns_alloc.";
    private static final String EVENT = "net/minecraftforge/event/level/LevelEvent$PotentialSpawns";
    private static final String FACTORY = "net/minecraftforge/event/ForgeEventFactory";
    private static final String VERIFIED = "io/github/stannummc/stannum/compat/VerifiedSpawnFactory";
    private static final String RANDOM = "net/minecraft/util/random/WeightedRandomList";
    private static final String WEIGHTED = "L" + RANDOM + ";";
    private static final String ARGS = "Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/world/entity/MobCategory;"
            + "Lnet/minecraft/core/BlockPos;" + WEIGHTED + ")";
    private static final String SPAWNER = "(Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;)";
    private static final String REUSE = "(Ljava/util/List;" + ARGS + WEIGHTED;

    private SpawnListPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!GameplayCollectionPatcher.spawns(p.findClass(GameplayCollectionPatcher.MAID), false)
                || !GameplayCollectionPatcher.regularGuava(p)
                || !original(method(p.findClass("com.google.common.collect.ImmutableCollection"), "toArray",
                "()[Ljava/lang/Object;"), "624a112e7881e7b375d140ba")
                || !original(method(p.findClass(EVENT), "addSpawnerData", SPAWNER + "V"), "baf1b05bfff5d20908f5ce7f")
                || !original(method(p.findClass(FACTORY), "getPotentialSpawns", "(" + ARGS + WEIGHTED),
                "9041fd2bfbbbe84de26b265b")) return false;
        for (var side : List.of("forge", "common")) {
            String source = ROOT + side + SPAWNS;
            if (original(method(p.findClass(source + "PotentialSpawnsMixin"), "mfix$populateList", "()V"),
                    "51b137d0c1e7449e62dce643", "fd66a1a7eb79ec664c9631e2")
                    && original(method(p.findClass(source + "ForgeEventFactoryMixin"), "reuseOldList", REUSE),
                    "75dd02d523f0c56c939b5095")) return true;
        }
        return false;
    }

    private static boolean modernFix(MethodNode m, String suffix) {
        if (m == null) return false;
        String owner = mergedOwner(m);
        return (ROOT + "forge" + SPAWNS + suffix).equals(owner) || (ROOT + "common" + SPAWNS + suffix).equals(owner);
    }

    static boolean factory(ClassNode node) {
        var m = method(node, "getPotentialSpawns", "(" + ARGS + WEIGHTED);
        if (m == null || !FACTORY.equals(node.name) || node.interfaces.contains(VERIFIED)) return false;
        var code = of(m).code();
        if (code.length != 24 || !(code[22] instanceof MethodInsnNode reuse)
                || reuse.getOpcode() != INVOKESTATIC || !FACTORY.equals(reuse.owner) || !REUSE.equals(reuse.desc)
                || !reuse.name.endsWith("$reuseOldList")) return false;
        var handler = method(node, reuse.name, reuse.desc);
        if (!modernFix(handler, "ForgeEventFactoryMixin")) return false;
        var h = of(handler);
        if (h.code().length != 9 || !h.matches(0, List.of(variable(ALOAD, 0), variable(ALOAD, 4),
                member(INVOKEVIRTUAL, RANDOM, "m_146338_", "()Ljava/util/List;"), opcode(IF_ACMPNE)))
                || !h.jumpsTo(3, 6) || !h.matches(4, List.of(variable(ALOAD, 4), opcode(ARETURN)))
                || !h.matches(6, List.of(variable(ALOAD, 0), member(INVOKESTATIC, RANDOM, "m_146328_",
                "(Ljava/util/List;)" + WEIGHTED), opcode(ARETURN)))) return false;
        return node.interfaces.add(VERIFIED);
    }

    static boolean event(ClassNode node) {
        var m = method(node, "mfix$populateList", "()V");
        if (!original(m, "64a8f599c91106bda21b3ffc") || !EVENT.equals(node.name) || !modernFix(m, "PotentialSpawnsMixin")
                || !original(method(node, "getSpawnerDataList", "()Ljava/util/List;"), "786ff9b6e348ee2ab0ab5e79")) return false;
        int init = 0, add = 0, remove = 0;
        for (var handler : node.methods) {
            if (!mergedOwner(m).equals(mergedOwner(handler))) continue;
            if (handler.name.endsWith("$initializeSmartLists") && of(handler).code().length == 8) init++;
            if (!handler.name.endsWith("$populateList") || handler == m || of(handler).code().length != 3
                    || uniqueCall(handler, INVOKEVIRTUAL, EVENT, m.name, m.desc) == null) continue;
            if (uniqueCall(method(node, "addSpawnerData", SPAWNER + "V"), -1, EVENT, handler.name, handler.desc) != null) add++;
            if (uniqueCall(method(node, "removeSpawnerData", SPAWNER + "Z"), -1, EVENT, handler.name, handler.desc) != null) remove++;
        }
        if (init != 1 || add != 1 || remove != 1) return false;
        var code = of(m).code();
        m.instructions.remove(code[4]);
        m.instructions.remove(code[5]);
        m.instructions.set(code[8], new MethodInsnNode(INVOKESTATIC, VERIFIED, "copy", "(Ljava/util/List;)Ljava/util/ArrayList;", true));
        return true;
    }
}
