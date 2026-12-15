package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.compat.embeddium.TerrainFastQueue;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import me.jellysquid.mods.sodium.client.render.chunk.RenderSection;
import me.jellysquid.mods.sodium.client.util.collections.ReadQueue;
import me.jellysquid.mods.sodium.client.util.collections.WriteQueue;
import jdk.jfr.Recording;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordingFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Offline verification for Fix #2 ({@code a_belated_gift} {@code BladeRenderContext} deopt storm
 * and {@code ThreadLocal} allocation fix) and Fix #3 (Embeddium main-pass
 * traversal and queue adaptation).
 */
public final class BelatedGiftAndTerrainMainPassSmokeTest {
    private static final String BLADE_CONTEXT = BelatedGiftBladeContextCompat.TARGET;
    private static final String BLADE_CONTEXT_INTERNAL = BLADE_CONTEXT.replace('.', '/');
    private static final String DISPLAY_CONTEXT_INTERNAL = "net/minecraft/world/item/ItemDisplayContext";

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && "checkKillSwitches".equals(args[0])) {
            testKillSwitchesDisabled();
            return;
        }
        testBelatedGiftPatcherContracts();
        testBelatedGiftRuntimeAndZeroDeopts();
        testBelatedGiftCircuitBreakerFallback();
        testTerrainMainPassParityAndSlowPaths();
        testTerrainMainPassEnqueueOrdering();
        System.out.println("PASS: all a_belated_gift BladeRenderContext and Embeddium main-pass TerrainFastQueue checks succeeded.");
    }

    private static void testKillSwitchesDisabled() throws Exception {
        byte[] realBladeBytes = loadRealBladeRenderContextBytes();
        ClassNode blade = toClassNode(realBladeBytes);
        check(!BelatedGiftBladeContextPatcher.patch(blade),
                "-Dstannum.belatedGiftFastContext=false must prevent patching BladeRenderContext");
        check(!BelatedGiftBladeContextCompat.isEnabled(),
                "-Dstannum.belatedGiftFastContext=false must disable BelatedGiftBladeContextCompat");
        check(!BelatedGiftBladeContextCompat.tryEnter(null),
                "Disabled BelatedGiftBladeContextCompat.tryEnter must return false");
        check(!BelatedGiftBladeContextCompat.tryExit(),
                "Disabled BelatedGiftBladeContextCompat.tryExit must return false");
        check(BelatedGiftBladeContextCompat.trySupportsStaticLighting() == -1,
                "Disabled BelatedGiftBladeContextCompat.trySupportsStaticLighting must return -1");

        check(!TerrainFastQueue.State.isWithIncomingEnabled(),
                "-Dstannum.fastTerrainWithIncoming=false must disable withIncoming fast path");

        // Verify patched OcclusionCuller + QueueImpl still functions identically via fallback when withIncoming is off.
        ClassNode queueNode = readClass("me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue$QueueImpl");
        ClassNode cullerNode = readClass("me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller");
        invokePatcher("patchQueue", queueNode);
        invokePatcher("patchCuller", cullerNode);
        mergeFastQueueMethods(queueNode);

        FixtureLoader loader = new FixtureLoader();
        Class<?> queueCls = loader.define(queueNode);
        Class<?> cullerCls = loader.define(cullerNode);
        Constructor<?> qCtor = queueCls.getDeclaredConstructor(int.class);
        qCtor.setAccessible(true);
        WriteQueue<Object> q = castQueue(qCtor.newInstance(16));
        Method visitNeighbors = cullerCls.getDeclaredMethod(
                "visitNeighbors", WriteQueue.class, RenderSection.class, int.class, int.class);
        visitNeighbors.setAccessible(true);

        RenderSection center = new RenderSection(null, 0, 0, 0);
        RenderSection up = new RenderSection(null, 0, 1, 0);
        center.setAdjacentNode(1, up);
        visitNeighbors.invoke(null, q, center, 2, 77);
        check(up.getLastVisibleFrame() == 77 && up.getIncomingDirections() == 1,
                "Kill-switch fallback must still visit neighbors identically via visitNode");
        System.out.println("PASS: -Dstannum.belatedGiftFastContext=false and -Dstannum.fastTerrainWithIncoming=false cleanly disable optimizations.");
    }

    private static void testBelatedGiftPatcherContracts() throws Exception {
        byte[] realBladeBytes = loadRealBladeRenderContextBytes();
        ClassNode realBladeNode = toClassNode(realBladeBytes);
        BytecodeProbe probe = new BytecodeProbe(name -> BLADE_CONTEXT.equals(name) ? realBladeNode : null);
        BytecodeProbe absent = new BytecodeProbe(name -> null);

        check(BelatedGiftBladeContextPatcher.matches(probe),
                "BelatedGiftBladeContextPatcher.matches must match real a_belated_gift BladeRenderContext");
        check(!BelatedGiftBladeContextPatcher.matches(absent),
                "BelatedGiftBladeContextPatcher.matches must skip cleanly when a_belated_gift is absent");
        check(!BelatedGiftBladeContextPatcher.matches(null),
                "BelatedGiftBladeContextPatcher.matches(null) must return false");

        // Atomicity: mutate supportsStaticLighting so it no longer matches -> patch() must decline & leave enter/exit untouched!
        ClassNode mutated = toClassNode(realBladeBytes);
        MethodNode supports = findMethod(mutated, "supportsStaticLighting");
        check(supports != null, "BladeRenderContext.supportsStaticLighting missing");
        supports.instructions.insert(new InsnNode(Opcodes.NOP));
        int enterCountBefore = findMethod(mutated, "enter").instructions.size();
        int exitCountBefore = findMethod(mutated, "exit").instructions.size();
        check(!BelatedGiftBladeContextPatcher.patch(mutated),
                "Mutated BladeRenderContext must be rejected atomically");
        check(findMethod(mutated, "enter").instructions.size() == enterCountBefore
                        && findMethod(mutated, "exit").instructions.size() == exitCountBefore,
                "Rejected patch must not partially mutate enter() or exit()");

        // Normal patch + idempotency + malformed safety
        ClassNode blade = toClassNode(realBladeBytes);
        check(BelatedGiftBladeContextPatcher.patch(blade),
                "BelatedGiftBladeContextPatcher.patch must succeed on real BladeRenderContext");
        check(!BelatedGiftBladeContextPatcher.patch(blade),
                "BelatedGiftBladeContextPatcher.patch must be idempotent");
        check(!BelatedGiftBladeContextPatcher.patch(null),
                "patch(null) must return false cleanly");
        ClassNode malformed = new ClassNode();
        malformed.name = BLADE_CONTEXT_INTERNAL;
        malformed.methods = null;
        check(!BelatedGiftBladeContextPatcher.patch(malformed),
                "Malformed ClassNode must return false cleanly without throwing");

        System.out.println("  [OK] BelatedGiftBladeContextPatcher contracts, atomicity & idempotency (real a_belated_gift-1.0.2.2-ciallo.jar)");
    }

    private static void testBelatedGiftRuntimeAndZeroDeopts() throws Exception {
        byte[] realBladeBytes = loadRealBladeRenderContextBytes();
        ClassNode patchedBlade = toClassNode(realBladeBytes);
        check(BelatedGiftBladeContextPatcher.patch(patchedBlade), "patch must succeed");

        FixtureLoader loader = new FixtureLoader();
        Class<?> ctxEnum = defineStubItemDisplayContextEnum(loader);
        Class<?> compatCls = defineBelatedCompatClasses(loader);
        Class<?> bladeCls = loader.define(patchedBlade);

        Method enter = bladeCls.getMethod("enter", ctxEnum);
        Method exit = bladeCls.getMethod("exit");
        Method supports = bladeCls.getMethod("supportsStaticLighting");
        Method current = compatCls.getMethod("current");

        Object cNone = enumConst(ctxEnum, "NONE");
        Object cTpL = enumConst(ctxEnum, "THIRD_PERSON_LEFT_HAND");
        Object cTpR = enumConst(ctxEnum, "THIRD_PERSON_RIGHT_HAND");
        Object cFpL = enumConst(ctxEnum, "FIRST_PERSON_LEFT_HAND");
        Object cFpR = enumConst(ctxEnum, "FIRST_PERSON_RIGHT_HAND");
        Object cHead = enumConst(ctxEnum, "HEAD");
        Object cGui = enumConst(ctxEnum, "GUI");
        Object cGround = enumConst(ctxEnum, "GROUND");
        Object cFixed = enumConst(ctxEnum, "FIXED");
        Object cCustom = enumConst(ctxEnum, "CUSTOM_MODDED");

        // Empty stack & underflow safety
        check((Boolean) supports.invoke(null), "Empty stack must support static lighting");
        check(current.invoke(null) == null, "Empty stack current() must be null");
        exit.invoke(null);
        exit.invoke(null);
        check((Boolean) supports.invoke(null), "Underflow exit() must preserve static lighting == true");

        // Single push/pop parity across null, all 9 vanilla values, and custom Forge-extended enum value
        Object[] all = { null, cNone, cTpL, cTpR, cFpL, cFpR, cHead, cGui, cGround, cFixed, cCustom };
        boolean[] expected = { true, false, false, false, false, false, false, true, false, true, false };
        for (int i = 0; i < all.length; i++) {
            enter.invoke(null, all[i]);
            check((Boolean) supports.invoke(null) == expected[i],
                    "Unexpected supportsStaticLighting for " + all[i]);
            check(current.invoke(null) == all[i], "current() mismatch for " + all[i]);
            exit.invoke(null);
            check((Boolean) supports.invoke(null), "Exiting back to empty must restore true");
            check(current.invoke(null) == null, "Exiting back to empty must restore current() == null");
        }

        // Deep nesting (> initial capacity 8) verifying array growth & exact LIFO unwinding
        Object[] deep = { cFpR, cGui, cGround, cFixed, null, cHead, cCustom, cTpR, cGui, cFpL, cFixed };
        boolean[] deepExp = { false, true, false, true, true, false, false, false, true, false, true };
        for (int i = 0; i < deep.length; i++) {
            enter.invoke(null, deep[i]);
            check((Boolean) supports.invoke(null) == deepExp[i], "Nested push mismatch at depth " + (i + 1));
            check(current.invoke(null) == deep[i], "Nested current() mismatch at depth " + (i + 1));
        }
        for (int i = deep.length - 1; i >= 0; i--) {
            exit.invoke(null);
            boolean expAfter = i == 0 ? true : deepExp[i - 1];
            Object expCur = i == 0 ? null : deep[i - 1];
            check((Boolean) supports.invoke(null) == expAfter, "Nested pop mismatch at depth " + i);
            check(current.invoke(null) == expCur, "Nested pop current() mismatch at depth " + i);
        }

        // Verify ThreadLocal stack instance is reused (never removed/reallocated on exit)
        Field stackTlField = compatCls.getDeclaredField("STACK");
        stackTlField.setAccessible(true);
        ThreadLocal<?> stackTl = (ThreadLocal<?>) stackTlField.get(null);
        Object stackBefore = stackTl.get();
        for (int i = 0; i < 64; i++) {
            enter.invoke(null, cFpR);
            exit.invoke(null);
        }
        check(stackTl.get() == stackBefore, "ThreadLocal ContextStack must be reused without remove/reallocation");

        // Verify multi-thread isolation
        enter.invoke(null, cGui);
        AtomicBoolean otherOk = new AtomicBoolean(false);
        Thread worker = new Thread(() -> {
            try {
                boolean emptyTrue = (Boolean) supports.invoke(null);
                enter.invoke(null, cFpR);
                boolean fpFalse = !(Boolean) supports.invoke(null);
                exit.invoke(null);
                boolean backTrue = (Boolean) supports.invoke(null);
                otherOk.set(emptyTrue && fpFalse && backTrue);
            } catch (Throwable ignored) {
                otherOk.set(false);
            }
        });
        worker.start();
        worker.join();
        check(otherOk.get(), "Per-thread stack must isolate concurrent threads");
        check((Boolean) supports.invoke(null) && current.invoke(null) == cGui,
                "Main thread context must remain intact across worker thread operations");
        exit.invoke(null);

        // JFR Deoptimization Stress Test (monomorphic FIRST_PERSON_RIGHT_HAND followed by alternating contexts + null)
        // Drive via a compiled harness inside the same FixtureLoader so BladeRenderContext calls are direct (non-reflective)
        // and C2 compiles the exact call graph seen in StaticMeshBufferCache / MixinSlashBladeTEISR!
        Class<?> driverCls = defineBladeDeoptDriver(loader, ctxEnum);
        Method runDeoptStress = driverCls.getMethod("runStress", Object[].class);

        Object[] phase2Contexts = { null, cGui, cFixed, cFpR, cTpR, cGround, cCustom };
        Path jfrPath = Files.createTempFile("stannum-belated-deopt-", ".jfr");
        try {
            try (Recording rec = new Recording()) {
                rec.enable("jdk.Deoptimization");
                rec.start();
                int trueCount = (Integer) runDeoptStress.invoke(null, new Object[] { phase2Contexts });
                rec.stop();
                rec.dump(jfrPath);
                // Phase 1: 150,000 * FIRST_PERSON_RIGHT_HAND (0 true) + Phase 2: 70,000 iterations (3 of 7 true = 30,000)
                // + 10,000 empty calls (10,000 true) = 40,000 true
                check(trueCount == 40_000, "Unexpected supportsStaticLighting true count: " + trueCount);
            }
            int unstableIfCount = 0;
            try (RecordingFile rf = new RecordingFile(jfrPath)) {
                while (rf.hasMoreEvents()) {
                    RecordedEvent e = rf.readEvent();
                    if (!"jdk.Deoptimization".equals(e.getEventType().getName())) continue;
                    RecordedMethod m = e.getValue("method");
                    if (m != null && (m.getType().getName().contains("BladeRenderContext")
                            || m.getType().getName().contains("BelatedGiftBladeContextCompat"))
                            && "unstable_if".equals(e.getString("reason"))) {
                        unstableIfCount++;
                    }
                }
            }
            check(unstableIfCount == 0,
                    "BladeRenderContext + BelatedGiftBladeContextCompat must trigger 0 unstable_if deopts, got "
                            + unstableIfCount);
        } finally {
            Files.deleteIfExists(jfrPath);
        }

        System.out.println("  [OK] BladeRenderContext runtime parity, non-removing ThreadLocal, thread isolation & 0 unstable_if JFR deopts");
    }

    private static void testBelatedGiftCircuitBreakerFallback() throws Exception {
        byte[] realBladeBytes = loadRealBladeRenderContextBytes();
        ClassNode patchedBlade = toClassNode(realBladeBytes);
        check(BelatedGiftBladeContextPatcher.patch(patchedBlade), "patch must succeed");

        FixtureLoader loader = new FixtureLoader();
        Class<?> ctxEnum = defineStubItemDisplayContextEnum(loader);
        Class<?> compatCls = defineBelatedCompatClasses(loader);
        Class<?> bladeCls = loader.define(patchedBlade);

        // Trigger <clinit> before replacing STACK so static initialization does not overwrite our fault injector!
        check((Boolean) compatCls.getMethod("isEnabled").invoke(null),
                "BelatedGiftBladeContextCompat must start enabled");
        // Inject a throwing ThreadLocal into BelatedGiftBladeContextCompat.STACK to trigger the runtime circuit breaker!
        Field stackField = compatCls.getDeclaredField("STACK");
        stackField.setAccessible(true);
        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        Object base = unsafe.staticFieldBase(stackField);
        long offset = unsafe.staticFieldOffset(stackField);
        unsafe.putObject(base, offset, new ThreadLocal<Object>() {
            @Override
            public Object get() {
                throw new IllegalStateException("injected-blade-context-fault");
            }
        });

        Method enter = bladeCls.getMethod("enter", ctxEnum);
        Method exit = bladeCls.getMethod("exit");
        Method supports = bladeCls.getMethod("supportsStaticLighting");
        Object cGui = enumConst(ctxEnum, "GUI");
        Object cGround = enumConst(ctxEnum, "GROUND");

        // First call trips circuit breaker, logs via OptimizationWarnings, and falls through to original CONTEXTS!
        enter.invoke(null, cGround);
        check(!(Boolean) compatCls.getMethod("isEnabled").invoke(null),
                "Circuit breaker must disable BelatedGiftBladeContextCompat on runtime fault");
        check(hasWarning("belatedGiftFastContext"),
                "OptimizationWarnings must record belatedGiftFastContext fallback");
        check(!(Boolean) supports.invoke(null),
                "Fallback to original BladeRenderContext must return false for GROUND");
        enter.invoke(null, cGui);
        check((Boolean) supports.invoke(null),
                "Fallback to original BladeRenderContext must return true for GUI");
        exit.invoke(null);
        check(!(Boolean) supports.invoke(null),
                "Fallback pop must reveal GROUND (false)");
        exit.invoke(null);
        check((Boolean) supports.invoke(null),
                "Fallback pop to empty must return true");

        System.out.println("  [OK] BelatedGiftBladeContextCompat circuit-breaker fallback to untouched original CONTEXTS");
    }

    private static void testTerrainMainPassParityAndSlowPaths() throws Exception {
        ClassLoader cl = BelatedGiftAndTerrainMainPassSmokeTest.class.getClassLoader();
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(cl);
        Method matches = Class.forName("io.github.stannummc.stannum.engine.terrain.TerrainQueuePatcher")
                .getDeclaredMethod("matches", BytecodeProbe.class);
        matches.setAccessible(true);
        check((Boolean) matches.invoke(null, probe), "TerrainQueuePatcher.matches must pass on Embeddium 0.3.31");

        // Load vanilla unmodified Embeddium QueueImpl + OcclusionCuller for bit-exact reference comparison
        ClassNode vanillaQueueNode = readClass("me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue$QueueImpl");
        ClassNode vanillaCullerNode = readClass("me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller");
        FixtureLoader vanillaLoader = new FixtureLoader();
        Class<?> vanillaQueueCls = vanillaLoader.define(vanillaQueueNode);
        Class<?> vanillaCullerCls = vanillaLoader.define(vanillaCullerNode);

        // Load patched QueueImpl + merged TerrainWriteQueueMixin + patched OcclusionCuller
        ClassNode patchedQueueNode = readClass("me.jellysquid.mods.sodium.client.util.collections.DoubleBufferedQueue$QueueImpl");
        ClassNode patchedCullerNode = readClass("me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller");
        check(invokePatcher("patchQueue", patchedQueueNode), "patchQueue must succeed");
        check(invokePatcher("patchCuller", patchedCullerNode), "patchCuller must succeed");
        check(!invokePatcher("patchQueue", patchedQueueNode), "patchQueue must be idempotent");
        check(!invokePatcher("patchCuller", patchedCullerNode), "patchCuller must be idempotent");
        mergeFastQueueMethods(patchedQueueNode);

        FixtureLoader patchedLoader = new FixtureLoader();
        Class<?> patchedQueueCls = patchedLoader.define(patchedQueueNode);
        Class<?> patchedCullerCls = patchedLoader.define(patchedCullerNode);

        // 1. Exhaustive 6x6x6 (216-section) 3D BFS parity test across multiple frames & random outgoing masks
        final int N = 6;
        RenderSection[][][] gridV = build3dGrid(N);
        RenderSection[][][] gridP = build3dGrid(N);
        Random rng = new Random(0xC0FFEE42L);
        int[] masks = new int[N * N * N];
        for (int i = 0; i < masks.length; i++) {
            masks[i] = rng.nextInt(64);
        }

        Method visitV = vanillaCullerCls.getDeclaredMethod(
                "visitNeighbors", WriteQueue.class, RenderSection.class, int.class, int.class);
        visitV.setAccessible(true);
        Method visitP = patchedCullerCls.getDeclaredMethod(
                "visitNeighbors", WriteQueue.class, RenderSection.class, int.class, int.class);
        visitP.setAccessible(true);

        Constructor<?> qCtorV = vanillaQueueCls.getDeclaredConstructor(int.class);
        qCtorV.setAccessible(true);
        Constructor<?> qCtorP = patchedQueueCls.getDeclaredConstructor(int.class);
        qCtorP.setAccessible(true);

        for (int frame = 1; frame <= 4; frame++) {
            int initCap = (frame == 1) ? 4 : 64; // Exercise both slow-path growth and fast-path batching!
            WriteQueue<Object> qV = castQueue(qCtorV.newInstance(initCap));
            WriteQueue<Object> qP = castQueue(qCtorP.newInstance(initCap));
            List<Integer> orderV = runGridBfs(visitV, qV, gridV, masks, frame);
            List<Integer> orderP = runGridBfs(visitP, qP, gridP, masks, frame);
            check(orderV.equals(orderP) && !orderV.isEmpty(),
                    "Main-pass BFS traversal order mismatch on frame " + frame);

            for (int x = 0; x < N; x++) {
                for (int y = 0; y < N; y++) {
                    for (int z = 0; z < N; z++) {
                        RenderSection sv = gridV[x][y][z];
                        RenderSection sp = gridP[x][y][z];
                        check(sv.getLastVisibleFrame() == sp.getLastVisibleFrame(),
                                "lastVisibleFrame mismatch at (" + x + "," + y + "," + z + ")");
                        check(sv.getIncomingDirections() == sp.getIncomingDirections(),
                                "incomingDirections mismatch at (" + x + "," + y + "," + z + "): expected "
                                        + sv.getIncomingDirections() + " got " + sp.getIncomingDirections());
                    }
                }
            }
        }

        // 2. Slow-path capacity=1 with 1 neighbor must NOT over-reserve 6 entries under trackIncoming=true!
        Field elemsField = patchedQueueCls.getDeclaredField("elements");
        elemsField.setAccessible(true);
        WriteQueue<Object> cap1 = castQueue(qCtorP.newInstance(1));
        RenderSection c1 = new RenderSection(null, 0, 0, 0);
        RenderSection n1 = new RenderSection(null, 0, 1, 0);
        c1.setAdjacentNode(1, n1);
        visitP.invoke(null, cap1, c1, 2, 50);
        check(((Object[]) elemsField.get(cap1)).length == 1,
                "Main-pass slow path must not over-reserve when 1 neighbor fits in capacity 1");
        check(n1.getLastVisibleFrame() == 50 && n1.getIncomingDirections() == 1,
                "Main-pass slow path single neighbor incoming bit must be 1");

        // 3. Slow-path straddling boundary (cap=8, writeIndex=5 -> 5+6>8) with all 6 neighbors (exact order & opposite bits)
        WriteQueue<Object> boundaryQ = castQueue(qCtorP.newInstance(8));
        RenderSection[] prefix = new RenderSection[5];
        for (int i = 0; i < 5; i++) {
            prefix[i] = new RenderSection(null, 100 + i, 0, 0);
            boundaryQ.enqueue(prefix[i]);
        }
        RenderSection hub = new RenderSection(null, 0, 0, 0);
        RenderSection[] dirs = new RenderSection[6];
        int[] expOpp = { 2, 1, 8, 4, 32, 16 };
        for (int d = 0; d < 6; d++) {
            dirs[d] = new RenderSection(null, d, 2, 0);
            hub.setAdjacentNode(d, dirs[d]);
        }
        visitP.invoke(null, boundaryQ, hub, 63, 60);
        ReadQueue<?> rq = (ReadQueue<?>) boundaryQ;
        for (int i = 0; i < 5; i++) {
            check(rq.dequeue() == prefix[i], "Boundary slow path corrupted pre-existing prefix entry " + i);
        }
        for (int d = 0; d < 6; d++) {
            check(rq.dequeue() == dirs[d], "Boundary slow path order mismatch at direction " + d);
            check(dirs[d].getIncomingDirections() == expOpp[d],
                    "Opposite direction bit mismatch for dir " + d + ": expected " + expOpp[d]
                            + " got " + dirs[d].getIncomingDirections());
        }
        check(rq.dequeue() == null, "Queue must be empty after draining");

        System.out.println("  [OK] Embeddium fallback enqueue (216-node BFS parity and queue growth)");
    }

    private static void testTerrainMainPassEnqueueOrdering() throws Exception {
        ClassNode cullerNode = readClass("me.jellysquid.mods.sodium.client.render.chunk.occlusion.OcclusionCuller");
        check(invokePatcher("patchCuller", cullerNode), "patchCuller must succeed");
        Class<?> cullerCls = new FixtureLoader().define(cullerNode);
        Method visitNeighbors = cullerCls.getDeclaredMethod(
                "visitNeighbors", WriteQueue.class, RenderSection.class, int.class, int.class);
        visitNeighbors.setAccessible(true);

        RenderSection hub = new RenderSection(null, 0, 0, 0);
        RenderSection up = new RenderSection(null, 0, 1, 0);
        hub.setAdjacentNode(1, up);
        AtomicBoolean queued = new AtomicBoolean();
        WriteQueue<RenderSection> observingQueue = new WriteQueue<>() {
            @Override public void ensureCapacity(int capacity) {}
            @Override public void enqueue(RenderSection section) {
                check(section == up && section.getIncomingDirections() == 0,
                        "Upstream enqueue must run before OR-ing the incoming direction");
                queued.set(true);
            }
        };
        visitNeighbors.invoke(null, observingQueue, hub, 63, 99);
        check(queued.get() && up.getIncomingDirections() == 1, "Upstream must set the direction after enqueue");
    }

    private static RenderSection[][][] build3dGrid(int n) {
        RenderSection[][][] grid = new RenderSection[n][n][n];
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                for (int z = 0; z < n; z++) {
                    grid[x][y][z] = new RenderSection(null, x, y, z);
                }
            }
        }
        for (int x = 0; x < n; x++) {
            for (int y = 0; y < n; y++) {
                for (int z = 0; z < n; z++) {
                    RenderSection s = grid[x][y][z];
                    if (y > 0) s.setAdjacentNode(0, grid[x][y - 1][z]);
                    if (y + 1 < n) s.setAdjacentNode(1, grid[x][y + 1][z]);
                    if (z > 0) s.setAdjacentNode(2, grid[x][y][z - 1]);
                    if (z + 1 < n) s.setAdjacentNode(3, grid[x][y][z + 1]);
                    if (x > 0) s.setAdjacentNode(4, grid[x - 1][y][z]);
                    if (x + 1 < n) s.setAdjacentNode(5, grid[x + 1][y][z]);
                }
            }
        }
        return grid;
    }

    private static List<Integer> runGridBfs(
            Method visitNeighbors, WriteQueue<Object> queue, RenderSection[][][] grid, int[] masks, int frame)
            throws Exception {
        int n = grid.length;
        RenderSection root = grid[n / 2][n / 2][n / 2];
        root.setLastVisibleFrame(frame);
        root.setIncomingDirections(0);
        queue.enqueue(root);

        List<Integer> order = new ArrayList<>();
        ReadQueue<?> read = (ReadQueue<?>) queue;
        for (Object obj; (obj = read.dequeue()) != null; ) {
            RenderSection s = (RenderSection) obj;
            int id = (s.getChunkX() * n + s.getChunkY()) * n + s.getChunkZ();
            order.add(id);
            visitNeighbors.invoke(null, queue, s, masks[id], frame);
        }
        return order;
    }

    private static byte[] loadRealBladeRenderContextBytes() throws Exception {
        String resource = BLADE_CONTEXT_INTERNAL + ".class";
        try (InputStream in = BelatedGiftAndTerrainMainPassSmokeTest.class.getClassLoader().getResourceAsStream(resource)) {
            if (in != null) {
                return in.readAllBytes();
            }
        }
        Path jarPath = TestPaths.mods().resolve("a_belated_gift-1.0.2.2-ciallo.jar");
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry entry = jar.getJarEntry(resource);
            if (entry == null) throw new AssertionError("Missing " + resource + " in " + jarPath);
            try (InputStream in = jar.getInputStream(entry)) {
                return in.readAllBytes();
            }
        }
    }

    private static Class<?> defineBelatedCompatClasses(FixtureLoader loader) throws Exception {
        Class<?> compat = loader.define(readClass("io.github.stannummc.stannum.compat.BelatedGiftBladeContextCompat"));
        loader.define(readClass("io.github.stannummc.stannum.compat.BelatedGiftBladeContextCompat$Ordinals"));
        loader.define(readClass("io.github.stannummc.stannum.compat.BelatedGiftBladeContextCompat$ContextStack"));
        return compat;
    }

    /**
     * Defines a real {@code java.lang.Enum} stub for {@code net.minecraft.world.item.ItemDisplayContext}
     * inside {@link FixtureLoader} so offline tests never pull {@code ExtraCodecs}/{@code authlib}.
     */
    private static Class<?> defineStubItemDisplayContextEnum(FixtureLoader loader) {
        String[] names = {
                "NONE", "THIRD_PERSON_LEFT_HAND", "THIRD_PERSON_RIGHT_HAND",
                "FIRST_PERSON_LEFT_HAND", "FIRST_PERSON_RIGHT_HAND",
                "HEAD", "GUI", "GROUND", "FIXED", "CUSTOM_MODDED"
        };
        String desc = "L" + DISPLAY_CONTEXT_INTERNAL + ";";
        ClassNode node = new ClassNode();
        node.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM | Opcodes.ACC_SUPER,
                DISPLAY_CONTEXT_INTERNAL, "Ljava/lang/Enum<" + desc + ">;", "java/lang/Enum", null);
        for (String name : names) {
            node.fields.add(new FieldNode(
                    Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM,
                    name, desc, null, null));
        }
        node.fields.add(new FieldNode(
                Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                "$VALUES", "[" + desc, null, null));

        MethodNode ctor = new MethodNode(Opcodes.ACC_PRIVATE, "<init>", "(Ljava/lang/String;I)V", null, null);
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ctor.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        ctor.instructions.add(new VarInsnNode(Opcodes.ILOAD, 2));
        ctor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/Enum", "<init>",
                "(Ljava/lang/String;I)V", false));
        ctor.instructions.add(new InsnNode(Opcodes.RETURN));
        ctor.maxStack = 3;
        ctor.maxLocals = 3;
        node.methods.add(ctor);

        MethodNode clinit = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.instructions.add(new IntInsnNode(Opcodes.BIPUSH, names.length));
        clinit.instructions.add(new TypeInsnNode(Opcodes.ANEWARRAY, DISPLAY_CONTEXT_INTERNAL));
        for (int i = 0; i < names.length; i++) {
            clinit.instructions.add(new InsnNode(Opcodes.DUP));
            clinit.instructions.add(new IntInsnNode(Opcodes.BIPUSH, i));
            clinit.instructions.add(new TypeInsnNode(Opcodes.NEW, DISPLAY_CONTEXT_INTERNAL));
            clinit.instructions.add(new InsnNode(Opcodes.DUP));
            clinit.instructions.add(new LdcInsnNode(names[i]));
            clinit.instructions.add(new IntInsnNode(Opcodes.BIPUSH, i));
            clinit.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, DISPLAY_CONTEXT_INTERNAL,
                    "<init>", "(Ljava/lang/String;I)V", false));
            clinit.instructions.add(new InsnNode(Opcodes.DUP));
            clinit.instructions.add(new FieldInsnNode(Opcodes.PUTSTATIC, DISPLAY_CONTEXT_INTERNAL, names[i], desc));
            clinit.instructions.add(new InsnNode(Opcodes.AASTORE));
        }
        clinit.instructions.add(new FieldInsnNode(Opcodes.PUTSTATIC, DISPLAY_CONTEXT_INTERNAL, "$VALUES", "[" + desc));
        clinit.instructions.add(new InsnNode(Opcodes.RETURN));
        clinit.maxStack = 8;
        clinit.maxLocals = 0;
        node.methods.add(clinit);

        return loader.define(node);
    }

    /**
     * Generates a direct-call stress driver inside {@link FixtureLoader} so HotSpot C2 compiles
     * direct {@code INVOKESTATIC BladeRenderContext.{enter,supportsStaticLighting,exit}} calls.
     */
    private static Class<?> defineBladeDeoptDriver(FixtureLoader loader, Class<?> ctxEnum) {
        String driverInternal = "io/github/stannummc/stannum/compat/StannumBladeDeoptDriver";
        String ctxDesc = "L" + DISPLAY_CONTEXT_INTERNAL + ";";
        ClassNode node = new ClassNode();
        node.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, driverInternal, null, "java/lang/Object", null);

        // public static int runStress(Object[] phase2)
        MethodNode m = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "runStress", "([Ljava/lang/Object;)I", null, null);
        // locals: 0=phase2, 1=trueCount, 2=i, 3=fpRight
        org.objectweb.asm.tree.LabelNode loop1 = new org.objectweb.asm.tree.LabelNode();
        org.objectweb.asm.tree.LabelNode end1 = new org.objectweb.asm.tree.LabelNode();
        org.objectweb.asm.tree.LabelNode loop2 = new org.objectweb.asm.tree.LabelNode();
        org.objectweb.asm.tree.LabelNode end2 = new org.objectweb.asm.tree.LabelNode();
        org.objectweb.asm.tree.LabelNode loop3 = new org.objectweb.asm.tree.LabelNode();
        org.objectweb.asm.tree.LabelNode end3 = new org.objectweb.asm.tree.LabelNode();

        InsnList ins = m.instructions;
        ins.add(new InsnNode(Opcodes.ICONST_0));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 1)); // trueCount = 0
        ins.add(new FieldInsnNode(Opcodes.GETSTATIC, DISPLAY_CONTEXT_INTERNAL, "FIRST_PERSON_RIGHT_HAND", ctxDesc));
        ins.add(new VarInsnNode(Opcodes.ASTORE, 3)); // fpRight

        // Phase 1: 150,000 monomorphic FIRST_PERSON_RIGHT_HAND
        ins.add(new InsnNode(Opcodes.ICONST_0));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 2));
        ins.add(loop1);
        ins.add(new VarInsnNode(Opcodes.ILOAD, 2));
        ins.add(new LdcInsnNode(150_000));
        ins.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IF_ICMPGE, end1));
        ins.add(new VarInsnNode(Opcodes.ALOAD, 3));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "enter", "(" + ctxDesc + ")V", false));
        ins.add(new VarInsnNode(Opcodes.ILOAD, 1));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "supportsStaticLighting", "()Z", false));
        ins.add(new InsnNode(Opcodes.IADD));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 1));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "exit", "()V", false));
        ins.add(new org.objectweb.asm.tree.IincInsnNode(2, 1));
        ins.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.GOTO, loop1));
        ins.add(end1);

        // Phase 2: 70,000 alternating phase2[i % phase2.length] (incl. null, GUI, FIXED, FIRST_PERSON, THIRD_PERSON, GROUND, CUSTOM)
        ins.add(new InsnNode(Opcodes.ICONST_0));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 2));
        ins.add(loop2);
        ins.add(new VarInsnNode(Opcodes.ILOAD, 2));
        ins.add(new LdcInsnNode(70_000));
        ins.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IF_ICMPGE, end2));
        ins.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ins.add(new VarInsnNode(Opcodes.ILOAD, 2));
        ins.add(new VarInsnNode(Opcodes.ALOAD, 0));
        ins.add(new InsnNode(Opcodes.ARRAYLENGTH));
        ins.add(new InsnNode(Opcodes.IREM));
        ins.add(new InsnNode(Opcodes.AALOAD));
        ins.add(new TypeInsnNode(Opcodes.CHECKCAST, DISPLAY_CONTEXT_INTERNAL));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "enter", "(" + ctxDesc + ")V", false));
        ins.add(new VarInsnNode(Opcodes.ILOAD, 1));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "supportsStaticLighting", "()Z", false));
        ins.add(new InsnNode(Opcodes.IADD));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 1));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "exit", "()V", false));
        ins.add(new org.objectweb.asm.tree.IincInsnNode(2, 1));
        ins.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.GOTO, loop2));
        ins.add(end2);

        // Phase 3: 10,000 empty-stack supportsStaticLighting() calls
        ins.add(new InsnNode(Opcodes.ICONST_0));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 2));
        ins.add(loop3);
        ins.add(new VarInsnNode(Opcodes.ILOAD, 2));
        ins.add(new LdcInsnNode(10_000));
        ins.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.IF_ICMPGE, end3));
        ins.add(new VarInsnNode(Opcodes.ILOAD, 1));
        ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, BLADE_CONTEXT_INTERNAL, "supportsStaticLighting", "()Z", false));
        ins.add(new InsnNode(Opcodes.IADD));
        ins.add(new VarInsnNode(Opcodes.ISTORE, 1));
        ins.add(new org.objectweb.asm.tree.IincInsnNode(2, 1));
        ins.add(new org.objectweb.asm.tree.JumpInsnNode(Opcodes.GOTO, loop3));
        ins.add(end3);

        ins.add(new VarInsnNode(Opcodes.ILOAD, 1));
        ins.add(new InsnNode(Opcodes.IRETURN));
        m.maxStack = 4;
        m.maxLocals = 4;
        node.methods.add(m);
        return loader.define(node);
    }

    private static Object enumConst(Class<?> enumCls, String name) throws Exception {
        return enumCls.getField(name).get(null);
    }

    private static boolean invokePatcher(String methodName, ClassNode target) throws Exception {
        Method m = Class.forName("io.github.stannummc.stannum.engine.terrain.TerrainQueuePatcher")
                .getDeclaredMethod(methodName, ClassNode.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(null, target);
    }

    private static void mergeFastQueueMethods(ClassNode queueNode) throws Exception {
        ClassNode mixinNode = readClass("io.github.stannummc.stannum.mixin.embeddium.TerrainWriteQueueMixin");
        queueNode.interfaces.add(TerrainFastQueue.class.getName().replace('.', '/'));
        for (FieldNode f : mixinNode.fields) {
            if (f.name.startsWith("stannum$")) {
                queueNode.fields.add(f);
            }
        }
        String mixinInternal = mixinNode.name;
        for (MethodNode m : mixinNode.methods) {
            if (!m.name.startsWith("stannum$")) {
                continue;
            }
            MethodNode copy = new MethodNode(m.access, m.name, m.desc, m.signature,
                    m.exceptions == null ? null : m.exceptions.toArray(new String[0]));
            m.accept(copy);
            for (AbstractInsnNode insn = copy.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof FieldInsnNode fi && mixinInternal.equals(fi.owner)) {
                    fi.owner = queueNode.name;
                } else if (insn instanceof MethodInsnNode mi && mixinInternal.equals(mi.owner)) {
                    mi.owner = queueNode.name;
                }
            }
            queueNode.methods.add(copy);
        }

    }

    @SuppressWarnings("unchecked")
    private static WriteQueue<Object> castQueue(Object q) {
        return (WriteQueue<Object>) q;
    }

    private static ClassNode toClassNode(byte[] bytes) {
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, 0);
        return node;
    }

    private static ClassNode readClass(String dotName) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = BelatedGiftAndTerrainMainPassSmokeTest.class.getClassLoader()
                .getResourceAsStream(dotName.replace('.', '/') + ".class")) {
            check(in != null, "Missing class resource: " + dotName);
            new ClassReader(in).accept(node, 0);
        }
        return node;
    }

    private static MethodNode findMethod(ClassNode node, String name) {
        for (MethodNode m : node.methods) {
            if (name.equals(m.name)) {
                return m;
            }
        }
        return null;
    }

    private static boolean hasWarning(String optimization) {
        for (OptimizationWarnings.Notice notice : OptimizationWarnings.snapshot()) {
            if (optimization.equals(notice.optimization())) {
                return true;
            }
        }
        return false;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FixtureLoader extends ClassLoader {
        private final Map<String, Class<?>> defined = new HashMap<>();

        FixtureLoader() {
            super(BelatedGiftAndTerrainMainPassSmokeTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            Class<?> local = defined.get(name);
            if (local != null) {
                if (resolve) {
                    resolveClass(local);
                }
                return local;
            }
            return super.loadClass(name, resolve);
        }

        Class<?> define(ClassNode node) {
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
                @Override
                protected ClassLoader getClassLoader() {
                    return FixtureLoader.this;
                }
            };
            node.accept(writer);
            byte[] bytes = writer.toByteArray();
            String dotName = node.name.replace('/', '.');
            Class<?> cls = defineClass(dotName, bytes, 0, bytes.length);
            defined.put(dotName, cls);
            return cls;
        }
    }
}
