package io.github.stannummc.stannum.worldgen;

import io.github.stannummc.stannum.TestPaths;
import com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator;
import com.google.common.collect.ImmutableList;
import io.github.stannummc.stannum.compat.IronsSpellbooksModernCompat;
import io.github.stannummc.stannum.compat.alexscaves.AlexsCavesVoronoiCompat;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.redspace.ironsspellbooks.jei.AlchemistCauldronRecipeMaker;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import net.minecraftforge.fluids.FluidStack;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public final class ChunkAndWorldgenFastPathSmokeTest {
    private static final String DEFAULT_SLICE_D_DIR =
            TestPaths.fixtures().resolve("sliceD").toString();

    public static void main(String[] args) throws Exception {
        testNearChunkFastLaneAndTicketPartition();
        testVoronoiBitExactEquivalence5000();
        testBeardifierTriStateAndZeroBoxingPatcher();
        testYungsEnhancedBeardifierMethodHandles();
        testSurfaceRuleBiomeConditionPredicate();
        testRealSrgBytecodePatchers();
        testBytecodeProbeContractsAgainstRealJars();
        testModernFixWorldgenCompatAdapter();
        testIronsSpellbooksModernCauldronParity();
        System.out.println("PASS: ChunkAndWorldgenFastPathSmokeTest verified near-chunk fast-lane, "
                + "5,000+ Voronoi parity cases, Beardifier zero-boxing tri-state, SRG patchers, "
                + "ModernFix 5.21/5.28 adapter, Iron's Spells 3.16 cauldron parity, and BytecodeProbe contracts.");
    }

    private static void testNearChunkFastLaneAndTicketPartition() {
        var order = new NearChunkOrder();
        long player = chunkPos(10, -20);
        long farA = chunkPos(30, -20);
        long farB = chunkPos(10, 5);
        long ring3First = chunkPos(13, -17);
        long ring3Second = chunkPos(7, -23);
        long ring1 = chunkPos(11, -20);

        var farOnly = bucketOf(farA, farB, chunkPos(14, -20), ring3First);
        checkLong(order.findFastLaneNear(farOnly, player, 48, NearChunkOrder.FAST_LANE_RADIUS),
                ChunkWorkFocus.NO_PLAYER);
        checkLong(order.findFastLaneNear(farOnly, ChunkWorkFocus.NO_PLAYER, 48, NearChunkOrder.FAST_LANE_RADIUS),
                ChunkWorkFocus.NO_PLAYER);

        var mixed = bucketOf(farA, farB, ring3First, ring3Second);
        checkLong(order.findFastLaneNear(mixed, player, 48, 3), ring3First);

        var withRing1 = bucketOf(farA, ring3First, ring1, ring3Second);
        checkLong(order.findFastLaneNear(withRing1, player, 48, NearChunkOrder.FAST_LANE_RADIUS), ring1);

        // Player chunk itself is found in O(1) via containsKey even past lookahead=2.
        var deepPlayer = bucketOf(farA, farB, chunkPos(50, 50), chunkPos(60, 60), player);
        checkLong(order.findFastLaneNear(deepPlayer, player, 2, NearChunkOrder.FAST_LANE_RADIUS), player);

        SplittableRandom rng = new SplittableRandom(0x5EEDC0FFEE1234L);
        long[] scratch = new long[1024];
        for (int trial = 0; trial < 500; trial++) {
            int px = rng.nextInt(-500, 501);
            int pz = rng.nextInt(-500, 501);
            long focus = chunkPos(px, pz);
            int count = rng.nextInt(17, 450);
            LongOpenHashSet toUpdate = new LongOpenHashSet(count * 2);
            while (toUpdate.size() < count) {
                int cx = px + (rng.nextInt(10) < 3 ? rng.nextInt(-4, 5) : rng.nextInt(-40, 41));
                int cz = pz + (rng.nextInt(10) < 3 ? rng.nextInt(-4, 5) : rng.nextInt(-40, 41));
                toUpdate.add(chunkPos(cx, cz));
            }
            List<Long> originalFar = new ArrayList<>();
            var rawIt = toUpdate.iterator();
            while (rawIt.hasNext()) {
                long p = rawIt.nextLong();
                if (NearChunkOrder.distance(p, focus) > NearChunkOrder.TICKET_NEAR_RADIUS) {
                    originalFar.add(p);
                }
            }

            int written = NearChunkOrder.partitionNearFirst(
                    toUpdate, focus, NearChunkOrder.TICKET_NEAR_RADIUS, scratch);
            if (written != toUpdate.size()) {
                throw new AssertionError("Partition count mismatch: " + written + " vs " + toUpdate.size());
            }

            LongOpenHashSet seen = new LongOpenHashSet(written * 2);
            boolean seenFar = false;
            long prevNearDist = -1;
            int farIndex = 0;
            for (int i = 0; i < written; i++) {
                long p = scratch[i];
                if (!toUpdate.contains(p) || !seen.add(p)) {
                    throw new AssertionError("Corrupted or duplicate entry in partition output");
                }
                long d = NearChunkOrder.distance(p, focus);
                if (d <= NearChunkOrder.TICKET_NEAR_RADIUS) {
                    if (seenFar) {
                        throw new AssertionError("Near chunk placed after far chunk");
                    }
                    if (d < prevNearDist) {
                        throw new AssertionError("Near chunks not ordered by distance: " + prevNearDist + " -> " + d);
                    }
                    prevNearDist = d;
                } else {
                    seenFar = true;
                    checkLong(p, originalFar.get(farIndex++));
                }
            }
            if (farIndex != originalFar.size()) {
                throw new AssertionError("Far chunk count mismatch");
            }
        }
    }

    private static void testVoronoiBitExactEquivalence5000() throws Exception {
        Field f2d = VoronoiGenerator.class.getDeclaredField("RandVecs2D");
        f2d.setAccessible(true);
        double[] randVecs2D = (double[]) f2d.get(null);

        Field f3d = VoronoiGenerator.class.getDeclaredField("RandVecs3D");
        f3d.setAccessible(true);
        double[] randVecs3D = (double[]) f3d.get(null);

        VoronoiGenerator.DistanceType[] types = VoronoiGenerator.DistanceType.values();
        double[] offsets = {0.0D, 0.35D, 0.75D, 1.0D, 1.35D};
        SplittableRandom rng = new SplittableRandom(0xA1E3CA7E5000L);

        // 5,000 random 2D inputs across all distance types, seeds, offsets, and rounding boundaries.
        for (int i = 0; i < 5000; i++) {
            long seed = rng.nextLong();
            double offset = offsets[i % offsets.length];
            VoronoiGenerator.DistanceType distType = types[i % types.length];
            double x = (i % 25 == 0) ? (rng.nextInt(-200, 200) + 0.5D) : rng.nextDouble(-50000.0D, 50000.0D);
            double z = (i % 25 == 0) ? (rng.nextInt(-200, 200) - 0.5D) : rng.nextDouble(-50000.0D, 50000.0D);

            VoronoiGenerator ref = new VoronoiGenerator(seed);
            ref.setOffsetAmount(offset);
            ref.setDistanceType(distType);
            VoronoiGenerator.VoronoiInfo expected = ref.get2(x, z);
            VoronoiGenerator.VoronoiInfo actual = AlexsCavesVoronoiCompat.get2(
                    seed, offset, distType, randVecs2D, x, z);
            assertVoronoiBitExact(expected, actual);

            double threshold = expected.distance() + (i % 2 == 0 ? 1.0e-6D : 0.0D);
            VoronoiGenerator.VoronoiInfo filtered = AlexsCavesVoronoiCompat.get2Filtered(
                    seed, offset, distType, randVecs2D, x, z, threshold);
            if (expected.distance() < threshold) {
                assertVoronoiBitExact(expected, filtered);
            } else if (filtered != null) {
                throw new AssertionError("Expected null when distance >= threshold");
            }
        }

        // 1,500 random 3D inputs across all distance types.
        for (int i = 0; i < 1500; i++) {
            long seed = rng.nextLong();
            double offset = offsets[i % offsets.length];
            VoronoiGenerator.DistanceType distType = types[i % types.length];
            double x = rng.nextDouble(-10000.0D, 10000.0D);
            double y = rng.nextDouble(-512.0D, 512.0D);
            double z = rng.nextDouble(-10000.0D, 10000.0D);

            VoronoiGenerator ref = new VoronoiGenerator(seed);
            ref.setOffsetAmount(offset);
            ref.setDistanceType(distType);
            VoronoiGenerator.VoronoiInfo expected = ref.get3(x, y, z);
            VoronoiGenerator.VoronoiInfo actual = AlexsCavesVoronoiCompat.get3(
                    seed, offset, distType, randVecs3D, x, y, z);
            assertVoronoiBitExact(expected, actual);
        }

        // Verify ThreadLocal 2D column cache hit (96 Y-quarts = 1 noise eval), null caching, and epoch reset.
        CountingPerlinNoise noiseX = new CountingPerlinNoise(0.73D);
        CountingPerlinNoise noiseZ = new CountingPerlinNoise(1.37D);
        AccessibleVoronoiGenerator gen = new AccessibleVoronoiGenerator(42L, 0.85D,
                VoronoiGenerator.DistanceType.euclidean, randVecs2D);

        for (int i = 0; i < 200; i++) {
            int qx = (i % 20) * 16 - 160;
            int qz = (i / 20) * 16 - 80;
            long seed = 98765432123456789L;
            double sep = 250.0D;
            double size = 75.0D;
            double widthRand = 0.25D;

            int callsBefore = noiseX.calls;
            VoronoiGenerator.VoronoiInfo first = AlexsCavesVoronoiCompat.getRareBiomeInfoCached(
                    seed, qx, qz, sep, size, widthRand, noiseX, noiseZ, gen);
            if (noiseX.calls != callsBefore + 1) {
                throw new AssertionError("Expected 1 noise evaluation on cache miss");
            }
            for (int qy = 0; qy < 95; qy++) {
                VoronoiGenerator.VoronoiInfo repeat = AlexsCavesVoronoiCompat.getRareBiomeInfoCached(
                        seed, qx, qz, sep, size, widthRand, noiseX, noiseZ, gen);
                if (repeat != first) {
                    throw new AssertionError("Expected identical cached instance across column Y-quarts");
                }
            }
            if (noiseX.calls != callsBefore + 1) {
                throw new AssertionError("Expected 0 additional noise evaluations across 95 column cache hits");
            }

            VoronoiGenerator refGen = new VoronoiGenerator(seed);
            refGen.setOffsetAmount(0.85D);
            double sx = (double) qx / sep;
            double sz = (double) qz / sep;
            double ox = widthRand * noiseX.samplePure(sx, sz);
            double oz = widthRand * noiseZ.samplePure(sx, sz);
            VoronoiGenerator.VoronoiInfo raw = refGen.get2(sx + ox, sz + oz);
            VoronoiGenerator.VoronoiInfo expected = raw.distance() < (size / sep) ? raw : null;
            if (expected == null) {
                if (first != null) {
                    throw new AssertionError("Expected cached null");
                }
            } else {
                assertVoronoiBitExact(expected, first);
            }
        }

        // Changing biomeSize to 1e9 forces non-null after cached null on same (seed, qx, qz).
        VoronoiGenerator.VoronoiInfo afterConfigChange = AlexsCavesVoronoiCompat.getRareBiomeInfoCached(
                98765432123456789L, 0, 0, 250.0D, 1.0e9D, 0.25D, noiseX, noiseZ, gen);
        if (afterConfigChange == null) {
            throw new AssertionError("Config change failed to invalidate QuadCache epoch");
        }
    }

    private static void testBeardifierTriStateAndZeroBoxingPatcher() throws Exception {
        ObjectListIterator<String> emptyA = new ObjectArrayList<String>().iterator();
        ObjectListIterator<String> emptyB = new ObjectArrayList<String>().iterator();
        ObjectArrayList<String> nonEmptyList = new ObjectArrayList<>();
        nonEmptyList.add("piece");
        ObjectListIterator<String> nonEmptyIt = nonEmptyList.iterator();

        if (!BeardifierEmptyCheck.resolveEmptyState(new Object(), emptyA, emptyB)) {
            throw new AssertionError("Expected empty state when both iterators are empty");
        }
        if (BeardifierEmptyCheck.resolveEmptyState(new Object(), nonEmptyIt, emptyB)) {
            throw new AssertionError("Expected non-empty state when pieceIterator has elements");
        }
        if (BeardifierEmptyCheck.resolveEmptyState(new Object(), emptyA, nonEmptyIt)) {
            throw new AssertionError("Expected non-empty state when junctionIterator has elements");
        }
        var brokenProbe = new java.util.Iterator<Object>() {
            @Override
            public boolean hasNext() {
                throw new IllegalStateException("Test iterator probe failure");
            }

            @Override
            public Object next() {
                throw new AssertionError("The emptiness probe must not advance the iterator");
            }
        };
        if (BeardifierEmptyCheck.resolveEmptyState(new Object(), brokenProbe, emptyB)
                || io.github.stannummc.stannum.compat.OptimizationWarnings.snapshot().stream()
                .noneMatch(notice -> notice.optimization().equals("beardifierEmptyCheck"))) {
            throw new AssertionError("An unreadable iterator must leave full density evaluation available");
        }

        verifyPatchedBeardifierExecution(false);
        verifyPatchedBeardifierExecution(true);
    }

    private static void verifyPatchedBeardifierExecution(boolean expandFrames) throws Exception {
        byte[] originalBytes = readClassBytes(MockBeardifierTarget.class.getName());
        ClassNode node = new ClassNode();
        new ClassReader(originalBytes).accept(node, expandFrames ? ClassReader.EXPAND_FRAMES : 0);
        int patched = BeardifierBytecodePatcher.patchClassNode(
                node,
                "m_207386_",
                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"
        );
        if (patched != 1) {
            throw new AssertionError("Expected patchClassNode to return 1, got " + patched);
        }
        if (BeardifierBytecodePatcher.patchClassNode(
                node,
                "m_207386_",
                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"
        ) != 0) {
            throw new AssertionError("Expected second patchClassNode to skip");
        }

        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        byte[] patchedBytes = writer.toByteArray();

        Class<?> loaded = new IsolatedDefiner(ChunkAndWorldgenFastPathSmokeTest.class.getClassLoader())
                .define(MockBeardifierTarget.class.getName(), patchedBytes);
        Object instance = loaded.getConstructor(boolean.class).newInstance(true);
        var compute = loaded.getMethod("m_207386_", DensityFunction.FunctionContext.class);
        var resolveCount = loaded.getField("resolveCalls");
        var returnCallbackCount = loaded.getField("returnCallbackCalls");
        var setRigid = loaded.getMethod("setEnhancedRigidIterator", ObjectListIterator.class);

        DensityFunction.SinglePointContext ctx = new DensityFunction.SinglePointContext(4, 64, 8);
        for (int i = 0; i < 1000; i++) {
            double v = (double) compute.invoke(instance, ctx);
            if (Double.doubleToRawLongBits(v) != 0L) {
                throw new AssertionError("Expected 0.0D on empty Beardifier, got " + v);
            }
        }
        if (resolveCount.getInt(instance) != 1) {
            throw new AssertionError("Expected stannum$resolveIsEmpty called once, got "
                    + resolveCount.getInt(instance));
        }
        if (returnCallbackCount.getInt(instance) != 0) {
            throw new AssertionError("Expected 0 @At(RETURN) callback invocations on empty Beardifier, got "
                    + returnCallbackCount.getInt(instance));
        }

        loaded.getField("empty").setBoolean(instance, false);
        setRigid.invoke(instance, new ObjectArrayList<>().iterator());
        double nonZero = (double) compute.invoke(instance, ctx);
        if (Double.doubleToRawLongBits(nonZero) != Double.doubleToRawLongBits(12.5D)) {
            throw new AssertionError("Expected 12.5D on non-empty Beardifier, got " + nonZero);
        }
        if (returnCallbackCount.getInt(instance) != 1) {
            throw new AssertionError("Expected full compute + RETURN handler on non-empty Beardifier");
        }

        ClassNode unknownModNode = new ClassNode();
        new ClassReader(originalBytes).accept(unknownModNode, 0);
        for (MethodNode m : unknownModNode.methods) {
            if ("m_207386_".equals(m.name)) {
                m.instructions.insert(new MethodInsnNode(
                        Opcodes.INVOKESTATIC, unknownModNode.name, "handler$unknownMod$alterDensity", "()V", false));
            }
        }
        if (BeardifierBytecodePatcher.patchClassNode(
                unknownModNode,
                "m_207386_",
                "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"
        ) != 0) {
            throw new AssertionError("Expected unknown third-party handler on Beardifier to skip patching");
        }
    }

    private static void testYungsEnhancedBeardifierMethodHandles() throws Exception {
        ClassLoader cl = ChunkAndWorldgenFastPathSmokeTest.class.getClassLoader();
        Class<?> yungsData;
        try {
            yungsData = Class.forName(BeardifierEmptyCheck.YUNGS_ENHANCED_DATA_CLASS, false, cl);
        } catch (ClassNotFoundException absent) {
            return;
        }
        String implName = "io.github.stannummc.stannum.worldgen.GeneratedYungsDataImpl";
        String internal = implName.replace('.', '/');
        String iface = yungsData.getName().replace('.', '/');
        String iterDesc = "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;";

        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, internal, null, "java/lang/Object", new String[]{iface});
        cw.visitField(Opcodes.ACC_PUBLIC, "rigid", iterDesc, null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "junction", iterDesc, null, null).visitEnd();

        var init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        emitGetter(cw, internal, "getEnhancedRigidIterator", "rigid", iterDesc);
        emitSetter(cw, internal, "setEnhancedRigidIterator", "rigid", iterDesc);
        emitGetter(cw, internal, "getEnhancedJunctionIterator", "junction", iterDesc);
        emitSetter(cw, internal, "setEnhancedJunctionIterator", "junction", iterDesc);
        cw.visitEnd();

        Class<?> implClass = new IsolatedDefiner(cl).define(implName, cw.toByteArray());
        Object impl = implClass.getConstructor().newInstance();
        ObjectListIterator<Object> empty = new ObjectArrayList<>().iterator();
        ObjectArrayList<Object> one = new ObjectArrayList<>();
        one.add("yungs_piece");

        if (!BeardifierEmptyCheck.resolveEmptyState(impl, empty, empty)) {
            throw new AssertionError("Expected empty when Yungs iterators are null");
        }
        implClass.getField("rigid").set(impl, empty);
        implClass.getField("junction").set(impl, empty);
        if (!BeardifierEmptyCheck.resolveEmptyState(impl, empty, empty)) {
            throw new AssertionError("Expected empty when Yungs iterators are empty");
        }
        implClass.getField("junction").set(impl, one.iterator());
        if (BeardifierEmptyCheck.resolveEmptyState(impl, empty, empty)) {
            throw new AssertionError("Expected non-empty when Yungs junction iterator has items");
        }
    }

    private static void emitGetter(ClassWriter cw, String owner, String methodName, String fieldName, String desc) {
        var mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "()" + desc, null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitFieldInsn(Opcodes.GETFIELD, owner, fieldName, desc);
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    private static void emitSetter(ClassWriter cw, String owner, String methodName, String fieldName, String desc) {
        var mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, "(" + desc + ")V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitVarInsn(Opcodes.ALOAD, 1);
        mv.visitFieldInsn(Opcodes.PUTFIELD, owner, fieldName, desc);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    private static void testSurfaceRuleBiomeConditionPredicate() throws Exception {
        var ctor = ResourceKey.class.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome> plains = (ResourceKey<Biome>) ctor.newInstance(null, null);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome> jaggedPeaks = (ResourceKey<Biome>) ctor.newInstance(null, null);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome> frozenPeaks = (ResourceKey<Biome>) ctor.newInstance(null, null);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome> stonyPeaks = (ResourceKey<Biome>) ctor.newInstance(null, null);
        @SuppressWarnings("unchecked")
        ResourceKey<Biome> grove = (ResourceKey<Biome>) ctor.newInstance(null, null);

        Predicate<ResourceKey<Biome>> rawEmpty = SurfaceRuleBiomeConditionHelper.createPredicate(List.of());
        if (rawEmpty.test(plains)) {
            throw new AssertionError("Empty biome predicate matched");
        }
        assertThrowsNpe(() -> rawEmpty.test(null));

        Predicate<ResourceKey<Biome>> rawOne = SurfaceRuleBiomeConditionHelper.createPredicate(List.of(jaggedPeaks));
        if (!rawOne.test(jaggedPeaks) || rawOne.test(plains)) {
            throw new AssertionError("Single-biome predicate mismatch");
        }
        assertThrowsNpe(() -> rawOne.test(null));

        Predicate<ResourceKey<Biome>> rawTwo = SurfaceRuleBiomeConditionHelper.createPredicate(
                List.of(jaggedPeaks, frozenPeaks, jaggedPeaks));
        if (!rawTwo.test(jaggedPeaks) || !rawTwo.test(frozenPeaks) || rawTwo.test(grove)) {
            throw new AssertionError("Two-biome predicate mismatch");
        }

        Predicate<ResourceKey<Biome>> rawMany = SurfaceRuleBiomeConditionHelper.createPredicate(
                List.of(jaggedPeaks, frozenPeaks, stonyPeaks, grove));
        if (!rawMany.test(stonyPeaks) || !rawMany.test(grove) || rawMany.test(plains)) {
            throw new AssertionError("Multi-biome ReferenceOpenHashSet predicate mismatch");
        }
        assertThrowsNpe(() -> rawMany.test(null));
    }

    private static void testRealSrgBytecodePatchers() throws Exception {
        ClassNode beardifier = loadSrgClassNode(BeardifierBytecodePatcher.BEARDIFIER_CLASS_NAME);
        beardifier.fields.add(new FieldNode(Opcodes.ACC_PUBLIC, BeardifierBytecodePatcher.STATE_FIELD, "B", null, null));
        MethodNode resolve = new MethodNode(Opcodes.ACC_PUBLIC, BeardifierBytecodePatcher.RESOLVE_METHOD, "()Z", null, null);
        resolve.instructions.add(new InsnNode(Opcodes.ICONST_1));
        resolve.instructions.add(new InsnNode(Opcodes.IRETURN));
        beardifier.methods.add(resolve);
        if (BeardifierBytecodePatcher.patchPostApply(BeardifierBytecodePatcher.BEARDIFIER_CLASS_NAME, beardifier) != 1) {
            throw new AssertionError("Failed to patch real SRG Beardifier ClassNode");
        }
        writeWithFrames(beardifier);

        ClassNode sourceNode = loadSrgClassNode(SurfaceRuleBiomeConditionHelper.SOURCE_CLASS);
        if (SurfaceRuleBiomeConditionHelper.patchPostApply(SurfaceRuleBiomeConditionHelper.SOURCE_CLASS, sourceNode) != 1) {
            throw new AssertionError("Failed to patch real SRG SurfaceRules$BiomeConditionSource");
        }
        writeWithFrames(sourceNode);

        ClassNode condNode = loadSrgClassNode(SurfaceRuleBiomeConditionHelper.CONDITION_CLASS);
        MethodNode eval = new MethodNode(Opcodes.ACC_PUBLIC,
                SurfaceRuleBiomeConditionHelper.EVAL_METHOD,
                SurfaceRuleBiomeConditionHelper.EVAL_DESC, null, null);
        eval.instructions.add(new InsnNode(Opcodes.ICONST_0));
        eval.instructions.add(new InsnNode(Opcodes.IRETURN));
        condNode.methods.add(eval);
        if (SurfaceRuleBiomeConditionHelper.patchPostApply(SurfaceRuleBiomeConditionHelper.CONDITION_CLASS, condNode) != 1) {
            throw new AssertionError("Failed to patch real SRG SurfaceRules$BiomeConditionSource$1BiomeCondition");
        }
        writeWithFrames(condNode);

        ClassNode noiseChunk = loadSrgClassNode(NoiseChunkWrapHelper.NOISE_CHUNK_CLASS);
        MethodNode wrapFast = new MethodNode(Opcodes.ACC_PUBLIC,
                NoiseChunkWrapHelper.FAST_WRAP_METHOD,
                NoiseChunkWrapHelper.WRAP_DESC, null, null);
        wrapFast.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        wrapFast.instructions.add(new InsnNode(Opcodes.ARETURN));
        noiseChunk.methods.add(wrapFast);
        if (NoiseChunkWrapHelper.patchPostApply(NoiseChunkWrapHelper.NOISE_CHUNK_CLASS, noiseChunk) != 1) {
            throw new AssertionError("Failed to patch real SRG NoiseChunk");
        }
        writeWithFrames(noiseChunk);
    }

    private static void testBytecodeProbeContractsAgainstRealJars() {
        BytecodeProbe p = BytecodeProbe.fromClassLoader(ChunkAndWorldgenFastPathSmokeTest.class.getClassLoader());

        assertTrue("nearChunkPriority group",
                p.hasField("net.minecraft.server.level.ChunkMap", "f_140133_",
                        "Lnet/minecraft/server/level/ServerLevel;")
                        && p.hasField("net.minecraft.server.level.ChunkMap", "f_140141_",
                        "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;")
                        && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_143145_",
                        "()Lnet/minecraft/server/level/DistanceManager;")
                        && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_140329_",
                        "(Lnet/minecraft/server/level/ServerPlayer;)Z")
                        && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_140421_", "()V")
                        && p.hasMethod("net.minecraft.server.level.ChunkMap", "m_140184_",
                        "(Lnet/minecraft/server/level/ServerPlayer;)V")
                        && p.hasField("net.minecraft.server.level.DistanceManager", "f_140766_",
                        "Lnet/minecraft/server/level/ChunkTaskPriorityQueueSorter;")
                        && p.hasField("net.minecraft.server.level.DistanceManager$PlayerTicketTracker",
                        "f_140904_", "Lnet/minecraft/server/level/DistanceManager;")
                        && p.methodCallsOnce("net.minecraft.server.level.DistanceManager$PlayerTicketTracker",
                        "m_6410_", "()V",
                        "it/unimi/dsi/fastutil/longs/LongSet", "iterator",
                        "()Lit/unimi/dsi/fastutil/longs/LongIterator;")
                        && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueueSorter",
                        "f_140550_", "Ljava/util/Map;")
                        && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "f_140509_", "Ljava/util/List;")
                        && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "f_140510_", "I")
                        && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "f_140512_", "Lit/unimi/dsi/fastutil/longs/LongSet;")
                        && p.hasField("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "f_140513_", "I")
                        && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "m_201908_", "()Z")
                        && p.hasMethod("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "m_140527_", "(JLjava/util/Optional;)Lcom/mojang/datafixers/util/Either;")
                        && p.methodCallsOnce("net.minecraft.server.level.ChunkTaskPriorityQueue",
                        "m_140518_", "()Ljava/util/stream/Stream;",
                        "it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap", "firstLongKey", "()J"));

        assertTrue("BeardifierFastMixin",
                p.hasField("net.minecraft.world.level.levelgen.Beardifier", "f_158065_",
                        "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;")
                        && p.hasField("net.minecraft.world.level.levelgen.Beardifier", "f_158066_",
                        "Lit/unimi/dsi/fastutil/objects/ObjectListIterator;")
                        && p.hasMethod("net.minecraft.world.level.levelgen.Beardifier", "m_207386_",
                        "(Lnet/minecraft/world/level/levelgen/DensityFunction$FunctionContext;)D"));

        assertTrue("WorldGenRegionBiomeMixin",
                !p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_203495_",
                        "(III)Lnet/minecraft/core/Holder;")
                        && p.hasMethod("net.minecraft.world.level.LevelReader", "m_203495_",
                        "(III)Lnet/minecraft/core/Holder;")
                        && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_6522_",
                        "(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)"
                                + "Lnet/minecraft/world/level/chunk/ChunkAccess;")
                        && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_203675_",
                        "(III)Lnet/minecraft/core/Holder;"));

        assertTrue("SurfaceRuleBiomeConditionMixin",
                p.hasField("net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
                        "f_204618_", "Ljava/util/function/Predicate;")
                        && p.methodCallsOnce("net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource",
                        "<init>", "(Ljava/util/List;)V",
                        "java/util/Set", "copyOf", "(Ljava/util/Collection;)Ljava/util/Set;")
                        && p.methodCallsOnce(
                        "net.minecraft.world.level.levelgen.SurfaceRules$BiomeConditionSource$1BiomeCondition",
                        "m_183479_", "()Z",
                        "net/minecraft/core/Holder", "m_203425_", "(Ljava/util/function/Predicate;)Z"));

        assertTrue("FoliagePlacerFastMixin",
                p.hasMethod("net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer",
                        "m_272253_",
                        "(Lnet/minecraft/world/level/LevelSimulatedReader;"
                                + "Lnet/minecraft/world/level/levelgen/feature/foliageplacers/FoliagePlacer$FoliageSetter;"
                                + "Lnet/minecraft/util/RandomSource;"
                                + "Lnet/minecraft/world/level/levelgen/feature/configurations/TreeConfiguration;"
                                + "Lnet/minecraft/core/BlockPos;)Z")
                        && p.hasMethod("net.minecraft.server.level.WorldGenRegion", "m_8055_",
                        "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
                        && p.hasField("net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration",
                        "f_161213_",
                        "Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;"));

        assertTrue("TreeFeatureFastMixin",
                p.methodCallsOnce("net.minecraft.world.level.levelgen.feature.TreeFeature",
                        "m_225251_",
                        "(Lnet/minecraft/world/level/LevelAccessor;"
                                + "Lnet/minecraft/world/level/levelgen/structure/BoundingBox;"
                                + "Ljava/util/Set;Ljava/util/Set;Ljava/util/Set;)"
                                + "Lnet/minecraft/world/phys/shapes/DiscreteVoxelShape;",
                        "net/minecraft/core/Direction", "values", "()[Lnet/minecraft/core/Direction;"));

        assertTrue("NoiseChunkWrapMixin",
                !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p)
                        && p.hasField("net.minecraft.world.level.levelgen.NoiseChunk",
                        "f_209161_", "Ljava/util/Map;")
                        && p.hasMethod("net.minecraft.world.level.levelgen.NoiseChunk", "m_209233_",
                        "(Lnet/minecraft/world/level/levelgen/DensityFunction;)"
                                + "Lnet/minecraft/world/level/levelgen/DensityFunction;")
                        && p.methodCallsOnce("net.minecraft.world.level.levelgen.NoiseChunk", "m_209213_",
                        "(Lnet/minecraft/world/level/levelgen/DensityFunction;)"
                                + "Lnet/minecraft/world/level/levelgen/DensityFunction;",
                        "java/util/Map", "computeIfAbsent",
                        "(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"));

        String alexVoronoi = "com.github.alexmodguy.alexscaves.server.misc.VoronoiGenerator";
        String alexVoronoiInfo = "Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$VoronoiInfo;";
        String alexDistType = "Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator$DistanceType;";
        String alexRarity = "com.github.alexmodguy.alexscaves.server.level.biome.ACBiomeRarity";
        assertTrue("AlexsCavesVoronoi + BiomeRarity group",
                p.hasField(alexVoronoi, "RandVecs2D", "[D")
                        && p.hasField(alexVoronoi, "RandVecs3D", "[D")
                        && p.hasField(alexVoronoi, "seed", "J")
                        && p.hasField(alexVoronoi, "offsetAmount", "D")
                        && p.hasField(alexVoronoi, "distanceType", alexDistType)
                        && p.hasMethod(alexVoronoi, "get2", "(DD)" + alexVoronoiInfo)
                        && p.hasMethod(alexVoronoi, "get3", "(DDD)" + alexVoronoiInfo)
                        && p.hasField(alexRarity, "NOISE_X",
                        "Lnet/minecraft/world/level/levelgen/synth/PerlinSimplexNoise;")
                        && p.hasField(alexRarity, "NOISE_Z",
                        "Lnet/minecraft/world/level/levelgen/synth/PerlinSimplexNoise;")
                        && p.hasField(alexRarity, "VORONOI_GENERATOR",
                        "Lcom/github/alexmodguy/alexscaves/server/misc/VoronoiGenerator;")
                        && p.hasField(alexRarity, "biomeSize", "D")
                        && p.hasField(alexRarity, "seperationDistance", "D")
                        && p.hasMethod(alexRarity, "getRareBiomeInfoForQuad",
                        "(JII)" + alexVoronoiInfo));
    }

    private static void testModernFixWorldgenCompatAdapter() throws Exception {
        BytecodeProbe p521 = BytecodeProbe.fromClassLoader(ChunkAndWorldgenFastPathSmokeTest.class.getClassLoader());
        Properties emptyProps = new Properties();

        // ModernFix 5.21.0 on baseline classpath: worldgen_allocation defaults to false in ModernFixEarlyConfig.<clinit>
        assertTrue("ModernFix 5.21.0 default worldgen_allocation=false",
                !NoiseChunkWrapHelper.isModernFixDefaultWorldgenAllocationEnabled(p521));
        assertTrue("ModernFix 5.21.0 NoiseChunkMixin inactive by default",
                !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p521, emptyProps));
        assertTrue("ModernFix 5.21.0 SequenceRuleMixin inactive by default",
                !NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(p521, emptyProps));

        Properties enabledCategory = propsOf(NoiseChunkWrapHelper.WORLDGEN_ALLOCATION_OPTION, "true # user override");
        assertTrue("ModernFix 5.21.0 NoiseChunkMixin active when worldgen_allocation=true",
                NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p521, enabledCategory));
        assertTrue("ModernFix 5.21.0 SequenceRuleMixin active when worldgen_allocation=true",
                NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(p521, enabledCategory));

        Properties leafDisabled = propsOf(
                NoiseChunkWrapHelper.WORLDGEN_ALLOCATION_OPTION, "true",
                NoiseChunkWrapHelper.NOISE_CHUNK_OPTION, "false");
        assertTrue("ModernFix 5.21.0 leaf disable overrides category for NoiseChunkMixin",
                !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p521, leafDisabled)
                        && NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(p521, leafDisabled));

        Properties perfDisabled = propsOf(
                "mixin.perf", "false",
                NoiseChunkWrapHelper.WORLDGEN_ALLOCATION_OPTION, "true");
        assertTrue("ModernFix mixin.perf=false disables worldgen_allocation mixins",
                !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(p521, perfDisabled)
                        && !NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(p521, perfDisabled));

        // Synthetic ModernFix 5.28+ probe (omits worldgen_allocation from DEFAULT_SETTING_OVERRIDES, removes f_209161_)
        ClassNode syntheticEarlyConfig528 = new ClassNode();
        MethodNode clinit528 = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit528.instructions.add(new LdcInsnNode("mixin.perf.dynamic_resources"));
        clinit528.instructions.add(new InsnNode(Opcodes.ICONST_0));
        clinit528.instructions.add(new InsnNode(Opcodes.RETURN));
        syntheticEarlyConfig528.methods.add(clinit528);

        ClassNode syntheticNoiseChunk528 = new ClassNode();
        syntheticNoiseChunk528.fields.add(new FieldNode(
                Opcodes.ACC_PRIVATE, "mfix$wrapVisitor",
                "Lorg/embeddedt/modernfix/world/gen/MemoizingDensityVisitor;", null, null));
        syntheticNoiseChunk528.methods.add(new MethodNode(
                Opcodes.ACC_PROTECTED | Opcodes.ACC_ABSTRACT,
                NoiseChunkWrapHelper.WRAP_METHOD, NoiseChunkWrapHelper.WRAP_DESC, null, null));

        ClassNode syntheticSeqRule528 = new ClassNode();
        syntheticSeqRule528.methods.add(new MethodNode(
                Opcodes.ACC_PUBLIC,
                NoiseChunkWrapHelper.SEQUENCE_RULE_APPLY_METHOD,
                NoiseChunkWrapHelper.SEQUENCE_RULE_APPLY_DESC, null, null));

        BytecodeProbe sim528 = new BytecodeProbe(name -> switch (name) {
            case NoiseChunkWrapHelper.MODERNFIX_EARLY_CONFIG -> syntheticEarlyConfig528;
            case NoiseChunkWrapHelper.MODERNFIX_NOISE_CHUNK_MIXIN -> syntheticNoiseChunk528;
            case NoiseChunkWrapHelper.MODERNFIX_SEQUENCE_RULE_MIXIN -> syntheticSeqRule528;
            default -> null;
        });
        assertTrue("Synthetic ModernFix 5.28+ default worldgen_allocation=true",
                NoiseChunkWrapHelper.isModernFixDefaultWorldgenAllocationEnabled(sim528));
        assertTrue("Synthetic ModernFix 5.28+ NoiseChunkMixin returns false so NoiseChunkWrapMixin stays active",
                !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(sim528, emptyProps)
                        && !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(sim528, enabledCategory));
        assertTrue("Synthetic ModernFix 5.28+ SequenceRuleMixin active by default",
                NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(sim528, emptyProps));
        assertTrue("Synthetic ModernFix 5.28+ SequenceRuleMixin respects false override",
                !NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(
                        sim528, propsOf(NoiseChunkWrapHelper.WORLDGEN_ALLOCATION_OPTION, "false"))
                        && !NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(
                        sim528, propsOf(NoiseChunkWrapHelper.SEQUENCE_RULE_OPTION, "false")));

        // Verify SurfaceRuleSequenceMixin uses @Inject (zero @Overwrite collision)
        ClassNode surfaceSeqMixin = p521.findClass("io.github.stannummc.stannum.mixin.vanilla.SurfaceRuleSequenceMixin");
        assertTrue("SurfaceRuleSequenceMixin compiled class present", surfaceSeqMixin != null);
        boolean foundInject = false;
        for (MethodNode m : surfaceSeqMixin.methods) {
            assertTrue("SurfaceRuleSequenceMixin must not use @Overwrite",
                    !hasAnnotationDesc(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Overwrite;")
                            && !hasAnnotationDesc(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/Overwrite;"));
            if (hasAnnotationDesc(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;")
                    || hasAnnotationDesc(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/injection/Inject;")) {
                foundInject = true;
            }
        }
        assertTrue("SurfaceRuleSequenceMixin must use @Inject", foundInject);

        // Real ModernFix 5.28.8 JAR check when sliceD is available
        Path sliceD = resolveSliceDDir();
        if (sliceD != null) {
            Path mf528Jar = sliceD.resolve("modernfix-forge-5.28.8+mc1.20.1.jar");
            if (Files.isRegularFile(mf528Jar)) {
                try (URLClassLoader loader528 = new URLClassLoader(new URL[]{mf528Jar.toUri().toURL()}, null)) {
                    BytecodeProbe real528 = BytecodeProbe.fromClassLoader(loader528);
                    assertTrue("Real ModernFix 5.28.8 default worldgen_allocation=true",
                            NoiseChunkWrapHelper.isModernFixDefaultWorldgenAllocationEnabled(real528));
                    assertTrue("Real ModernFix 5.28.8 NoiseChunkMixin keeps NoiseChunkWrapMixin active",
                            !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(real528, emptyProps)
                                    && !NoiseChunkWrapHelper.isModernFixNoiseChunkEnabled(real528));
                    assertTrue("Real ModernFix 5.28.8 SequenceRuleMixin detected active by default",
                            NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(real528, emptyProps));
                    assertTrue("Real ModernFix 5.28.8 SequenceRuleMixin respects explicit disable",
                            !NoiseChunkWrapHelper.isModernFixSequenceRuleEnabled(
                                    real528, propsOf(NoiseChunkWrapHelper.WORLDGEN_ALLOCATION_OPTION, "false")));
                }
            }
        }
    }

    private static void testIronsSpellbooksModernCauldronParity() throws Exception {
        ClassLoader baselineLoader = ChunkAndWorldgenFastPathSmokeTest.class.getClassLoader();
        // On baseline 3.4.0.9 classpath, modern 3.16+ handles are absent -> clean null fallback
        assertTrue("Iron's Spells 3.4.0.9 binding cleanly unavailable",
                !IronsSpellbooksModernCompat.isBindingUsable(baselineLoader));
        assertTrue("Iron's Spells 3.4.0.9 getPotionRecipes falls back cleanly via null",
                IronsSpellbooksModernCompat.getPotionRecipes(AlchemistCauldronRecipeMaker.class) == null);

        // Algorithmic order & hoisting parity across 60 potions * 3 bottle types * 20 reagents
        List<Integer> potionIds = IntStream.range(0, 60).boxed().toList();
        List<Integer> reagentIds = IntStream.range(0, 20).boxed().toList();
        AtomicInteger refReagentStreams = new AtomicInteger();
        AtomicInteger optReagentStreams = new AtomicInteger();
        AtomicInteger optDefaultStacks = new AtomicInteger();
        AtomicInteger optIngredients = new AtomicInteger();

        // Reference upstream nested flatMap (mirrors AlchemistCauldronRecipeMaker.getPotionRecipes + lambdas $3..$6)
        List<String> expectedSynthetic = potionIds.stream()
                .flatMap(holder -> Stream.of(
                        "regular:" + holder,
                        "splash:" + holder,
                        "lingering:" + holder))
                .flatMap(potion -> {
                    refReagentStreams.incrementAndGet();
                    return reagentIds.stream()
                            .filter(r -> hasSyntheticMix(potion, "stack:" + r))
                            .map(r -> "ing:" + r
                                    + "|in:fluid(" + potion + ")"
                                    + "|out:[fluid(" + mixSynthetic("stack:" + r, potion) + ")]"
                                    + "|by:EMPTY");
                })
                .toList();

        List<String> actualSynthetic;
        try {
            actualSynthetic = IronsSpellbooksModernCompat.collectPotionRecipes(
                    potionIds.stream(),
                    "regular",
                    "splash",
                    "lingering",
                    (bottle, holder) -> bottle + ":" + holder,
                    Stream.of(0).flatMap(ignored -> {
                        optReagentStreams.incrementAndGet();
                        return reagentIds.stream();
                    }),
                    r -> {
                        optDefaultStacks.incrementAndGet();
                        return "stack:" + r;
                    },
                    r -> {
                        optIngredients.incrementAndGet();
                        return "ing:" + r;
                    },
                    ChunkAndWorldgenFastPathSmokeTest::hasSyntheticMix,
                    ChunkAndWorldgenFastPathSmokeTest::mixSynthetic,
                    stack -> "fluid(" + stack + ")",
                    (ing, fIn, res, byp) -> ing + "|in:" + fIn + "|out:" + res + "|by:" + byp,
                    "EMPTY"
            );
        } catch (Throwable t) {
            throw new AssertionError("Unexpected failure in collectPotionRecipes", t);
        }

        assertTrue("Synthetic potion recipe parity and exact ordering",
                !expectedSynthetic.isEmpty() && expectedSynthetic.equals(actualSynthetic));
        assertTrue("Upstream evaluated getBrewingReagents 180x vs 1x in hoisted fast path",
                refReagentStreams.get() == 180
                        && optReagentStreams.get() == 1
                        && optDefaultStacks.get() == 20
                        && optIngredients.get() == 20);

        // Real Iron's Spells 3.16.4 JAR MethodHandle linkage + AlchemistCauldronJeiRecipe Record parity
        Path sliceD = resolveSliceDDir();
        if (sliceD != null) {
            Path irons3164Jar = sliceD.resolve("irons_spellbooks-1.20.1-3.16.4.jar");
            if (Files.isRegularFile(irons3164Jar)) {
                try (ChildFirstPackageLoader loader3164 = new ChildFirstPackageLoader(
                        new URL[]{irons3164Jar.toUri().toURL()},
                        baselineLoader,
                        "io.redspace.ironsspellbooks.")) {
                    assertTrue("Iron's Spells 3.16.4 MethodHandle binding usable",
                            IronsSpellbooksModernCompat.isBindingUsable(loader3164));
                    MethodHandle recordCtor = IronsSpellbooksModernCompat.jeiRecipeConstructor(loader3164);
                    assertTrue("Iron's Spells 3.16.4 AlchemistCauldronJeiRecipe constructor handle present",
                            recordCtor != null);

                    List<Object> expectedRecords = potionIds.stream()
                            .flatMap(holder -> Stream.of(
                                    "regular:" + holder,
                                    "splash:" + holder,
                                    "lingering:" + holder))
                            .flatMap(potion -> reagentIds.stream()
                                    .filter(r -> hasSyntheticMix(potion, "stack:" + r))
                                    .map(r -> {
                                        try {
                                            List<?> taggedOut = List.of(
                                                    "ing:" + r,
                                                    "in:fluid(" + potion + ")",
                                                    "out:fluid(" + mixSynthetic("stack:" + r, potion) + ")");
                                            return recordCtor.invokeExact(
                                                    (Ingredient) null,
                                                    (FluidStack) null,
                                                    taggedOut,
                                                    (ItemStack) null);
                                        } catch (Throwable e) {
                                            throw new RuntimeException(e);
                                        }
                                    }))
                            .toList();

                    List<Object> actualRecords;
                    try {
                        actualRecords = IronsSpellbooksModernCompat.collectPotionRecipes(
                                potionIds.stream(),
                                "regular",
                                "splash",
                                "lingering",
                                (bottle, holder) -> bottle + ":" + holder,
                                reagentIds.stream(),
                                r -> "stack:" + r,
                                r -> "ing:" + r,
                                ChunkAndWorldgenFastPathSmokeTest::hasSyntheticMix,
                                ChunkAndWorldgenFastPathSmokeTest::mixSynthetic,
                                stack -> "fluid(" + stack + ")",
                                (ing, fIn, res, byp) -> recordCtor.invokeExact(
                                        (Ingredient) null,
                                        (FluidStack) null,
                                        List.of(ing, "in:" + fIn, "out:" + res.get(0)),
                                        (ItemStack) null),
                                "EMPTY"
                        );
                    } catch (Throwable t) {
                        throw new AssertionError("Failed invoking real 3.16.4 AlchemistCauldronJeiRecipe handle", t);
                    }
                    assertTrue("Real 3.16.4 AlchemistCauldronJeiRecipe Record list parity",
                            expectedRecords.size() == expectedSynthetic.size()
                                    && expectedRecords.equals(actualRecords));
                }
            }
        }
    }

    private static boolean hasSyntheticMix(String potion, String reagentStack) {
        int pHash = potion.hashCode();
        int rHash = reagentStack.hashCode();
        return ((pHash ^ (rHash * 31)) & 7) == 0;
    }

    private static String mixSynthetic(String reagentStack, String potion) {
        return potion + "+" + reagentStack;
    }

    private static Properties propsOf(String... keyValues) {
        Properties props = new Properties();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            props.setProperty(keyValues[i], keyValues[i + 1]);
        }
        return props;
    }

    private static boolean hasAnnotationDesc(List<AnnotationNode> nodes, String desc) {
        if (nodes == null) {
            return false;
        }
        for (AnnotationNode node : nodes) {
            if (desc.equals(node.desc)) {
                return true;
            }
        }
        return false;
    }

    private static Path resolveSliceDDir() {
        String custom = System.getProperty("stannum.sliceD");
        if (custom != null && !custom.isBlank()) {
            Path p = Path.of(custom);
            if (Files.isDirectory(p)) {
                return p;
            }
        }
        Path def = Path.of(DEFAULT_SLICE_D_DIR);
        return Files.isDirectory(def) ? def : null;
    }

    private static void assertTrue(String contractName, boolean condition) {
        if (!condition) {
            throw new AssertionError("BytecodeProbe contract failed: " + contractName);
        }
    }

    private static ClassNode loadSrgClassNode(String dotName) throws Exception {
        byte[] bytes = readClassBytes(dotName);
        ClassNode node = new ClassNode();
        new ClassReader(bytes).accept(node, ClassReader.EXPAND_FRAMES);
        return node;
    }

    private static void writeWithFrames(ClassNode node) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                return "java/lang/Object";
            }
        };
        node.accept(cw);
        if (cw.toByteArray().length == 0) {
            throw new AssertionError("Empty emitted bytecode");
        }
    }

    private static byte[] readClassBytes(String dotName) throws Exception {
        String resource = dotName.replace('.', '/') + ".class";
        try (InputStream in = ChunkAndWorldgenFastPathSmokeTest.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new AssertionError("Missing class resource: " + resource);
            }
            return in.readAllBytes();
        }
    }

    private static void assertThrowsNpe(Runnable action) {
        try {
            action.run();
        } catch (NullPointerException expected) {
            return;
        }
        throw new AssertionError("Expected NullPointerException");
    }

    private static void assertVoronoiBitExact(VoronoiGenerator.VoronoiInfo expected,
                                              VoronoiGenerator.VoronoiInfo actual) {
        if (actual == null) {
            throw new AssertionError("Actual VoronoiInfo was null");
        }
        checkBits("distance", actual.distance(), expected.distance());
        checkBits("distance1", actual.distance1(), expected.distance1());
        checkBits("hash", actual.hash(), expected.hash());
        checkBits("cellPos.x", actual.cellPos().f_82479_, expected.cellPos().f_82479_);
        checkBits("cellPos.y", actual.cellPos().f_82480_, expected.cellPos().f_82480_);
        checkBits("cellPos.z", actual.cellPos().f_82481_, expected.cellPos().f_82481_);
        checkBits("localPos.x", actual.localPos().f_82479_, expected.localPos().f_82479_);
        checkBits("localPos.y", actual.localPos().f_82480_, expected.localPos().f_82480_);
        checkBits("localPos.z", actual.localPos().f_82481_, expected.localPos().f_82481_);
    }

    private static void checkBits(String field, double actual, double expected) {
        if (Double.doubleToRawLongBits(actual) != Double.doubleToRawLongBits(expected)) {
            throw new AssertionError(field + " mismatch: expected " + expected + ", got " + actual);
        }
    }

    private static void checkLong(long actual, long expected) {
        if (actual != expected) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }

    private static long chunkPos(int x, int z) {
        return (x & 0xffffffffL) | ((long) z << 32);
    }

    private static Long2ObjectLinkedOpenHashMap<Long> bucketOf(long... positions) {
        var map = new Long2ObjectLinkedOpenHashMap<Long>();
        for (long p : positions) {
            map.put(p, Long.valueOf(p));
        }
        return map;
    }

    private static final class CountingPerlinNoise extends PerlinSimplexNoise {
        private final double phase;
        int calls;

        private CountingPerlinNoise(double phase) {
            super(new LegacyRandomSource(1L), ImmutableList.of(0));
            this.phase = phase;
        }

        double samplePure(double x, double z) {
            return Math.sin(x * 1.7D + z * 0.9D + phase);
        }

        @Override
        public double m_75449_(double x, double z, boolean useNoiseOffsets) {
            calls++;
            return samplePure(x, z);
        }
    }

    private static final class AccessibleVoronoiGenerator extends VoronoiGenerator
            implements AlexsCavesVoronoiCompat.GeneratorAccess {
        private final double offset;
        private final DistanceType type;
        private final double[] vecs2D;

        private AccessibleVoronoiGenerator(long seed, double offset, DistanceType type, double[] vecs2D) {
            super(seed);
            this.offset = offset;
            this.type = type;
            this.vecs2D = vecs2D;
        }

        @Override
        public double stannum$offsetAmount() {
            return offset;
        }

        @Override
        public DistanceType stannum$distanceType() {
            return type;
        }

        @Override
        public double[] stannum$randVecs2D() {
            return vecs2D;
        }
    }

    public static class MockBeardifierTarget {
        public byte stannum$emptyState;
        public boolean empty;
        public int resolveCalls;
        public int returnCallbackCalls;

        public MockBeardifierTarget(boolean empty) {
            this.empty = empty;
        }

        public boolean stannum$resolveIsEmpty() {
            resolveCalls++;
            stannum$emptyState = empty ? (byte) 1 : (byte) 2;
            return empty;
        }

        public void setEnhancedRigidIterator(ObjectListIterator<?> it) {
        }

        public double m_207386_(DensityFunction.FunctionContext ctx) {
            int x = ctx.m_207115_();
            double base = x >= 0 ? 12.5D : 6.25D;
            returnCallbackCalls++;
            return Double.valueOf(base).doubleValue();
        }
    }

    private static final class IsolatedDefiner extends ClassLoader {
        private IsolatedDefiner(ClassLoader parent) {
            super(parent);
        }

        Class<?> define(String name, byte[] bytes) {
            return defineClass(name, bytes, 0, bytes.length);
        }
    }

    private static final class ChildFirstPackageLoader extends URLClassLoader {
        private final String childPrefix;

        private ChildFirstPackageLoader(URL[] urls, ClassLoader parent, String childPrefix) {
            super(urls, parent);
            this.childPrefix = childPrefix;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> existing = findLoadedClass(name);
                if (existing == null) {
                    if (name.startsWith(childPrefix)) {
                        try {
                            existing = findClass(name);
                        } catch (ClassNotFoundException ignored) {
                            existing = super.loadClass(name, false);
                        }
                    } else {
                        existing = super.loadClass(name, false);
                    }
                }
                if (resolve) {
                    resolveClass(existing);
                }
                return existing;
            }
        }
    }
}
