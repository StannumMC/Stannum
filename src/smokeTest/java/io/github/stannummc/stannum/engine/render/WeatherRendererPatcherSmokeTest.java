package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.compat.WeatherColumnRandom;
import net.minecraft.util.RandomSource;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

public final class WeatherRendererPatcherSmokeTest {
    public static void main(String[] args) throws Exception {
        verifyColumnSamples();
        try (InputStream bytes = WeatherRendererPatcherSmokeTest.class.getResourceAsStream(
                "/net/minecraft/client/renderer/LevelRenderer.class")) {
            ClassNode vanilla = read(bytes);
            check(WeatherRendererPatcher.patch(vanilla).equals(new WeatherRendererPatcher.Result(true, 0, false, true)),
                    "Expected random reuse and native columns without Subtle Effects");
            check(WeatherRendererPatcher.patch(vanilla).equals(new WeatherRendererPatcher.Result(false, 0, false, false)),
                    "Applying twice must do nothing");
        }
        try (InputStream bytes = WeatherRendererPatcherSmokeTest.class.getResourceAsStream(
                "/net/minecraft/client/renderer/LevelRenderer.class")) {
            ClassNode changed = read(bytes);
            MethodNode draw = changed.methods.stream().filter(method -> method.name.equals("m_109703_"))
                    .findFirst().orElseThrow();
            for (var instruction : draw.instructions) {
                if (instruction instanceof LdcInsnNode seed && Integer.valueOf(45_238_971).equals(seed.cst)) {
                    seed.cst = 45_238_973;
                    break;
                }
            }
            var result = WeatherRendererPatcher.patch(changed);
            check(result.randomReused() && !result.nativeColumns(), "Changed seed formula must use the Java sequence");
        }
        if (args.length != 0) verifyWovenFixture(Path.of(args[0]));
        System.out.println("PASS: rain and snow random sequences match and weather changes are structurally gated");
    }

    private static void verifyColumnSamples() {
        Random seeds = new Random(310);
        RandomSource reused = null;
        for (int column = 0; column < 10_000; column++) {
            long seed = seeds.nextLong();
            RandomSource original = RandomSource.m_216335_(seed);
            RandomSource next = WeatherColumnRandom.forColumn(seed, reused);
            check(reused == null || reused == next, "Weather reused a different random object");
            reused = next;
            check(original.m_188501_() == reused.m_188501_(), "Rain sample changed");
            // Alternating Gaussian counts also verifies resetting an unused half of a pair.
            if (column % 3 != 0) {
                check(original.m_188500_() == reused.m_188500_(), "Snow uniform sample changed");
                check(original.m_188583_() == reused.m_188583_(), "Snow Gaussian sample changed");
                if (column % 2 == 0) check(original.m_188583_() == reused.m_188583_(), "Paired snow sample changed");
            }
        }
    }

    private static void verifyWovenFixture(Path path) throws Exception {
        try (InputStream bytes = Files.newInputStream(path)) {
            ClassNode original = read(bytes);
            for (MethodNode method : original.methods) {
                if (method.tryCatchBlocks.isEmpty()) method.tryCatchBlocks = null;
            }
            check(WeatherRendererPatcher.patch(original).equals(new WeatherRendererPatcher.Result(true, 8, true, true)),
                    "Expected all eight rain/snow vertices and the terminal color fallback to match");
        }
        try (InputStream bytes = Files.newInputStream(path)) {
            ClassNode chained = read(bytes);
            MethodNode bridge = chained.methods.stream().filter(m -> m.name.startsWith("mixinextras$bridge$m_85950_"))
                    .findFirst().orElseThrow();
            for (var instruction : bridge.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.equals("m_85950_")) {
                    call.name = "otherColorHook";
                    break;
                }
            }
            var result = WeatherRendererPatcher.patch(chained);
            check(result.directColorSites() == 8 && !result.unboxedFallback(), "A different color hook must stay chained");
        }
    }

    private static ClassNode read(InputStream bytes) throws Exception {
        var node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES);
        return node;
    }

    private static void check(boolean condition, String failure) {
        if (!condition) throw new AssertionError(failure);
    }
}
