package io.github.stannummc.stannum.worldgen;

import net.minecraft.util.CubicSampler;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

public final class FastCubicSamplerSmokeTest {
    public static void main(String[] args) {
        Random random = new Random(20261125L);
        CubicSampler.Vec3Fetcher fetcher = (x, y, z) -> {
            long h = (long) x * 341873128712L ^ (long) y * 132897987541L ^ (long) z * 42317861L;
            h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
            double vx = ((h & 0xFFFFFL) / (double) 0xFFFFFL) * 2.0D - 0.5D;
            double vy = (((h >>> 20) & 0xFFFFFL) / (double) 0xFFFFFL) * 2.0D - 0.5D;
            double vz = (((h >>> 40) & 0xFFFFFL) / (double) 0xFFFFFL) * 2.0D - 0.5D;
            return new Vec3(vx, vy, vz);
        };

        int total = 0;
        double[] edgeCoords = {
                0.0D, -0.0D, 1.0D, -1.0D, 0.5D, -0.5D,
                Math.nextDown(1.0D), Math.nextUp(0.0D), Math.nextDown(0.0D),
                12345.6789D, -98765.4321D
        };
        for (double x : edgeCoords) {
            for (double y : edgeCoords) {
                verify(new Vec3(x, y, -x + 0.25D * y), fetcher);
                total++;
            }
        }

        for (int i = 0; i < 1200; i++) {
            double x = (random.nextDouble() - 0.5D) * 60000.0D;
            double y = (random.nextDouble() - 0.25D) * 512.0D;
            double z = (random.nextDouble() - 0.5D) * 60000.0D;
            verify(new Vec3(x, y, z), fetcher);
            total++;
        }

        for (int i = 0; i < 10000; i++) {
            int rgb = i == 0 ? 0 : i == 1 ? -1 : random.nextInt();
            Vec3 sample = SkyColorVectors.fromRgb(rgb);
            if (!Vec3.m_82501_(rgb).equals(sample) || sample != SkyColorVectors.fromRgb(rgb ^ 0xFF000000)) {
                throw new AssertionError("Sky color conversion or repeated RGB lookup differs");
            }
        }
        Vec3 spot = new Vec3(-5.71, 63.4, 31.02);
        CubicSampler.Vec3Fetcher vanillaColors = (x, y, z) -> Vec3.m_82501_(skySample(x, y, z));
        CubicSampler.Vec3Fetcher reusedColors = (x, y, z) -> SkyColorVectors.fromRgb(skySample(x, y, z));
        if (!CubicSampler.m_130038_(spot, vanillaColors).equals(FastCubicSampler.sample(spot, reusedColors))) {
            throw new AssertionError("Cached sky colors changed the interpolated result");
        }
        System.out.println("PASS: " + total + " CubicSampler positions matched vanilla IEEE-754 bits.");
    }

    private static int skySample(int x, int y, int z) {
        return ((x * 31 + y * 17 + z) & 7) | 0x77ADF8;
    }

    private static void verify(Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        Vec3 expected = CubicSampler.m_130038_(pos, fetcher);
        Vec3 actual = FastCubicSampler.sample(pos, fetcher);
        if (Double.doubleToLongBits(expected.f_82479_) != Double.doubleToLongBits(actual.f_82479_)
                || Double.doubleToLongBits(expected.f_82480_) != Double.doubleToLongBits(actual.f_82480_)
                || Double.doubleToLongBits(expected.f_82481_) != Double.doubleToLongBits(actual.f_82481_)) {
            throw new AssertionError("Bit mismatch at " + pos + ": expected=" + expected + ", actual=" + actual);
        }
    }
}
