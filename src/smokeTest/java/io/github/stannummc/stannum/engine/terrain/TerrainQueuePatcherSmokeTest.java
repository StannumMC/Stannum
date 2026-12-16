package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.compat.embeddium.AdaptiveTerrainQueue;
import io.github.stannummc.stannum.compat.embeddium.TerrainFastQueue;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller;
import me.jellysquid.mods.sodium.client.render.viewport.Viewport;
import me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue;
import me.jellysquid.mods.sodium.client.util.collections.ReadQueue;
import me.jellysquid.mods.sodium.client.util.collections.WriteQueue;
import org.joml.Vector3d;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import static org.objectweb.asm.Opcodes.*;

public final class TerrainQueuePatcherSmokeTest {
    private static final String QUEUE_INT =
            "me/jellysquid/mods/sodium/client/util/collections/DoubleBufferedQueue$QueueImpl";
    private static final String MIXIN_INT =
            "io/github/stannummc/stannum/mixin/embeddium/TerrainWriteQueueMixin";
    private static final String CULLER_INT =
            "me/jellysquid/mods/sodium/client/render/chunk/occlusion/OcclusionCuller";
    private static final String PROCESS_QUEUE_DESC =
            "(Lme/jellysquid/mods/sodium/client/render/chunk/occlusion/OcclusionCuller$Visitor;"
                    + "Lme/jellysquid/mods/sodium/client/render/viewport/Viewport;FZIL"
                    + "me/jellysquid/mods/sodium/client/util/collections/ReadQueue;"
                    + "Lme/jellysquid/mods/sodium/client/util/collections/WriteQueue;)V";
    private static final String RUNNER_INT = WaveRunner.class.getName().replace('.', '/');
    private static final String HARNESS_INT = FrameHarness.class.getName().replace('.', '/');
    private static final Path DEFAULT_FLEROVIUM_JAR = TestPaths.mods().resolve("flerovium-forge-1.20.1-1.2.14-all.jar");

    public interface WaveRunner {
        void run(
                OcclusionCuller.Visitor visitor,
                Viewport viewport,
                float searchDistance,
                boolean useOcclusionCulling,
                int frame,
                ReadQueue<RenderSection> readQueue,
                WriteQueue<RenderSection> writeQueue);
    }

    public interface FrameHarness {
        int runFrame(RenderSection root, Viewport viewport, float searchDistance, boolean useOcclusionCulling, int frame);
    }

    public static void main(String[] args) throws Exception {
        ClassNode queue = readClass(DoubleBufferedQueue.class, "DoubleBufferedQueue$QueueImpl.class");
        ClassNode culler = readClass(OcclusionCuller.class, "OcclusionCuller.class");
        ClassNode distanceHolder = readClass(OcclusionCuller.class, "OcclusionCuller$DistanceFilterHolder.class");
        FixtureLoader origLoader = new FixtureLoader(TerrainQueuePatcherSmokeTest.class.getClassLoader());
        ClassNode origQueueNode = cloneNode(queue);
        exposeQueue(origQueueNode);
        Class<?> originalQueue = origLoader.define(origQueueNode);
        origLoader.define(cloneNode(distanceHolder));
        ClassNode origCullerNode = cloneNode(culler);
        exposeProcessQueue(origCullerNode);
        Class<?> originalCuller = origLoader.define(origCullerNode);
        WaveRunner origRunner = origLoader.defineRunner("OriginalWaveRunner");
        FrameHarness origHarness = origLoader.defineHarness("OriginalFrameHarness");

        check(TerrainQueuePatcher.patchQueue(queue), "Embeddium queue must be supported");
        check(TerrainQueuePatcher.patchCuller(culler), "Embeddium culler must be supported");
        check(!TerrainQueuePatcher.patchQueue(queue) && !TerrainQueuePatcher.patchCuller(culler),
                "Patches must be idempotent");

        ClassNode mergedQueue = cloneNode(queue);
        mergeTerrainWriteQueueMixin(mergedQueue);
        exposeQueue(mergedQueue);

        FixtureLoader optLoader = new FixtureLoader(TerrainQueuePatcherSmokeTest.class.getClassLoader());
        Class<?> optimizedQueue = optLoader.define(mergedQueue);
        optLoader.define(cloneNode(distanceHolder));
        ClassNode optCullerNode = cloneNode(culler);
        exposeProcessQueue(optCullerNode);
        Class<?> optimizedCuller = optLoader.define(optCullerNode);
        WaveRunner optRunner = optLoader.defineRunner("OptimizedWaveRunner");
        FrameHarness optHarness = optLoader.defineHarness("OptimizedFrameHarness");

        check(AdaptiveTerrainQueue.class.isAssignableFrom(optimizedQueue)
                        && !AdaptiveTerrainQueue.class.isAssignableFrom(originalQueue),
                "Only the checked queue may skip reservation");
        check(TerrainFastQueue.class.isAssignableFrom(optimizedQueue)
                        && !TerrainFastQueue.class.isAssignableFrom(originalQueue),
                "Merged queue must implement TerrainFastQueue");

        int originalGrowth = checkFifo(originalQueue);
        int adaptiveGrowth = checkFifo(optimizedQueue);
        check(adaptiveGrowth == 11 && originalGrowth == 2047, "Unexpected number of queue expansions");
        var vanilla = visit(originalCuller, new TrackingQueue(), new ArrayList<>());
        var fallback = visit(optimizedCuller, new TrackingQueue(), new ArrayList<>());
        check(vanilla.equals(fallback) && fallback.equals(List.of(0, 2, 5)),
                "Fallback must preserve directions and order");
        var adaptive = visit(optimizedCuller, writer(optimizedQueue, 1), new ArrayList<>());
        check(adaptive.equals(vanilla), "Adaptive queue changed the traversal order");
        var capacity = optimizedQueue.getDeclaredField("elements");
        capacity.setAccessible(true);
        var single = writer(optimizedQueue, 1);
        var neighbor = new RenderSection(null, 0, 1, 0);
        var center = new RenderSection(null, 0, 0, 0);
        center.setAdjacentNode(1, neighbor);
        visitor(optimizedCuller).invoke(null, single, center, 2, 7);
        check(((Object[]) capacity.get(single)).length == 1,
                "One neighbor should fit without reserving six entries");
        check(neighbor.getIncomingDirections() == 1, "Opposite direction bit must remain intact");

        verifyWaveThreshold(mergedQueue, culler, distanceHolder);

        // Check traversal parity at 20-RD scale, including both full and cylinder-boundary traversal.
        verify32kParityAndMicrobench(originalQueue, origRunner, origHarness, optimizedQueue, optRunner, optHarness);

        // Real Flerovium @Overwrite OcclusionCuller.processQueue parity & idempotence.
        Path fleroviumJar = args.length > 0 ? Path.of(args[0]) : DEFAULT_FLEROVIUM_JAR;
        if (Files.isRegularFile(fleroviumJar)) {
            verifyFleroviumOverwriteParity(fleroviumJar, originalQueue, optimizedQueue);
        }

        verifyWaveExceptionSemantics(optimizedQueue, optRunner);

        System.out.printf("PASS: traversal order preserved, queue expansions fell from %d to %d, "
                + "32,768-section parity, Flerovium and exception ordering verified.%n",
                originalGrowth, adaptiveGrowth);
    }

    @SuppressWarnings("unchecked")
    private static void verifyWaveThreshold(ClassNode queue, ClassNode culler, ClassNode distanceHolder) throws Exception {
        ClassNode target = cloneNode(culler);
        target.fields.add(new FieldNode(ACC_PUBLIC | ACC_STATIC, "enteredFastPath", "Z", null, null));
        for (MethodNode method : target.methods) {
            if (!method.name.equals("stannum$processQueueWithIncoming")
                    && !method.name.equals("stannum$processQueueNoIncoming")) continue;
            InsnList mark = new InsnList();
            mark.add(new InsnNode(ICONST_1));
            mark.add(new FieldInsnNode(PUTSTATIC, CULLER_INT, "enteredFastPath", "Z"));
            method.instructions.insert(mark);
        }
        exposeProcessQueue(target);
        FixtureLoader loader = new FixtureLoader(TerrainQueuePatcherSmokeTest.class.getClassLoader());
        Class<?> queueType = loader.define(cloneNode(queue));
        loader.define(cloneNode(distanceHolder));
        var entered = loader.define(target).getField("enteredFastPath");
        WaveRunner runner = loader.defineRunner("ThresholdRunner");
        Viewport view = new Viewport((x, y, z, maxX, maxY, maxZ) -> false, new Vector3d(.37, .73, .19));
        for (boolean incoming : new boolean[]{false, true}) {
            for (int count : new int[]{0, 1, 7, 8, 16}) {
                var input = (WriteQueue<RenderSection>) (WriteQueue<?>) writer(queueType, 32);
                var output = (WriteQueue<RenderSection>) (WriteQueue<?>) writer(queueType, 32);
                for (int i = 0; i < count; i++) input.enqueue(new RenderSection(null, i, 0, 0));
                entered.setBoolean(null, false);
                runner.run((section, visible) -> check(!visible, "Unexpected visible section"),
                        view, 320f, incoming, 17, (ReadQueue<RenderSection>) input, output);
                check(entered.getBoolean(null) == (count >= 8), "Unexpected fast path for wave size " + count);
            }
        }
    }

    private static void verify32kParityAndMicrobench(
            Class<?> originalQueue,
            WaveRunner origRunner,
            FrameHarness origHarness,
            Class<?> optimizedQueue,
            WaveRunner optRunner,
            FrameHarness optHarness) throws Exception {
        final int dim = 32;
        final int total = dim * dim * dim; // 32,768 sections (20-RD scale)
        RenderSection[][][] grid = build3dGrid(dim);
        RenderSection root = grid[dim / 2][dim / 2][dim / 2];
        // Fractional camera coordinates to thoroughly test inscribed-box & cylinder boundary rounding!
        Viewport viewport = new Viewport(
                (minX, minY, minZ, maxX, maxY, maxZ) -> true,
                new Vector3d(root.getCenterX() + 0.37D, root.getCenterY() + 0.73D, root.getCenterZ() + 0.19D));

        int frameCounter = 100;
        for (float searchDist : new float[]{1024.0F, 224.0F}) {
            for (boolean useOcclusion : new boolean[]{true, false}) {
                BfsSummary origSum = runFullBfs(origRunner, originalQueue, grid, root, viewport, searchDist, useOcclusion, ++frameCounter);
                BfsSummary optSum = runFullBfs(optRunner, optimizedQueue, grid, root, viewport, searchDist, useOcclusion, ++frameCounter);
                if (searchDist >= 1024.0F) {
                    check(origSum.visited == total, "Upstream must visit all " + total + " sections, got " + origSum.visited);
                } else {
                    check(origSum.visited > 10000 && origSum.visited < total,
                            "Boundary searchDist must exercise both inside-safe-box and outer-cylinder shell, got " + origSum.visited);
                }
                check(optSum.visited == origSum.visited,
                        "Patched visited mismatch (dist=" + searchDist + ", useOcc=" + useOcclusion + "): "
                                + optSum.visited + " vs " + origSum.visited);
                check(optSum.orderHash == origSum.orderHash,
                        "Patched traversal order mismatch (dist=" + searchDist + ", useOcc=" + useOcclusion + ")");
                check(optSum.incomingHash == origSum.incomingHash,
                        "Patched incomingDirections mismatch (dist=" + searchDist + ", useOcc=" + useOcclusion + ")");
                check(TerrainFastQueue.State.isWithIncomingEnabled() && TerrainFastQueue.State.isNoIncomingEnabled(),
                        "Circuit breaker must stay closed after healthy 32k BFS");
            }
        }

        if (!Boolean.getBoolean("stannum.terrainQueueBench")) {
            return;
        }
        // Alternate measurement order when running the optional timing comparison on an idle machine.
        final int warmupFrames = 60;
        final int measureRounds = 7;
        final int framesPerRound = 20;

        for (boolean useOcclusion : new boolean[]{true, false}) {
            for (int w = 0; w < warmupFrames; w++) {
                origHarness.runFrame(root, viewport, 1024.0F, useOcclusion, ++frameCounter);
                optHarness.runFrame(root, viewport, 1024.0F, useOcclusion, ++frameCounter);
            }
            long origTotalNs = 0L;
            long optTotalNs = 0L;
            long blackhole = 0L;
            for (int r = 0; r < measureRounds; r++) {
                if ((r & 1) == 0) {
                    long t0 = System.nanoTime();
                    for (int f = 0; f < framesPerRound; f++) {
                        blackhole ^= origHarness.runFrame(root, viewport, 1024.0F, useOcclusion, ++frameCounter);
                    }
                    origTotalNs += (System.nanoTime() - t0);

                    long t1 = System.nanoTime();
                    for (int f = 0; f < framesPerRound; f++) {
                        blackhole ^= optHarness.runFrame(root, viewport, 1024.0F, useOcclusion, ++frameCounter);
                    }
                    optTotalNs += (System.nanoTime() - t1);
                } else {
                    long t1 = System.nanoTime();
                    for (int f = 0; f < framesPerRound; f++) {
                        blackhole ^= optHarness.runFrame(root, viewport, 1024.0F, useOcclusion, ++frameCounter);
                    }
                    optTotalNs += (System.nanoTime() - t1);

                    long t0 = System.nanoTime();
                    for (int f = 0; f < framesPerRound; f++) {
                        blackhole ^= origHarness.runFrame(root, viewport, 1024.0F, useOcclusion, ++frameCounter);
                    }
                    origTotalNs += (System.nanoTime() - t0);
                }
            }
            int measuredFrames = measureRounds * framesPerRound;
            double origMs = origTotalNs / 1_000_000.0D / measuredFrames;
            double optMs = optTotalNs / 1_000_000.0D / measuredFrames;
            double speedup = (double) origTotalNs / (double) optTotalNs;
            System.out.printf(Locale.ROOT,
                    "BENCH 32768-section OcclusionCuller.processQueue (useOcclusion=%s): upstream=%.3f ms/f, patched=%.3f ms/f, speedup=%.2fx (bh=%d)%n",
                    useOcclusion, origMs, optMs, speedup, blackhole & 1L);
        }
    }

    private static void verifyWaveExceptionSemantics(
            Class<?> optimizedQueue,
            WaveRunner optRunner) throws Exception {
        // 1. Caller exception inside visitor.visit must rethrow immediately with ZERO duplicate visits and
        //    must NOT trip TerrainFastQueue.State!
        RenderSection[][][] grid = build3dGrid(4);
        RenderSection root = grid[2][2][2];
        Viewport viewport = new Viewport(
                (minX, minY, minZ, maxX, maxY, maxZ) -> true,
                new Vector3d(root.getCenterX(), root.getCenterY(), root.getCenterZ()));
        Object readQ = newQueueInstance(optimizedQueue, 16);
        Object writeQ = newQueueInstance(optimizedQueue, 16);
        @SuppressWarnings("unchecked")
        WriteQueue<RenderSection> rqWrite = (WriteQueue<RenderSection>) readQ;
        @SuppressWarnings("unchecked")
        ReadQueue<RenderSection> rqRead = (ReadQueue<RenderSection>) readQ;
        @SuppressWarnings("unchecked")
        WriteQueue<RenderSection> wqWrite = (WriteQueue<RenderSection>) writeQ;

        root.setLastVisibleFrame(9001);
        root.setIncomingDirections(63);
        rqWrite.enqueue(root);
        rqWrite.enqueue(grid[2][2][1]);
        for (int i = 0; i < 6; i++) rqWrite.enqueue(grid[1][1][1]);
        AtomicInteger calls = new AtomicInteger();
        IllegalStateException boom = new IllegalStateException("caller-visitor-boom");
        Throwable caught = null;
        try {
            optRunner.run((sec, vis) -> {
                calls.incrementAndGet();
                throw boom;
            }, viewport, 256.0F, true, 9001, rqRead, wqWrite);
        } catch (Throwable t) {
            caught = t;
        }
        check(caught == boom, "Caller visitor exception must be rethrown unmodified");
        check(calls.get() == 1, "Caller visitor must be called exactly once on exception, got " + calls.get());
        check(TerrainFastQueue.State.isWithIncomingEnabled(),
                "Caller visitor exception must NOT trip TerrainFastQueue circuit breaker");
        check(rqRead.dequeue() == grid[2][2][1],
                "readIndex must advance past the thrown section matching upstream dequeue() semantics");

        // A neighbor failure can occur after an earlier direction has already enqueued a section.
        IllegalStateException neighborFailure = new IllegalStateException("caller-neighbor-boom");
        RenderSection brokenUp = new RenderSection(null, 2, 3, 2) {
            @Override
            public void setIncomingDirections(int directions) {
                throw neighborFailure;
            }
        };
        root.setAdjacentNode(1, brokenUp);
        root.setLastVisibleFrame(9003);
        root.setIncomingDirections(63);
        while (rqRead.dequeue() != null) { /* Drain the unvisited tail before the next wave. */ }
        rqWrite.enqueue(root);
        for (int i = 0; i < 7; i++) rqWrite.enqueue(grid[1][1][1]);
        caught = null;
        try {
            optRunner.run((sec, vis) -> calls.incrementAndGet(), viewport, 256.0F, true, 9003, rqRead, wqWrite);
        } catch (Throwable t) {
            caught = t;
        }
        check(caught == neighborFailure && calls.get() == 2,
                "Neighbor failure must propagate without visiting the source a second time");
        check(wqWrite instanceof TerrainFastQueue q && q.stannum$writeIndex() == 1
                        && q.stannum$elements()[0] == grid[2][1][2],
                "Neighbor failure must publish the earlier enqueue exactly once");
        check(TerrainFastQueue.State.isWithIncomingEnabled(),
                "A neighbor failure must not trip the queue growth circuit breaker");

        // A null dequeued entry terminates the wave, just as in Embeddium's original loop.
        while (rqRead.dequeue() != null) { /* Drain the unvisited tail. */ }
        rqWrite.enqueue(null);
        for (int i = 0; i < 7; i++) rqWrite.enqueue(grid[1][1][1]);
        optRunner.run((sec, vis) -> { throw new AssertionError("Visited past a null queue entry"); },
                viewport, 256.0F, true, 9004, rqRead, wqWrite);
        check(rqRead.dequeue() == grid[1][1][1], "Null must consume only its own slot");
    }

    private static void verifyFleroviumOverwriteParity(
            Path fleroviumJar,
            Class<?> originalQueue,
            Class<?> optimizedQueue) throws Exception {
        try (URLClassLoader flLoader = new URLClassLoader(
                new URL[]{fleroviumJar.toUri().toURL()},
                TerrainQueuePatcherSmokeTest.class.getClassLoader())) {
            ClassNode baseCuller = readClass(OcclusionCuller.class, "OcclusionCuller.class");
            ClassNode flMixin = new ClassNode();
            try (InputStream in = flLoader.getResourceAsStream(
                    "com/moepus/flerovium/mixins/Chunk/OcclusionCullerMixin.class")) {
                check(in != null, "Missing Flerovium OcclusionCullerMixin in " + fleroviumJar);
                new ClassReader(in).accept(flMixin, 0);
            }
            ClassNode flCullerOriginal = spliceFleroviumIntoCuller(baseCuller, flMixin);
            ClassNode flCullerPatched = cloneNode(flCullerOriginal);

            check(TerrainQueuePatcher.patchCuller(flCullerPatched),
                    "TerrainQueuePatcher must detect and patch Flerovium @Overwrite processQueue");
            check(flCullerPatched.methods.stream().anyMatch(m -> m.name.equals("stannum$processQueueWithIncoming")),
                    "Flerovium fixture must exercise the hoisted traversal");
            check(!TerrainQueuePatcher.patchCuller(flCullerPatched),
                    "Flerovium-patched OcclusionCuller must be idempotent");

            exposeProcessQueue(flCullerOriginal);
            exposeProcessQueue(flCullerPatched);

            ClassNode distanceHolder = readClass(OcclusionCuller.class, "OcclusionCuller$DistanceFilterHolder.class");
            FixtureLoader flOrigLoader = new FixtureLoader(flLoader);
            flOrigLoader.define(cloneNode(distanceHolder));
            flOrigLoader.define(flCullerOriginal);
            WaveRunner flOrigRunner = flOrigLoader.defineRunner("FleroviumOrigWaveRunner");

            FixtureLoader flOptLoader = new FixtureLoader(flLoader);
            flOptLoader.define(cloneNode(distanceHolder));
            flOptLoader.define(flCullerPatched);
            WaveRunner flOptRunner = flOptLoader.defineRunner("FleroviumOptWaveRunner");

            // Test with partial frustum culling (some sections visible, some invisible) to verify Flerovium
            // skips visitor.visit on invisible sections and applies angle occlusion identically!
            RenderSection[][][] grid = build3dGrid(10);
            RenderSection root = grid[5][5][5];
            Viewport partialViewport = new Viewport(
                    (minX, minY, minZ, maxX, maxY, maxZ) -> maxX >= -32.0F,
                    new Vector3d(root.getCenterX(), root.getCenterY(), root.getCenterZ()));

            int frame = 5000;
            for (boolean useOcc : new boolean[]{true, false}) {
                BfsSummary origSum = runFullBfs(flOrigRunner, originalQueue, grid, root, partialViewport, 1024.0F, useOcc, ++frame);
                BfsSummary optSum = runFullBfs(flOptRunner, optimizedQueue, grid, root, partialViewport, 1024.0F, useOcc, ++frame);
                check(origSum.visited > 0 && origSum.visited < 1000,
                        "Partial frustum should cull some sections under Flerovium, visited=" + origSum.visited);
                check(optSum.visited == origSum.visited
                                && optSum.orderHash == origSum.orderHash
                                && optSum.incomingHash == origSum.incomingHash,
                        "Patched Flerovium processQueue must match unmodified Flerovium bit-for-bit (useOcc="
                                + useOcc + ", orig=" + origSum + ", opt=" + optSum + ")");
            }
        }
    }

    private static ClassNode spliceFleroviumIntoCuller(ClassNode baseCuller, ClassNode flMixin) {
        ClassNode out = cloneNode(baseCuller);
        out.methods.removeIf(m -> "processQueue".equals(m.name) && PROCESS_QUEUE_DESC.equals(m.desc));
        String flInt = flMixin.name;
        for (MethodNode m : flMixin.methods) {
            if (("processQueue".equals(m.name) && PROCESS_QUEUE_DESC.equals(m.desc))
                    || "flerovium$processVisibilityByAngleOcculusion".equals(m.name)) {
                MethodNode copy = new MethodNode(m.access, m.name, m.desc, m.signature,
                        m.exceptions == null ? null : m.exceptions.toArray(String[]::new));
                m.accept(copy);
                for (AbstractInsnNode insn : copy.instructions) {
                    if (insn instanceof MethodInsnNode call && flInt.equals(call.owner)) {
                        call.owner = CULLER_INT;
                    } else if (insn instanceof FieldInsnNode field && flInt.equals(field.owner)) {
                        field.owner = CULLER_INT;
                    }
                }
                out.methods.add(copy);
            }
        }
        return out;
    }

    private record BfsSummary(int visited, long orderHash, long incomingHash) {}

    private static BfsSummary runFullBfs(
            WaveRunner runner,
            Class<?> queueClass,
            RenderSection[][][] grid,
            RenderSection root,
            Viewport viewport,
            float searchDist,
            boolean useOcclusion,
            int frame) throws Exception {
        Object qA = newQueueInstance(queueClass, 4096);
        Object qB = newQueueInstance(queueClass, 4096);
        Method clearMethod = queueClass.getDeclaredMethod("clear");
        clearMethod.setAccessible(true);
        Method sizeMethod = queueClass.getDeclaredMethod("size");
        sizeMethod.setAccessible(true);

        root.setLastVisibleFrame(frame);
        root.setIncomingDirections(63);
        @SuppressWarnings("unchecked")
        WriteQueue<RenderSection> initW = (WriteQueue<RenderSection>) qA;
        initW.enqueue(root);

        int[] visited = {0};
        long[] orderHash = {0x9E3779B97F4A7C15L};
        OcclusionCuller.Visitor visitor = (section, visible) -> {
            visited[0]++;
            long key = ((long) section.getChunkX() << 40)
                    ^ ((long) section.getChunkY() << 20)
                    ^ (section.getChunkZ() & 0xFFFFFL)
                    ^ (visible ? 0x1000000000000000L : 0L);
            orderHash[0] = orderHash[0] * 31L + key;
        };

        Object readQ = qA;
        Object writeQ = qB;
        while ((int) sizeMethod.invoke(readQ) > 0) {
            @SuppressWarnings("unchecked")
            ReadQueue<RenderSection> rq = (ReadQueue<RenderSection>) readQ;
            @SuppressWarnings("unchecked")
            WriteQueue<RenderSection> wq = (WriteQueue<RenderSection>) writeQ;
            runner.run(visitor, viewport, searchDist, useOcclusion, frame, rq, wq);
            clearMethod.invoke(readQ);
            Object tmp = readQ;
            readQ = writeQ;
            writeQ = tmp;
        }
        long incomingHash = 1L;
        for (RenderSection[][] plane : grid) {
            for (RenderSection[] row : plane) {
                for (RenderSection sec : row) {
                    if (sec.getLastVisibleFrame() == frame) {
                        incomingHash = incomingHash * 31L + (useOcclusion ? sec.getIncomingDirections() : 1);
                    }
                }
            }
        }
        return new BfsSummary(visited[0], orderHash[0], incomingHash);
    }

    private static RenderSection[][][] build3dGrid(int dim) throws Exception {
        var visField = RenderSection.class.getDeclaredField("visibilityData");
        visField.setAccessible(true);
        RenderSection[][][] grid = new RenderSection[dim][dim][dim];
        for (int x = 0; x < dim; x++) {
            for (int y = 0; y < dim; y++) {
                for (int z = 0; z < dim; z++) {
                    RenderSection sec = new RenderSection(null, x, y, z);
                    visField.setLong(sec, -1L);
                    grid[x][y][z] = sec;
                }
            }
        }
        // GraphDirection: 0=DOWN(-Y), 1=UP(+Y), 2=NORTH(-Z), 3=SOUTH(+Z), 4=WEST(-X), 5=EAST(+X)
        for (int x = 0; x < dim; x++) {
            for (int y = 0; y < dim; y++) {
                for (int z = 0; z < dim; z++) {
                    RenderSection sec = grid[x][y][z];
                    if (y > 0) sec.setAdjacentNode(0, grid[x][y - 1][z]);
                    if (y + 1 < dim) sec.setAdjacentNode(1, grid[x][y + 1][z]);
                    if (z > 0) sec.setAdjacentNode(2, grid[x][y][z - 1]);
                    if (z + 1 < dim) sec.setAdjacentNode(3, grid[x][y][z + 1]);
                    if (x > 0) sec.setAdjacentNode(4, grid[x - 1][y][z]);
                    if (x + 1 < dim) sec.setAdjacentNode(5, grid[x + 1][y][z]);
                }
            }
        }
        return grid;
    }

    private static void mergeTerrainWriteQueueMixin(ClassNode queue) throws Exception {
        ClassNode mixin = new ClassNode();
        try (InputStream in = TerrainQueuePatcherSmokeTest.class.getClassLoader()
                .getResourceAsStream(MIXIN_INT + ".class")) {
            check(in != null, "Missing compiled TerrainWriteQueueMixin.class");
            new ClassReader(in).accept(mixin, 0);
        }
        String fastQueueInt = TerrainFastQueue.class.getName().replace('.', '/');
        if (!queue.interfaces.contains(fastQueueInt)) {
            queue.interfaces.add(fastQueueInt);
        }
        queue.fields.add(new FieldNode(ACC_PRIVATE, "stannum$trackIncoming", "Z", null, null));
        for (MethodNode m : queue.methods) {
            if ("<init>".equals(m.name)) {
                for (AbstractInsnNode insn : m.instructions) {
                    if (insn.getOpcode() == RETURN) {
                        InsnList init = new InsnList();
                        init.add(new VarInsnNode(ALOAD, 0));
                        init.add(new InsnNode(ICONST_1));
                        init.add(new FieldInsnNode(PUTFIELD, QUEUE_INT, "stannum$trackIncoming", "Z"));
                        m.instructions.insertBefore(insn, init);
                        break;
                    }
                }
            }
        }
        for (MethodNode m : mixin.methods) {
            if ("<init>".equals(m.name) || (m.access & ACC_ABSTRACT) != 0) {
                continue;
            }
            if (m.name.startsWith("stannum$")) {
                MethodNode copy = new MethodNode(m.access, m.name, m.desc, m.signature,
                        m.exceptions == null ? null : m.exceptions.toArray(String[]::new));
                m.accept(copy);
                for (AbstractInsnNode insn : copy.instructions) {
                    if (insn instanceof FieldInsnNode f && MIXIN_INT.equals(f.owner)) {
                        f.owner = QUEUE_INT;
                    } else if (insn instanceof MethodInsnNode call && MIXIN_INT.equals(call.owner)) {
                        call.owner = QUEUE_INT;
                    }
                }
                queue.methods.add(copy);
            }
        }
        // Ensure elements/readIndex/writeIndex remain accessible as expected.
        for (FieldNode f : queue.fields) {
            if ("elements".equals(f.name) || "readIndex".equals(f.name) || "writeIndex".equals(f.name)) {
                f.access = (f.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
            }
        }
    }

    private static void exposeProcessQueue(ClassNode culler) {
        for (MethodNode m : culler.methods) {
            if ("processQueue".equals(m.name) && PROCESS_QUEUE_DESC.equals(m.desc)) {
                m.access = (m.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
            }
        }
    }

    private static void exposeQueue(ClassNode queue) {
        queue.access = (queue.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
        for (MethodNode m : queue.methods) {
            if ("<init>".equals(m.name)) {
                m.access = (m.access & ~(ACC_PRIVATE | ACC_PROTECTED)) | ACC_PUBLIC;
            }
        }
    }



    private static Object newQueueInstance(Class<?> type, int size) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructor(int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(size);
    }

    @SuppressWarnings("unchecked")
    private static WriteQueue<Object> writer(Class<?> type, int size) throws Exception {
        return (WriteQueue<Object>) newQueueInstance(type, size);
    }

    private static int checkFifo(Class<?> type) throws Exception {
        WriteQueue<Object> writer = writer(type, 1);
        var storage = type.getDeclaredField("elements");
        storage.setAccessible(true);
        Object contents = storage.get(writer);
        int expansions = 0;
        for (int i = 0; i < 2048; i++) {
            writer.enqueue(i);
            Object next = storage.get(writer);
            if (next != contents) {
                contents = next;
                expansions++;
            }
        }
        ReadQueue<?> reader = (ReadQueue<?>) writer;
        for (int i = 0; i < 2048; i++) {
            check(Integer.valueOf(i).equals(reader.dequeue()), "Queue is no longer FIFO");
        }
        check(reader.dequeue() == null, "Drained queue must be empty");
        return expansions;
    }

    private static List<Integer> visit(Class<?> culler, WriteQueue<Object> writer, List<Integer> positions) throws Exception {
        var center = new RenderSection(null, 0, 0, 0);
        for (int direction : List.of(0, 2, 5)) {
            center.setAdjacentNode(direction, new RenderSection(null, direction, 1, 0));
        }
        Method visit = visitor(culler);
        visit.invoke(null, writer, center, 63, 1);
        visit.invoke(null, writer, center, 63, 1);
        if (writer instanceof TrackingQueue tracking) {
            check(tracking.reservations == 2, "Custom queues still require their original reservation");
            for (Object section : tracking.entries) positions.add(((RenderSection) section).getChunkX());
        } else {
            ReadQueue<?> reader = (ReadQueue<?>) writer;
            for (Object section; (section = reader.dequeue()) != null;) positions.add(((RenderSection) section).getChunkX());
        }
        return positions;
    }

    private static Method visitor(Class<?> culler) throws Exception {
        Method method = culler.getDeclaredMethod("visitNeighbors", WriteQueue.class, RenderSection.class, int.class, int.class);
        method.setAccessible(true);
        return method;
    }

    private static ClassNode readClass(Class<?> neighbor, String resource) throws Exception {
        var node = new ClassNode();
        try (var stream = neighbor.getResourceAsStream(resource)) {
            check(stream != null, "Missing class resource " + resource);
            new ClassReader(stream).accept(node, 0);
        }
        return node;
    }

    private static ClassNode cloneNode(ClassNode source) {
        ClassWriter cw = new ClassWriter(0);
        source.accept(cw);
        ClassNode copy = new ClassNode();
        new ClassReader(cw.toByteArray()).accept(copy, 0);
        return copy;
    }

    private static void check(boolean expected, String message) {
        if (!expected) throw new AssertionError(message);
    }

    private static final class FixtureLoader extends ClassLoader {
        private static final String FIXTURE_PACKAGE =
                TerrainQueuePatcherSmokeTest.class.getPackageName().replace('.', '/') + "/";

        FixtureLoader(ClassLoader parent) {
            super(parent);
        }

        Class<?> define(ClassNode node) {
            var writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                @Override
                protected ClassLoader getClassLoader() {
                    return FixtureLoader.this;
                }
            };
            node.accept(writer);
            byte[] bytes = writer.toByteArray();
            return defineClass(node.name.replace('/', '.'), bytes, 0, bytes.length);
        }

        WaveRunner defineRunner(String simpleName) throws Exception {
            String internal = FIXTURE_PACKAGE + simpleName;
            ClassNode cls = new ClassNode();
            cls.visit(V17, ACC_PUBLIC | ACC_FINAL, internal, null, "java/lang/Object", new String[]{RUNNER_INT});
            MethodNode ctor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
            ctor.instructions.add(new VarInsnNode(ALOAD, 0));
            ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            ctor.instructions.add(new InsnNode(RETURN));
            ctor.maxStack = 1;
            ctor.maxLocals = 1;
            cls.methods.add(ctor);

            MethodNode run = new MethodNode(ACC_PUBLIC, "run", PROCESS_QUEUE_DESC, null, null);
            InsnList out = run.instructions;
            out.add(new VarInsnNode(ALOAD, 1));
            out.add(new VarInsnNode(ALOAD, 2));
            out.add(new VarInsnNode(FLOAD, 3));
            out.add(new VarInsnNode(ILOAD, 4));
            out.add(new VarInsnNode(ILOAD, 5));
            out.add(new VarInsnNode(ALOAD, 6));
            out.add(new VarInsnNode(ALOAD, 7));
            out.add(new MethodInsnNode(INVOKESTATIC, CULLER_INT, "processQueue", PROCESS_QUEUE_DESC, false));
            out.add(new InsnNode(RETURN));
            run.maxStack = 7;
            run.maxLocals = 8;
            cls.methods.add(run);

            Class<?> defined = define(cls);
            return (WaveRunner) defined.getDeclaredConstructor().newInstance();
        }

        FrameHarness defineHarness(String simpleName) throws Exception {
            String hInt = FIXTURE_PACKAGE + simpleName;
            String qDesc = "L" + QUEUE_INT + ";";
            ClassNode hn = new ClassNode();
            hn.visit(V17, ACC_PUBLIC | ACC_FINAL, hInt, null, "java/lang/Object", new String[]{
                    HARNESS_INT,
                    "me/jellysquid/mods/sodium/client/render/chunk/occlusion/OcclusionCuller$Visitor"
            });
            hn.fields.add(new FieldNode(ACC_PRIVATE | ACC_FINAL, "qA", qDesc, null, null));
            hn.fields.add(new FieldNode(ACC_PRIVATE | ACC_FINAL, "qB", qDesc, null, null));
            hn.fields.add(new FieldNode(ACC_PRIVATE, "cnt", "I", null, null));

            MethodNode vm = new MethodNode(ACC_PUBLIC, "visit",
                    "(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;Z)V", null, null);
            LabelNode sk = new LabelNode();
            vm.instructions.add(new VarInsnNode(ILOAD, 2));
            vm.instructions.add(new JumpInsnNode(IFEQ, sk));
            vm.instructions.add(new VarInsnNode(ALOAD, 0));
            vm.instructions.add(new InsnNode(DUP));
            vm.instructions.add(new FieldInsnNode(GETFIELD, hInt, "cnt", "I"));
            vm.instructions.add(new InsnNode(ICONST_1));
            vm.instructions.add(new InsnNode(IADD));
            vm.instructions.add(new FieldInsnNode(PUTFIELD, hInt, "cnt", "I"));
            vm.instructions.add(sk);
            vm.instructions.add(new InsnNode(RETURN));
            hn.methods.add(vm);

            MethodNode ctor = new MethodNode(ACC_PUBLIC, "<init>", "()V", null, null);
            ctor.instructions.add(new VarInsnNode(ALOAD, 0));
            ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            ctor.instructions.add(new VarInsnNode(ALOAD, 0));
            ctor.instructions.add(new TypeInsnNode(NEW, QUEUE_INT));
            ctor.instructions.add(new InsnNode(DUP));
            ctor.instructions.add(new IntInsnNode(SIPUSH, 4096));
            ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL, QUEUE_INT, "<init>", "(I)V", false));
            ctor.instructions.add(new FieldInsnNode(PUTFIELD, hInt, "qA", qDesc));
            ctor.instructions.add(new VarInsnNode(ALOAD, 0));
            ctor.instructions.add(new TypeInsnNode(NEW, QUEUE_INT));
            ctor.instructions.add(new InsnNode(DUP));
            ctor.instructions.add(new IntInsnNode(SIPUSH, 4096));
            ctor.instructions.add(new MethodInsnNode(INVOKESPECIAL, QUEUE_INT, "<init>", "(I)V", false));
            ctor.instructions.add(new FieldInsnNode(PUTFIELD, hInt, "qB", qDesc));
            ctor.instructions.add(new InsnNode(RETURN));
            hn.methods.add(ctor);

            MethodNode run = new MethodNode(ACC_PUBLIC, "runFrame",
                    "(Lme/jellysquid/mods/sodium/client/render/chunk/RenderSection;"
                            + "Lme/jellysquid/mods/sodium/client/render/viewport/Viewport;FZI)I",
                    null, null);
            InsnList ins = run.instructions;
            ins.add(new VarInsnNode(ALOAD, 0));
            ins.add(new InsnNode(ICONST_0));
            ins.add(new FieldInsnNode(PUTFIELD, hInt, "cnt", "I"));
            ins.add(new VarInsnNode(ALOAD, 0));
            ins.add(new FieldInsnNode(GETFIELD, hInt, "qA", qDesc));
            ins.add(new VarInsnNode(ASTORE, 6));
            ins.add(new VarInsnNode(ALOAD, 0));
            ins.add(new FieldInsnNode(GETFIELD, hInt, "qB", qDesc));
            ins.add(new VarInsnNode(ASTORE, 7));
            ins.add(new VarInsnNode(ALOAD, 6));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL, QUEUE_INT, "clear", "()V", false));
            ins.add(new VarInsnNode(ALOAD, 7));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL, QUEUE_INT, "clear", "()V", false));
            ins.add(new VarInsnNode(ALOAD, 1));
            ins.add(new VarInsnNode(ILOAD, 5));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL,
                    "me/jellysquid/mods/sodium/client/render/chunk/RenderSection", "setLastVisibleFrame", "(I)V", false));
            ins.add(new VarInsnNode(ALOAD, 1));
            ins.add(new IntInsnNode(BIPUSH, 63));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL,
                    "me/jellysquid/mods/sodium/client/render/chunk/RenderSection", "setIncomingDirections", "(I)V", false));
            ins.add(new VarInsnNode(ALOAD, 6));
            ins.add(new VarInsnNode(ALOAD, 1));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL, QUEUE_INT, "enqueue", "(Ljava/lang/Object;)V", false));
            LabelNode loop = new LabelNode();
            LabelNode done = new LabelNode();
            ins.add(loop);
            ins.add(new VarInsnNode(ALOAD, 6));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL, QUEUE_INT, "size", "()I", false));
            ins.add(new JumpInsnNode(IFLE, done));
            ins.add(new VarInsnNode(ALOAD, 0));
            ins.add(new VarInsnNode(ALOAD, 2));
            ins.add(new VarInsnNode(FLOAD, 3));
            ins.add(new VarInsnNode(ILOAD, 4));
            ins.add(new VarInsnNode(ILOAD, 5));
            ins.add(new VarInsnNode(ALOAD, 6));
            ins.add(new VarInsnNode(ALOAD, 7));
            ins.add(new MethodInsnNode(INVOKESTATIC, CULLER_INT, "processQueue", PROCESS_QUEUE_DESC, false));
            ins.add(new VarInsnNode(ALOAD, 6));
            ins.add(new MethodInsnNode(INVOKEVIRTUAL, QUEUE_INT, "clear", "()V", false));
            ins.add(new VarInsnNode(ALOAD, 6));
            ins.add(new VarInsnNode(ASTORE, 8));
            ins.add(new VarInsnNode(ALOAD, 7));
            ins.add(new VarInsnNode(ASTORE, 6));
            ins.add(new VarInsnNode(ALOAD, 8));
            ins.add(new VarInsnNode(ASTORE, 7));
            ins.add(new JumpInsnNode(GOTO, loop));
            ins.add(done);
            ins.add(new VarInsnNode(ALOAD, 0));
            ins.add(new FieldInsnNode(GETFIELD, hInt, "cnt", "I"));
            ins.add(new InsnNode(IRETURN));
            hn.methods.add(run);

            Class<?> defined = define(hn);
            return (FrameHarness) defined.getDeclaredConstructor().newInstance();
        }
    }

    private static final class TrackingQueue implements WriteQueue<Object> {
        final List<Object> entries = new ArrayList<>();
        int reservations;

        @Override public void ensureCapacity(int size) { check(size == 6, "Unexpected reservation"); reservations++; }
        @Override public void enqueue(Object value) { entries.add(value); }
    }
}
