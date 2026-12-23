package io.github.stannummc.stannum.compat;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.DensityFunction;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

/**
 * Whole-chunk and section-level batch climate noise bridge for {@code noise_boost}'s
 * {@code FastWorldgen.populateBiomes} and {@code FastBiomeGen.populateBiomes}.
 *
 * <p>Pre-evaluates all 6 {@link Climate.Sampler} channels across the chunk's {@code 4 x (sections*4) x 4}
 * quart grid via {@link DensityFunction#m_207362_} (routing into ABI 8 {@code NormalNoiseHandle} AVX2+FMA
 * kernels in {@link BatchNoiseCompat}). Channels proven mathematically Y-independent via
 * {@link BatchNoiseCompat#isYIndependent} (e.g. Overworld {@code temperature}, {@code humidity},
 * {@code continentalness}, {@code erosion}, {@code weirdness}) collapse from {@code 4 * 96 * 4 = 1,536}
 * point evaluations down to a single {@code 4 x 4 = 16}-point AVX2 batch; 3D channels (e.g. {@code depth}
 * or modded 3D dimensions) run in a single {@link BatchNoiseCompat.Quart3DGridContextProvider} batch where
 * any Y-independent subtrees (like {@code OffsetSpline}) also collapse to 16 points.
 *
 * <p>Wraps the precomputed arrays in a pooled {@link Climate.Sampler} so {@code noise_boost}'s
 * unmodified loop, {@code FastBiomeGen.storeBiomes}, {@code Alex's Caves MultiNoiseBiomeSourceMixin},
 * {@code TerraBlender}, {@code Blender}, and any custom {@link BiomeResolver} all execute untouched with
 * O(1) bit-exact array lookups on in-chunk coordinates and transparent fallback on out-of-chunk lookups.
 */
public final class FastBiomeBatchCompat {
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.fastBiomeBatchNoise", "true"));

    private static final int MAX_STACK_DEPTH = 4;
    private static final int MAX_SECTIONS = 128;
    private static final String FAST_WORLDGEN_CLASS = "cn.star.noise_boost.noise.FastWorldgen";
    private static final String FAST_BIOME_GEN_CLASS = "cn.star.noise_boost.noise.FastBiomeGen";

    private static volatile boolean circuitTripped;
    private static volatile TargetHandles cachedHandles;

    private static final ThreadLocal<SamplerFrameStack> STACK = ThreadLocal.withInitial(SamplerFrameStack::new);

    private FastBiomeBatchCompat() {}

    /**
     * Entry hook for {@code FastWorldgen.populateBiomes(ChunkAccess, BiomeResolver, Climate$Sampler)}.
     *
     * @return {@code true} if the chunk biomes were populated using the precomputed batch sampler;
     *         {@code false} to execute unmodified {@code FastWorldgen.populateBiomes}.
     */
    public static boolean tryPopulateChunkBiomes(ChunkAccess chunk, BiomeResolver resolver, Climate.Sampler sampler) {
        if (!ENABLED || circuitTripped || chunk == null || resolver == null || sampler == null) {
            return false;
        }
        SamplerFrameStack stack = STACK.get();
        if (stack.isActiveWrapped(sampler) || stack.depth >= MAX_STACK_DEPTH) {
            return false;
        }
        TargetHandles handles = resolveHandles(chunk.getClass().getClassLoader());
        if (handles == null || handles.chunkResolver == null) {
            return false;
        }
        SamplerFrame frame = stack.acquire();
        try {
            Climate.Sampler wrapped = frame.prepareChunk(chunk, sampler);
            if (wrapped == null) {
                return false;
            }
            handles.chunkResolver.invokeExact(chunk, resolver, wrapped);
            return true;
        } catch (Throwable failure) {
            trip("FastBiomeBatchCompat.tryPopulateChunkBiomes", failure);
            return false;
        } finally {
            frame.clearRefs();
            stack.release();
        }
    }

    /**
     * Entry hook for {@code FastWorldgen.populateBiomes(ChunkAccess, Climate$ParameterList, Climate$Sampler)}.
     */
    public static boolean tryPopulateChunkBiomesWithParams(
            ChunkAccess chunk,
            Climate.ParameterList<Holder<Biome>> parameters,
            Climate.Sampler sampler) {
        if (!ENABLED || circuitTripped || chunk == null || parameters == null || sampler == null) {
            return false;
        }
        SamplerFrameStack stack = STACK.get();
        if (stack.isActiveWrapped(sampler) || stack.depth >= MAX_STACK_DEPTH) {
            return false;
        }
        TargetHandles handles = resolveHandles(chunk.getClass().getClassLoader());
        if (handles == null || handles.chunkParams == null) {
            return false;
        }
        SamplerFrame frame = stack.acquire();
        try {
            Climate.Sampler wrapped = frame.prepareChunk(chunk, sampler);
            if (wrapped == null) {
                return false;
            }
            handles.chunkParams.invokeExact(chunk, parameters, wrapped);
            return true;
        } catch (Throwable failure) {
            trip("FastBiomeBatchCompat.tryPopulateChunkBiomesWithParams", failure);
            return false;
        } finally {
            frame.clearRefs();
            stack.release();
        }
    }

    /**
     * Entry hook for direct callers of
     * {@code FastBiomeGen.populateBiomes(LevelChunkSection, BiomeResolver, Climate$Sampler, int, int, int, Holder[], byte[])}.
     * When called from {@code FastWorldgen.populateBiomes}, {@code sampler} is already wrapped and this
     * returns {@code false} in O(1) so zero duplicate batch work is performed.
     */
    public static boolean tryPopulateSectionBiomes(
            LevelChunkSection section,
            BiomeResolver resolver,
            Climate.Sampler sampler,
            int minQuartX,
            int minQuartY,
            int minQuartZ,
            Holder<Biome>[] palette,
            byte[] indices) {
        if (!ENABLED || circuitTripped || section == null || resolver == null || sampler == null
                || palette == null || indices == null) {
            return false;
        }
        SamplerFrameStack stack = STACK.get();
        if (stack.isActiveWrapped(sampler) || stack.depth >= MAX_STACK_DEPTH) {
            return false;
        }
        TargetHandles handles = resolveHandles(section.getClass().getClassLoader());
        if (handles == null || handles.sectionResolver == null) {
            return false;
        }
        SamplerFrame frame = stack.acquire();
        try {
            Climate.Sampler wrapped = frame.prepareGrid(minQuartX, minQuartY, minQuartZ, 4, sampler);
            if (wrapped == null) {
                return false;
            }
            handles.sectionResolver.invokeExact(
                    section, resolver, wrapped, minQuartX, minQuartY, minQuartZ, palette, indices);
            return true;
        } catch (Throwable failure) {
            trip("FastBiomeBatchCompat.tryPopulateSectionBiomes", failure);
            return false;
        } finally {
            frame.clearRefs();
            stack.release();
        }
    }

    /**
     * Precomputes a standalone batch-backed {@link Climate.Sampler} for a quart grid
     * {@code [minQuartX..minQuartX+3] x [minQuartY..minQuartY+ny-1] x [minQuartZ..minQuartZ+3]}.
     * Exposed for offline parity verification and callers that need a detached sampler.
     */
    public static Climate.Sampler buildPrecomputedSampler(
            Climate.Sampler sampler, int minQuartX, int minQuartY, int minQuartZ, int ny) {
        if (!ENABLED || circuitTripped || sampler == null || ny <= 0 || ny > (MAX_SECTIONS << 2)) {
            return null;
        }
        SamplerFrame detached = new SamplerFrame();
        return detached.prepareGrid(minQuartX, minQuartY, minQuartZ, ny, sampler);
    }

    private static TargetHandles resolveHandles(ClassLoader preferredLoader) {
        TargetHandles existing = cachedHandles;
        if (existing != null) {
            return existing;
        }
        try {
            ClassLoader cl = preferredLoader != null ? preferredLoader : FastBiomeBatchCompat.class.getClassLoader();
            Class<?> fastWorldgen = loadOptionalClass(FAST_WORLDGEN_CLASS, cl);
            Class<?> fastBiomeGen = loadOptionalClass(FAST_BIOME_GEN_CLASS, cl);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle chunkResolver = fastWorldgen == null ? null : findStaticHandle(
                    lookup, fastWorldgen, "populateBiomes",
                    MethodType.methodType(void.class, ChunkAccess.class, BiomeResolver.class, Climate.Sampler.class));
            MethodHandle chunkParams = fastWorldgen == null ? null : findStaticHandle(
                    lookup, fastWorldgen, "populateBiomes",
                    MethodType.methodType(void.class, ChunkAccess.class, Climate.ParameterList.class, Climate.Sampler.class));
            MethodHandle sectionResolver = fastBiomeGen == null ? null : findStaticHandle(
                    lookup, fastBiomeGen, "populateBiomes",
                    MethodType.methodType(void.class, LevelChunkSection.class, BiomeResolver.class,
                            Climate.Sampler.class, int.class, int.class, int.class, Holder[].class, byte[].class));
            TargetHandles created = new TargetHandles(chunkResolver, chunkParams, sectionResolver);
            cachedHandles = created;
            return created;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Class<?> loadOptionalClass(String name, ClassLoader primary) {
        try {
            return Class.forName(name, false, primary);
        } catch (Throwable ignored) {
            try {
                return Class.forName(name, false, FastBiomeBatchCompat.class.getClassLoader());
            } catch (Throwable ignoredAgain) {
                return null;
            }
        }
    }

    private static MethodHandle findStaticHandle(MethodHandles.Lookup lookup, Class<?> owner,
                                                 String name, MethodType type) {
        try {
            return lookup.findStatic(owner, name, type);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void trip(String site, Throwable failure) {
        if (!circuitTripped) {
            circuitTripped = true;
            OptimizationWarnings.fallback("fastBiomeBatchNoise", site, failure);
        }
    }

    public static void clearCaches() {
        cachedHandles = null;
    }

    private static final class TargetHandles {
        final MethodHandle chunkResolver;
        final MethodHandle chunkParams;
        final MethodHandle sectionResolver;

        TargetHandles(MethodHandle chunkResolver, MethodHandle chunkParams, MethodHandle sectionResolver) {
            this.chunkResolver = chunkResolver;
            this.chunkParams = chunkParams;
            this.sectionResolver = sectionResolver;
        }
    }

    private static final class SamplerFrameStack {
        final SamplerFrame[] frames = new SamplerFrame[MAX_STACK_DEPTH];
        int depth;

        boolean isActiveWrapped(Climate.Sampler sampler) {
            for (int i = depth - 1; i >= 0; i--) {
                SamplerFrame f = frames[i];
                if (f != null && f.activeWrapped == sampler) {
                    return true;
                }
            }
            return false;
        }

        SamplerFrame acquire() {
            int idx = depth++;
            SamplerFrame frame = frames[idx];
            if (frame == null) {
                frame = new SamplerFrame();
                frames[idx] = frame;
            }
            return frame;
        }

        void release() {
            if (depth > 0) {
                depth--;
            }
        }
    }

    private static final class SamplerFrame {
        private final LookupDensityFunction[] lookups = new LookupDensityFunction[] {
                new LookupDensityFunction(),
                new LookupDensityFunction(),
                new LookupDensityFunction(),
                new LookupDensityFunction(),
                new LookupDensityFunction(),
                new LookupDensityFunction()
        };
        private final double[][] buf2D = new double[6][16];
        private final double[][] buf3D = new double[6][];
        private final double[] addScratch2D = new double[16];
        private final DensityFunction[] addArgs = new DensityFunction[2];
        private final BatchNoiseCompat.FlatGridContextProvider flatGrid = new BatchNoiseCompat.FlatGridContextProvider();
        private final BatchNoiseCompat.Quart3DGridContextProvider grid3D = new BatchNoiseCompat.Quart3DGridContextProvider();

        Climate.Sampler activeWrapped;

        Climate.Sampler prepareChunk(ChunkAccess chunk, Climate.Sampler sampler) {
            ChunkPos pos = chunk.m_7697_();
            LevelHeightAccessor height = chunk.m_183618_();
            if (pos == null || height == null) {
                return null;
            }
            int sectionCount = height.m_141928_() >> 4;
            if (sectionCount <= 0 || sectionCount > MAX_SECTIONS) {
                return null;
            }
            int minQuartX = pos.f_45578_ * 4;
            int minQuartY = height.m_141937_() >> 2;
            int minQuartZ = pos.f_45579_ * 4;
            return prepareGrid(minQuartX, minQuartY, minQuartZ, sectionCount << 2, sampler);
        }

        Climate.Sampler prepareGrid(int minQuartX, int minQuartY, int minQuartZ, int ny, Climate.Sampler sampler) {
            if (ny <= 0) {
                return null;
            }
            int minBlockX = QuartPos.m_175402_(minQuartX);
            int minBlockY = QuartPos.m_175402_(minQuartY);
            int minBlockZ = QuartPos.m_175402_(minQuartZ);
            int total3D = ny << 4;

            flatGrid.reset(minBlockX, minBlockZ, 4, 4);
            grid3D.reset(minBlockX, minBlockY, minBlockZ, 4, 4, ny, 4);

            DensityFunction c0 = prepareChannel(0, sampler.f_207845_(), minBlockX, minBlockY, minBlockZ, ny, total3D);
            DensityFunction c1 = prepareChannel(1, sampler.f_207846_(), minBlockX, minBlockY, minBlockZ, ny, total3D);
            DensityFunction c2 = prepareChannel(2, sampler.f_207847_(), minBlockX, minBlockY, minBlockZ, ny, total3D);
            DensityFunction c3 = prepareChannel(3, sampler.f_207848_(), minBlockX, minBlockY, minBlockZ, ny, total3D);
            DensityFunction c4 = prepareChannel(4, sampler.f_207849_(), minBlockX, minBlockY, minBlockZ, ny, total3D);
            DensityFunction c5 = prepareChannel(5, sampler.f_207850_(), minBlockX, minBlockY, minBlockZ, ny, total3D);
            if (c0 == null || c1 == null || c2 == null || c3 == null || c4 == null || c5 == null) {
                return null;
            }
            if (c0 != lookups[0] && c1 != lookups[1] && c2 != lookups[2]
                    && c3 != lookups[3] && c4 != lookups[4] && c5 != lookups[5]) {
                return null;
            }
            Climate.Sampler wrapped = new Climate.Sampler(c0, c1, c2, c3, c4, c5, sampler.f_207851_());
            this.activeWrapped = wrapped;
            return wrapped;
        }

        private DensityFunction prepareChannel(int ch, DensityFunction fn,
                                               int minBlockX, int minBlockY, int minBlockZ,
                                               int ny, int total3D) {
            if (fn == null) {
                return null;
            }
            if (BatchNoiseCompat.isConstantFunction(fn)) {
                return fn;
            }
            LookupDensityFunction lookup = lookups[ch];
            if (BatchNoiseCompat.isYIndependent(fn)) {
                double[] out16 = buf2D[ch];
                fn.m_207362_(out16, flatGrid);
                lookup.bind2D(fn, out16, minBlockX, minBlockZ);
                return lookup;
            }
            double[] out3D = buf3D[ch];
            if (out3D == null || out3D.length != total3D) {
                out3D = new double[total3D];
                buf3D[ch] = out3D;
            }
            int add2DKind = ny > 1 ? BatchNoiseCompat.tryDecomposeAddWith2DOperand(fn, addArgs) : 0;
            if (add2DKind == 2) {
                // fn = arg1(3D) + arg2(2D): evaluate arg2 only 16 times, preserve exact IEEE-754 arg1 + arg2 order!
                addArgs[0].m_207362_(out3D, grid3D);
                addArgs[1].m_207362_(addScratch2D, flatGrid);
                addArgs[0] = null;
                addArgs[1] = null;
                for (int base = 0; base < total3D; base += 16) {
                    for (int xz = 0; xz < 16; xz++) {
                        out3D[base + xz] = out3D[base + xz] + addScratch2D[xz];
                    }
                }
            } else if (add2DKind == 1) {
                // fn = arg1(2D) + arg2(3D): evaluate arg1 only 16 times, preserve exact IEEE-754 arg1 + arg2 order!
                addArgs[0].m_207362_(addScratch2D, flatGrid);
                addArgs[1].m_207362_(out3D, grid3D);
                addArgs[0] = null;
                addArgs[1] = null;
                for (int base = 0; base < total3D; base += 16) {
                    for (int xz = 0; xz < 16; xz++) {
                        out3D[base + xz] = addScratch2D[xz] + out3D[base + xz];
                    }
                }
            } else {
                fn.m_207362_(out3D, grid3D);
            }
            lookup.bind3D(fn, out3D, minBlockX, minBlockY, minBlockZ, ny);
            return lookup;
        }

        void clearRefs() {
            this.activeWrapped = null;
            this.addArgs[0] = null;
            this.addArgs[1] = null;
            for (int i = 0; i < lookups.length; i++) {
                lookups[i].clearFallback();
            }
        }
    }

    private static final class LookupDensityFunction implements DensityFunction {
        private DensityFunction fallback;
        private double[] values;
        private int minBlockX;
        private int maxBlockX;
        private int minBlockY;
        private int maxBlockY;
        private int minBlockZ;
        private int maxBlockZ;
        private boolean is2D;

        void bind2D(DensityFunction fallback, double[] values16, int minBlockX, int minBlockZ) {
            this.fallback = fallback;
            this.values = values16;
            this.minBlockX = minBlockX;
            this.maxBlockX = minBlockX + 12;
            this.minBlockY = 0;
            this.maxBlockY = 0;
            this.minBlockZ = minBlockZ;
            this.maxBlockZ = minBlockZ + 12;
            this.is2D = true;
        }

        void bind3D(DensityFunction fallback, double[] values3D,
                    int minBlockX, int minBlockY, int minBlockZ, int ny) {
            this.fallback = fallback;
            this.values = values3D;
            this.minBlockX = minBlockX;
            this.maxBlockX = minBlockX + 12;
            this.minBlockY = minBlockY;
            this.maxBlockY = minBlockY + ((ny - 1) << 2);
            this.minBlockZ = minBlockZ;
            this.maxBlockZ = minBlockZ + 12;
            this.is2D = false;
        }

        void clearFallback() {
            this.fallback = null;
            this.values = null;
        }

        @Override
        public double m_207386_(FunctionContext ctx) {
            int bx = ctx.m_207115_();
            int bz = ctx.m_207113_();
            if (bx >= minBlockX && bx <= maxBlockX && bz >= minBlockZ && bz <= maxBlockZ) {
                int dx = bx - minBlockX;
                int dz = bz - minBlockZ;
                if (((dx | dz) & 3) == 0) {
                    if (is2D) {
                        return values[dx | (dz >> 2)];
                    }
                    int by = ctx.m_207114_();
                    if (by >= minBlockY && by <= maxBlockY) {
                        int dy = by - minBlockY;
                        if ((dy & 3) == 0) {
                            return values[(dy << 2) | dx | (dz >> 2)];
                        }
                    }
                }
            }
            return fallback.m_207386_(ctx);
        }

        @Override
        public void m_207362_(double[] array, ContextProvider provider) {
            provider.m_207207_(array, this);
        }

        @Override
        public DensityFunction m_207456_(Visitor visitor) {
            return fallback.m_207456_(visitor);
        }

        @Override
        public double m_207402_() {
            return fallback.m_207402_();
        }

        @Override
        public double m_207401_() {
            return fallback.m_207401_();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> m_214023_() {
            return fallback.m_214023_();
        }
    }
}
