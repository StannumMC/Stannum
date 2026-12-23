package io.github.stannummc.stannum.worldgen;

import io.github.stannummc.stannum.compat.BiomeCornerLookupBytecodePatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import static org.objectweb.asm.Opcodes.*;

public final class BiomeCornerLookupSmokeTest {
    public static void main(String[] args) throws IOException {
        int[] expected = new int[3];
        int[] actual = new int[3];
        int[] lookups = new int[1];
        var palette = new java.util.concurrent.atomic.AtomicReference<Holder<Biome>>(new Holder.Direct<>(null));
        BiomeManager.NoiseBiomeSource baselineSource = (x, y, z) -> {
            expected[0] = x;
            expected[1] = y;
            expected[2] = z;
            return null;
        };
        BiomeManager.NoiseBiomeSource liveSource = (x, y, z) -> {
            actual[0] = x;
            actual[1] = y;
            actual[2] = z;
            lookups[0]++;
            return palette.get();
        };
        var random = new Random(31);
        var position = new BlockPos.MutableBlockPos();
        int total = 0;
        for (int i = 0; i < 12; i++) {
            long seed = random.nextLong();
            var baseline = new BiomeManager(baselineSource, seed);
            for (int x = -32; x <= 32; x++) {
                for (int y = -80; y < 320; y += 3) {
                    for (int z = -7; z <= 7; z++) {
                        position.m_122178_(x, y, z);
                        check(baseline, liveSource, seed, position, expected, actual);
                        total++;
                    }
                }
            }
            for (int j = 0; j < 384; j++) {
                position.m_122178_(random.nextInt(), random.nextInt(), random.nextInt());
                check(baseline, liveSource, seed, position, expected, actual);
                total++;
            }
        }
        if (lookups[0] != total) throw new AssertionError("Missed a live biome lookup");
        var before = BiomeCornerLookup.getBiome(liveSource, 1L, position);
        palette.set(new Holder.Direct<>(null));
        var after = BiomeCornerLookup.getBiome(liveSource, 1L, position);
        if (after == before || after != palette.get()) throw new AssertionError("Stale biome after palette update");
        checkCallbackElision();
        System.out.println("PASS: " + total + " biome lookups matched vanilla's chosen quart coordinates; "
                + lookups[0] + " source lookups.");
    }

    private static void checkCallbackElision() throws IOException {
        String cir = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
        ClassNode target = readClass("/net/minecraft/world/level/biome/BiomeManager.class");
        ClassNode mixin = readClass("/io/github/stannummc/stannum/mixin/vanilla/BiomeCornerLookupMixin.class");
        MethodNode lookup = target.methods.stream().filter(m -> m.name.equals("m_204214_")).findFirst().orElseThrow();
        MethodNode handler = mixin.methods.stream().filter(m -> m.name.equals("stannum$lookupCorner")).findFirst().orElseThrow();
        handler.name = "handler$test$stannum$lookupCorner";
        for (var instruction : handler.instructions) {
            if (instruction instanceof FieldInsnNode field && field.owner.equals(mixin.name)) field.owner = target.name;
        }
        target.methods.add(handler);
        LabelNode resume = new LabelNode();
        int local = lookup.maxLocals++;
        InsnList calls = new InsnList();
        calls.add(new TypeInsnNode(NEW, cir));
        calls.add(new InsnNode(DUP));
        calls.add(new LdcInsnNode("m_204214_"));
        calls.add(new InsnNode(ICONST_1));
        calls.add(new MethodInsnNode(INVOKESPECIAL, cir, "<init>", "(Ljava/lang/String;Z)V", false));
        calls.add(new VarInsnNode(ASTORE, local));
        calls.add(new VarInsnNode(ALOAD, 0));
        calls.add(new VarInsnNode(ALOAD, 1));
        calls.add(new VarInsnNode(ALOAD, local));
        calls.add(new MethodInsnNode(INVOKESPECIAL, target.name, handler.name, handler.desc, false));
        calls.add(new VarInsnNode(ALOAD, local));
        calls.add(new MethodInsnNode(INVOKEVIRTUAL, cir, "isCancelled", "()Z", false));
        calls.add(new JumpInsnNode(IFEQ, resume));
        calls.add(new VarInsnNode(ALOAD, local));
        calls.add(new MethodInsnNode(INVOKEVIRTUAL, cir, "getReturnValue", "()Ljava/lang/Object;", false));
        calls.add(new TypeInsnNode(CHECKCAST, "net/minecraft/core/Holder"));
        calls.add(new InsnNode(ARETURN));
        calls.add(resume);
        lookup.instructions.insert(calls);

        FieldInsnNode option = (FieldInsnNode) Arrays.stream(handler.instructions.toArray())
                .filter(n -> n.getOpcode() == GETSTATIC).findFirst().orElseThrow();
        String originalName = option.name;
        option.name = "unknownOption";
        if (BiomeCornerLookupBytecodePatcher.patch(target)) throw new AssertionError("Unknown handler was replaced");
        option.name = originalName;
        if (!BiomeCornerLookupBytecodePatcher.patch(target) || BiomeCornerLookupBytecodePatcher.patch(target)) {
            throw new AssertionError("Expected exactly one successful lookup patch");
        }
        boolean remaining = Arrays.stream(lookup.instructions.toArray())
                .anyMatch(n -> n instanceof TypeInsnNode type && type.getOpcode() == NEW && type.desc.equals(cir));
        if (remaining) throw new AssertionError("Direct lookup still allocates its callback");
    }

    private static ClassNode readClass(String resource) throws IOException {
        try (var stream = BiomeCornerLookupSmokeTest.class.getResourceAsStream(resource)) {
            ClassNode result = new ClassNode();
            new ClassReader(stream).accept(result, 0);
            return result;
        }
    }

    private static void check(BiomeManager baseline, BiomeManager.NoiseBiomeSource liveSource, long seed,
                              BlockPos position, int[] expected, int[] actual) {
        baseline.m_204214_(position);
        BiomeCornerLookup.getBiome(liveSource, seed, position);
        if (!Arrays.equals(expected, actual)) {
            throw new AssertionError("Biome corners differ at " + position);
        }
    }
}
