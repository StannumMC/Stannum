package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.compat.embeddium.EmbeddiumQuadSortScratch;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import it.unimi.dsi.fastutil.ints.IntArrays;
import it.unimi.dsi.fastutil.ints.IntComparator;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import com.mojang.blaze3d.vertex.VertexSorting;
import me.jellysquid.mods.sodium.client.render.chunk.compile.ChunkBufferSorter;
import me.jellysquid.mods.sodium.client.util.NativeBuffer;
import me.jellysquid.mods.sodium.client.util.sorting.MergeSort;
import net.minecraftforge.fml.loading.FMLPaths;
import org.embeddedt.embeddium.render.chunk.sorting.TranslucentQuadAnalyzer.Level;
import org.embeddedt.embeddium.render.chunk.sorting.TranslucentQuadAnalyzer.SortState;
import org.joml.Vector3f;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import static org.objectweb.asm.Opcodes.ARRAYLENGTH;

public final class EmbeddiumQuadSortScratchSmokeTest {
    public static void main(String[] args) throws Exception {
        ClassLoader loader = EmbeddiumQuadSortScratchSmokeTest.class.getClassLoader();
        var probe = BytecodeProbe.fromClassLoader(loader);
        require(EmbeddiumQuadSortPatcher.matchesImmediate(probe), "Actual Embeddium MergeSort");
        require(EmbeddiumQuadSortPatcher.matchesChunks(probe), "Actual Embeddium terrain and fastutil sorts");
        require(EmbeddiumQuadSortPatcher.matchesVanilla(probe), "Actual vanilla vertex distance comparator");
        require(!EmbeddiumQuadSortPatcher.matchesImmediate(new BytecodeProbe(n -> null)), "Absent sorter");
        require(!EmbeddiumQuadSortPatcher.matchesChunks(new BytecodeProbe(n -> null)), "Absent terrain sorter");
        checkChangedBytecode(loader);

        Class<?> immediate = applyAndLoad(EmbeddiumQuadSortPatcher.IMMEDIATE);
        Method sort = immediate.getMethod("mergeSort", float[].class);
        Method terrain = applyAndLoad(EmbeddiumQuadSortPatcher.CHUNKS)
                .getMethod("sort", NativeBuffer.class, SortState.class, float.class, float.class, float.class);
        compareImmediate(sort, 31);
        compareTerrain(terrain);
        compareVanilla(applyAndLoad(EmbeddiumQuadSortPatcher.VANILLA));
        checkLeaseRelease(immediate);
        checkComparator();

        var threads = Executors.newFixedThreadPool(3);
        try {
            var all = IntStream.range(0, 3).mapToObj(i -> threads.submit(() -> {
                compareImmediate(sort, i);
                return null;
            })).toList();
            for (var work : all) work.get(10, TimeUnit.SECONDS);
        } finally {
            threads.shutdownNow();
        }
        System.out.println("PASS stock immediate and terrain sorts, stable output, nested/throwing calls and bounded scratch");
    }

    private static void checkChangedBytecode(ClassLoader loader) {
        var probe = BytecodeProbe.fromClassLoader(loader);
        var immediate = probe.findClass(EmbeddiumQuadSortPatcher.IMMEDIATE);
        var recursive = immediate.methods.stream().filter(m -> m.desc.equals("([I[FII[I)V")).findFirst().orElseThrow();
        recursive.instructions.add(new InsnNode(ARRAYLENGTH));
        require(!EmbeddiumQuadSortPatcher.patch(immediate, probe), "Reject an auxiliary sorter with different bounds");
        var chunks = probe.findClass(EmbeddiumQuadSortPatcher.CHUNKS);
        for (var m : chunks.methods) for (var n : m.instructions) {
            if (n instanceof MethodInsnNode call && call.name.equals("mergeSort")) call.name = "unsupported";
        }
        require(!EmbeddiumQuadSortPatcher.patch(chunks, probe), "Reject a different terrain sort call");
    }

    private static Class<?> applyAndLoad(String name) throws IOException {
        ClassLoader parent = EmbeddiumQuadSortScratchSmokeTest.class.getClassLoader();
        ClassNode node = new ClassNode();
        try (var bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")) {
            require(bytes != null, "Upstream class bytes present");
            new ClassReader(bytes).accept(node, 0);
        }
        var probe = BytecodeProbe.fromClassLoader(parent);
        require(EmbeddiumQuadSortPatcher.patch(node, probe), "Patch " + name);
        require(!EmbeddiumQuadSortPatcher.patch(node, probe), "Reject a second rewrite");
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        byte[] bytes = writer.toByteArray();
        return new ClassLoader(parent) {
            Class<?> loadPatched() { return defineClass(name, bytes, 0, bytes.length); }
        }.loadPatched();
    }

    private static void compareImmediate(Method patched, int seed) throws Exception {
        var random = new Random(seed);
        for (int size : new int[]{0, 1, 15, 16, 17, 27, 32, 1023, 63, 16_384, 137, 16_385, 31}) {
            float[] keys = new float[size];
            for (int i = 0; i < size; i++) keys[i] = switch (random.nextInt(17)) {
                case 0 -> Float.NaN;
                case 1 -> Float.NEGATIVE_INFINITY;
                case 2 -> Float.POSITIVE_INFINITY;
                case 3 -> -0.0f;
                default -> random.nextInt(8);
            };
            int[] original = MergeSort.mergeSort(keys);
            int[] result = (int[]) patched.invoke(null, keys);
            int[] again = (int[]) patched.invoke(null, keys);
            require(Arrays.equals(original, result) && Arrays.equals(original, again), "Immediate sort order for " + size);
            require(result != again, "Returned indices must be independent");
            for (int i = 0; i < size; i++) if (Float.isNaN(keys[i])) keys[i] = +0.0f;
            require(Arrays.equals(MergeSort.mergeSort(keys), (int[]) patched.invoke(null, keys)),
                    "Numeric sort order including signed zero and equal distances");
        }
    }

    private static void compareVanilla(Class<?> patched) throws Exception {
        Vector3f[] keys = new Vector3f[1024];
        Arrays.setAll(keys, i -> new Vector3f(0, 0, switch (i % 11) {
            case 0 -> -0.0f;
            case 1 -> +0.0f;
            case 2 -> Float.NaN;
            case 3 -> Float.POSITIVE_INFINITY;
            default -> i % 8;
        }));
        var sorter = patched.getDeclaredMethod("m_277155_", VertexSorting.DistanceFunction.class, Vector3f[].class);
        sorter.setAccessible(true);
        int[] visits = {0};
        VertexSorting.DistanceFunction key = value -> {
            require(value == keys[visits[0]++], "Preserve custom distance callback order");
            return value.z();
        };
        int[] actual = (int[]) sorter.invoke(null, key, keys);
        int[] expected = VertexSorting.m_277161_(Vector3f::z).m_277065_(keys);
        require(visits[0] == keys.length && Arrays.equals(expected, actual), "Vanilla vertex sort parity");
    }

    private static void compareTerrain(Method patched) throws Exception {
        var game = Files.createTempDirectory("stannum-quad-sort-");
        game.toFile().deleteOnExit();
        FMLPaths.loadAbsolutePaths(game);
        FMLPaths.MODSDIR.get().toFile().deleteOnExit();
        FMLPaths.CONFIGDIR.get().toFile().deleteOnExit();
        FMLPaths.CONFIGDIR.get().resolve("embeddium-options.json").toFile().deleteOnExit();
        for (int size : new int[]{15, 16, 243, 34, 1024}) {
            var centers = new float[size * 3];
            var normalSigns = new BitSet(size);
            for (int i = 0; i < size; i++) {
                centers[i * 3] = i % 7;
                centers[i * 3 + 1] = i % 4;
                centers[i * 3 + 2] = i % 7;
                if ((i & 1) == 0) normalSigns.set(i);
            }
            for (Level level : Level.values()) {
                var state = new SortState(level, centers, normalSigns, new Vector3f(0.0f, 1.0f, 0.0f));
                int length = ChunkBufferSorter.getIndexBufferSize(size);
                var original = new NativeBuffer(length);
                var optimized = new NativeBuffer(length);
                try {
                    if (level == Level.NONE) {
                        require(patched.invoke(null, optimized, state, 1.5f, 14.0f, -3.0f) == optimized, "Empty terrain keeps caller buffer");
                        continue;
                    }
                    ChunkBufferSorter.sort(original, state, 1.5f, 14.0f, -3.0f);
                    require(patched.invoke(null, optimized, state, 1.5f, 14.0f, -3.0f) == optimized, "Native buffer ownership");
                    require(original.getDirectBuffer().equals(optimized.getDirectBuffer()), "Exact terrain index bytes for " + level);
                } finally {
                    original.free();
                    optimized.free();
                }
            }
        }
    }

    private static void checkLeaseRelease(Class<?> immediate) throws Exception {
        var test = IntStream.range(0, 32).toArray();
        Method sort = immediate.getDeclaredMethod("mergeSort", int[].class, float[].class);
        sort.setAccessible(true);
        try {
            sort.invoke(null, test, new float[1]);
            throw new AssertionError("Expected invalid key array failure");
        } catch (InvocationTargetException e) {
            require(e.getCause() instanceof IndexOutOfBoundsException, "Original failure");
        }
        int[] scratch = EmbeddiumQuadSortScratch.borrow(test);
        require(scratch != null, "Immediate failure releases scratch");
        require(EmbeddiumQuadSortScratch.borrow(test) == null, "Nested borrow uses original allocation");
        EmbeddiumQuadSortScratch.release(scratch);
        require(EmbeddiumQuadSortScratch.borrow(new int[16_385]) == null, "Large buffers are not retained");
        require(EmbeddiumQuadSortScratch.borrow(new int[15]) == null, "Insertion sort needs no scratch");
        int[] reuse = EmbeddiumQuadSortScratch.borrow(new int[16]);
        require(reuse == scratch, "A larger workspace can be reused for a smaller sort");
        EmbeddiumQuadSortScratch.release(reuse);
    }

    private static void checkComparator() {
        int[] a = IntStream.range(0, 110).toArray();
        int[] b = a.clone();
        IntComparator ordered = (first, second) -> Integer.compare(first % 7, second % 7);
        var originalCalls = new ArrayList<Long>();
        var newCalls = new ArrayList<Long>();
        IntArrays.mergeSort(a, (first, second) -> {
            originalCalls.add(((long) first << 32) | (second & 0xffffffffL));
            return ordered.compare(first, second);
        });
        boolean[] entered = {false};
        EmbeddiumQuadSortScratch.mergeIndices(b, (first, second) -> {
            if (!entered[0]) {
                entered[0] = true;
                int[] inner = IntStream.range(0, 71).map(i -> 70 - i).toArray();
                EmbeddiumQuadSortScratch.mergeIndices(inner, Integer::compare);
                require(inner[0] == 0 && inner[70] == 70, "Nested sort order");
            }
            newCalls.add(((long) first << 32) | (second & 0xffffffffL));
            return ordered.compare(first, second);
        });
        require(entered[0] && originalCalls.equals(newCalls) && Arrays.equals(a, b), "Unchanged comparator calls and tie order");
        var problem = new IllegalStateException("comparator");
        try {
            EmbeddiumQuadSortScratch.mergeIndices(b, (first, second) -> { throw problem; });
            throw new AssertionError("Expected comparator failure");
        } catch (IllegalStateException e) {
            require(e == problem, "Same comparator exception");
        }
        int[] next = EmbeddiumQuadSortScratch.borrow(b);
        require(next != null, "Comparator failure releases scratch");
        EmbeddiumQuadSortScratch.release(next);
    }

    private static void require(boolean condition, String context) {
        if (!condition) throw new AssertionError(context);
    }
}
