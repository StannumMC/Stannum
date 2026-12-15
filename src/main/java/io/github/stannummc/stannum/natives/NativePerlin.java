package io.github.stannummc.stannum.natives;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleImmutableList;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.world.level.levelgen.synth.ImprovedNoise;

import java.nio.ByteBuffer;

/**
 * Legacy single-point native Perlin wrapper. Default-disabled in ABI 7 (0.93x single-point JNI regression);
 * superseded by {@link NativeNoiseBatch} for AVX2 whole-slice/cell batch evaluation.
 */
@Deprecated
public final class NativePerlin {
    private static final int MIN_OCTAVES = 4;
    private static final int MAX_BATCH_OCTAVES = 12;
    private static final int MAX_OCTAVES = 32;
    private static final int PAIRS = 256;
    static final int OCTAVE_BYTES = 6 * Double.BYTES + PAIRS * Character.BYTES;
    private static final ThreadLocal<ByteBuffer> RESULTS = new ThreadLocal<>();

    public interface PermutationAccess {
        char[] stannum$permutationPairs();
    }

    private final ByteBuffer data;
    private final int count;
    private final int[] activeIndices;
    private final double[] valueFactors;

    private NativePerlin(ByteBuffer data, int count, int[] activeIndices, double[] valueFactors) {
        this.data = data;
        this.count = count;
        this.activeIndices = activeIndices;
        this.valueFactors = valueFactors;
    }

    public static NativePerlin create(ImprovedNoise[] noise, DoubleList amplitudes, double frequency, double valueFactor) {
        if (noise.length < MIN_OCTAVES || noise.length > MAX_OCTAVES
                || (amplitudes.getClass() != DoubleArrayList.class && amplitudes.getClass() != DoubleImmutableList.class)) {
            return null;
        }
        int active = 0;
        for (ImprovedNoise octave : noise) {
            if (octave != null) {
                if (pairs(octave) == null) {
                    return null;
                }
                active++;
            }
        }
        if (!eligible(active)) {
            return null;
        }
        var data = NativeKernels.tryAllocateDirect(active * OCTAVE_BYTES);
        if (data == null) {
            return null;
        }
        int[] indices = new int[active];
        double[] factors = new double[active];
        int next = 0;
        for (int i = 0; i < noise.length; i++) {
            ImprovedNoise octave = noise[i];
            if (octave != null) {
                indices[next] = i;
                factors[next++] = valueFactor;
                putOctave(data, octave, frequency, 0.0, 0.0, pairs(octave));
            }
            frequency *= 2.0;
            valueFactor /= 2.0;
        }
        return new NativePerlin(data, active, indices, factors);
    }

    public static NativePerlin createFromPlan(ImprovedNoise[] octaves, double[] amplitudes,
                                              double[] frequencies, double[] factors) {
        int count = octaves.length;
        if (!eligible(count)) {
            return null;
        }
        var data = NativeKernels.tryAllocateDirect(count * OCTAVE_BYTES);
        if (data == null) {
            return null;
        }
        for (int i = 0; i < count; i++) {
            var octave = octaves[i];
            char[] pairs = pairs(octave);
            if (pairs == null) {
                return null;
            }
            putOctave(data, octave, frequencies[i], amplitudes[i], factors[i], pairs);
        }
        return new NativePerlin(data, count, null, null);
    }

    private static boolean eligible(int count) {
        return count >= MIN_OCTAVES && count <= MAX_BATCH_OCTAVES && NativeKernels.available(NativeKernels.Kernel.PERLIN);
    }

    private static char[] pairs(ImprovedNoise octave) {
        return (Object) octave instanceof PermutationAccess access ? access.stannum$permutationPairs() : null;
    }

    private static void putOctave(ByteBuffer data, ImprovedNoise octave, double frequency,
                                  double amplitude, double valueFactor, char[] pairs) {
        data.putDouble(frequency).putDouble(octave.f_75321_).putDouble(octave.f_75322_).putDouble(octave.f_75323_)
                .putDouble(amplitude).putDouble(valueFactor);
        for (char pair : pairs) {
            data.putChar(pair);
        }
    }

    public double sample(DoubleList amplitudes, double x, double y, double z, double scale, double limit, boolean origin) {
        if (!NativeKernels.available(NativeKernels.Kernel.PERLIN)) {
            return Double.NaN;
        }
        var output = RESULTS.get();
        if (output == null) {
            output = NativeKernels.tryAllocateDirect(MAX_OCTAVES * Double.BYTES);
            if (output == null) {
                return Double.NaN;
            }
            RESULTS.set(output);
        }
        boolean weighted = activeIndices == null;
        if (!NativeKernels.perlin(data, output, count, x, y, z, scale, limit, origin, weighted)) {
            return Double.NaN;
        }
        if (weighted) {
            return output.getDouble(0);
        }
        double value = 0.0;
        for (int i = 0; i < count; i++) {
            // Amplitudes can be backed by an array owned by the caller.
            value += (amplitudes.getDouble(activeIndices[i]) * output.getDouble(i * Double.BYTES)) * valueFactors[i];
        }
        return value;
    }
}
