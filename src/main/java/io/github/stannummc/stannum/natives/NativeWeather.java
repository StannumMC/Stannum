package io.github.stannummc.stannum.natives;

import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;

import java.nio.ByteBuffer;

/** Column seeds are independent of game time, world identity, and precipitation type. */
public final class NativeWeather {
    private static final int WIDTH = 32;
    private static final int COUNT = WIDTH * WIDTH;
    private static final int SNOW_INPUTS = 5;
    private static final int SNOW_SAMPLES = 4;
    private static final ThreadLocal<Workspace> WORKSPACE = ThreadLocal.withInitial(Workspace::new);

    private NativeWeather() {}

    public static Columns columns(int cameraX, int cameraZ, int radius) {
        if (radius < 0 || radius >= WIDTH / 2 || !NativeKernels.available(NativeKernels.Kernel.WEATHER)) {
            return null;
        }
        Workspace work = WORKSPACE.get();
        if (!work.ensureBuffer()) {
            return null;
        }
        Columns cached = work.current;
        if (cached == null || !cached.covers(cameraX, cameraZ, radius)) {
            cached = new Columns(cameraX - WIDTH / 2, cameraZ - WIDTH / 2, work);
            work.current = cached;
        }
        return cached;
    }

    public static float rain(RandomSource original, Columns columns, int x, int z) {
        if (columns != null && original.getClass() == LegacyRandomSource.class) {
            float[] samples = columns.rain();
            int column = columns.index(x, z);
            if (samples != null && column >= 0) {
                return samples[column];
            }
        }
        return original.m_188501_();
    }

    public static double snowUniform(RandomSource original, Columns columns, int x, int z, int sample) {
        return snow(original, columns, x, z, sample, false);
    }

    public static double snowGaussian(RandomSource original, Columns columns, int x, int z, int sample) {
        return snow(original, columns, x, z, sample, true);
    }

    private static double snow(RandomSource original, Columns columns, int x, int z, int sample, boolean gaussian) {
        if (columns != null && original.getClass() == LegacyRandomSource.class) {
            double[] samples = columns.snow();
            int column = columns.index(x, z);
            if (samples != null && column >= 0) {
                return samples[column * SNOW_SAMPLES + sample];
            }
        }
        return gaussian ? original.m_188583_() : original.m_188500_();
    }

    public static final class Columns {
        private final int minX;
        private final int minZ;
        private final Workspace work;
        private float[] rain;
        private double[] snow;
        private boolean triedRain;
        private boolean triedSnow;

        private Columns(int minX, int minZ, Workspace work) {
            this.minX = minX;
            this.minZ = minZ;
            this.work = work;
        }

        private boolean covers(int x, int z, int radius) {
            int dx = x - minX;
            int dz = z - minZ;
            return dx >= radius && dx < WIDTH - radius && dz >= radius && dz < WIDTH - radius;
        }

        private int index(int x, int z) {
            int dx = x - minX;
            int dz = z - minZ;
            return (dx | dz) >= 0 && dx < WIDTH && dz < WIDTH ? dz * WIDTH + dx : -1;
        }

        private float[] rain() {
            if (!triedRain) {
                triedRain = true;
                if (work.ensureBuffer() && NativeKernels.weather(work.buffer, minX, minZ, false)) {
                    float[] samples = new float[COUNT];
                    work.buffer.asFloatBuffer().get(0, samples);
                    if (work.rainChecked || verify(samples, null)) {
                        work.rainChecked = true;
                        rain = samples;
                    }
                }
            }
            return rain;
        }

        private double[] snow() {
            if (!triedSnow) {
                triedSnow = true;
                if (work.ensureBuffer() && NativeKernels.weather(work.buffer, minX, minZ, true)) {
                    var values = work.buffer.asDoubleBuffer();
                    double[] samples = new double[COUNT * SNOW_SAMPLES];
                    for (int column = 0; column < COUNT; column++) {
                        int source = column * SNOW_INPUTS;
                        int dest = column * SNOW_SAMPLES;
                        double norm = values.get(source + 3);
                        double scale = Math.sqrt(-2.0 * Math.log(norm) / norm);
                        samples[dest] = values.get(source);
                        samples[dest + 1] = values.get(source + 1) * scale;
                        samples[dest + 2] = values.get(source + 4);
                        samples[dest + 3] = values.get(source + 2) * scale;
                    }
                    if (work.snowChecked || verify(null, samples)) {
                        work.snowChecked = true;
                        snow = samples;
                    }
                }
            }
            return snow;
        }

        private boolean verify(float[] rain, double[] snow) {
            for (int column : new int[]{0, COUNT / 3, COUNT - 1}) {
                int x = minX + column % WIDTH;
                int z = minZ + column / WIDTH;
                int seed = (x * x * 3121 + x * 45_238_971) ^ (z * z * 418_711 + z * 13_761);
                RandomSource source = RandomSource.m_216335_(seed);
                int pos = column * SNOW_SAMPLES;
                boolean matches = rain != null ? equal(rain[column], source.m_188501_())
                        : equal(snow[pos], source.m_188500_())
                        && equal(snow[pos + 1], source.m_188583_())
                        && equal(snow[pos + 2], source.m_188500_())
                        && equal(snow[pos + 3], source.m_188583_());
                if (!matches) {
                    NativeKernels.rejectWeatherSamples();
                    return false;
                }
            }
            return true;
        }

        private static boolean equal(double a, double b) {
            return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b);
        }
    }

    private static final class Workspace {
        ByteBuffer buffer;
        Columns current;
        boolean rainChecked;
        boolean snowChecked;

        boolean ensureBuffer() {
            if (buffer == null) {
                buffer = NativeKernels.tryAllocateDirect(COUNT * SNOW_INPUTS * Double.BYTES);
            }
            return buffer != null;
        }
    }
}
