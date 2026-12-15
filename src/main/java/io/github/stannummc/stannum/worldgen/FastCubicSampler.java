package io.github.stannummc.stannum.worldgen;

import net.minecraft.util.CubicSampler;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class FastCubicSampler {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.fastCubicSampler", "true"));

    private FastCubicSampler() {}

    public static Vec3 sample(Vec3 pos, CubicSampler.Vec3Fetcher fetcher) {
        double posX = pos.m_7096_();
        double posY = pos.m_7098_();
        double posZ = pos.m_7094_();
        int baseX = Mth.m_14107_(posX);
        int baseY = Mth.m_14107_(posY);
        int baseZ = Mth.m_14107_(posZ);
        double fracX = posX - (double) baseX;
        double fracY = posY - (double) baseY;
        double fracZ = posZ - (double) baseZ;

        double wx0 = Mth.m_14139_(fracX, 1.0D, 0.0D);
        double wx1 = Mth.m_14139_(fracX, 4.0D, 1.0D);
        double wx2 = Mth.m_14139_(fracX, 6.0D, 4.0D);
        double wx3 = Mth.m_14139_(fracX, 4.0D, 6.0D);
        double wx4 = Mth.m_14139_(fracX, 1.0D, 4.0D);
        double wx5 = Mth.m_14139_(fracX, 0.0D, 1.0D);

        double wy0 = Mth.m_14139_(fracY, 1.0D, 0.0D);
        double wy1 = Mth.m_14139_(fracY, 4.0D, 1.0D);
        double wy2 = Mth.m_14139_(fracY, 6.0D, 4.0D);
        double wy3 = Mth.m_14139_(fracY, 4.0D, 6.0D);
        double wy4 = Mth.m_14139_(fracY, 1.0D, 4.0D);
        double wy5 = Mth.m_14139_(fracY, 0.0D, 1.0D);

        double wz0 = Mth.m_14139_(fracZ, 1.0D, 0.0D);
        double wz1 = Mth.m_14139_(fracZ, 4.0D, 1.0D);
        double wz2 = Mth.m_14139_(fracZ, 6.0D, 4.0D);
        double wz3 = Mth.m_14139_(fracZ, 4.0D, 6.0D);
        double wz4 = Mth.m_14139_(fracZ, 1.0D, 4.0D);
        double wz5 = Mth.m_14139_(fracZ, 0.0D, 1.0D);

        double totalWeight = 0.0D;
        double accX = 0.0D;
        double accY = 0.0D;
        double accZ = 0.0D;

        for (int ix = 0; ix < 6; ix++) {
            double wx = select(ix, wx0, wx1, wx2, wx3, wx4, wx5);
            int sampleX = baseX - 2 + ix;
            for (int iy = 0; iy < 6; iy++) {
                double wxwy = wx * select(iy, wy0, wy1, wy2, wy3, wy4, wy5);
                int sampleY = baseY - 2 + iy;
                for (int iz = 0; iz < 6; iz++) {
                    double weight = wxwy * select(iz, wz0, wz1, wz2, wz3, wz4, wz5);
                    int sampleZ = baseZ - 2 + iz;
                    totalWeight += weight;
                    Vec3 sample = fetcher.m_130041_(sampleX, sampleY, sampleZ);
                    accX += sample.f_82479_ * weight;
                    accY += sample.f_82480_ * weight;
                    accZ += sample.f_82481_ * weight;
                }
            }
        }

        double inv = 1.0D / totalWeight;
        return new Vec3(accX * inv, accY * inv, accZ * inv);
    }

    private static double select(int index, double w0, double w1, double w2, double w3, double w4, double w5) {
        return switch (index) {
            case 0 -> w0;
            case 1 -> w1;
            case 2 -> w2;
            case 3 -> w3;
            case 4 -> w4;
            default -> w5;
        };
    }
}
