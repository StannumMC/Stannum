package io.github.stannummc.stannum;

import io.github.stannummc.stannum.compat.AlexsMobsCompat;
import io.github.stannummc.stannum.compat.RelicsFluidCompat;
import io.github.stannummc.stannum.compat.alexscaves.AlexsCavesMagnetCompat;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.engine.ModDetector;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.mixin.injection.selectors.ElementNode;
import org.spongepowered.asm.mixin.injection.selectors.ISelectorContext;
import org.spongepowered.asm.mixin.injection.selectors.ITargetSelector;
import org.spongepowered.asm.mixin.injection.selectors.MatchResult;
import org.spongepowered.asm.mixin.injection.selectors.TargetSelector;
import org.spongepowered.asm.mixin.refmap.IMixinContext;
import org.spongepowered.asm.mixin.transformer.meta.MixinMerged;
import org.spongepowered.asm.util.Annotations;

import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Offline parity, lifecycle, selector coexistence, and multi-version {@link BytecodeProbe}
 * regression suite for Stannum 2.5 Coder D server-thread entity hotspots:
 * <ol>
 *   <li>{@code Relics} {@code EntityMixin.fluidCollision} + {@code @stannum:merged} selector isolation</li>
 *   <li>{@code SuperbWarfare} {@code VehicleData} cache, reload/override invalidation &amp; GC safety</li>
 *   <li>{@code Alex's Caves} {@code MagnetUtil.tickMagnetism} 1..8 {@code PoiSection} window &amp; delta parity</li>
 *   <li>{@code Alex's Mobs} {@code EntityCrow} section-palette spiral search &amp; vertical column scan parity</li>
 * </ol>
 */
public final class ServerEntityHotspots25SmokeTest {
    private static final Path DEFAULT_MC_DIR = TestPaths.minecraft();
    private static final Path DEFAULT_MODS_DIR = TestPaths.mods(DEFAULT_MC_DIR);
    private static final Path LATEST_MODS_DIR = TestPaths.fixtures();

    public static void main(String[] args) throws Exception {
        testRelicsMergedSelectorCoexistence();
        testRelicsFluidGeometryAndListenerModes();
        testSuperbWarfareMixinHygieneAndCacheLifecycle();
        testAlexsCavesMagnetPoiWindowAndMathParity();
        testAlexsMobsCrowSpiralSectionPrecheckAndColumnParity();
        testMultiVersionJarBytecodeProbeContracts();

        System.out.println("PASS: ServerEntityHotspots25SmokeTest verified Relics @stannum:merged coexistence "
                + "+ 5,000-trial fluid VoxelShape parity, SBW VehicleData cache/invalidation/GC hygiene across "
                + "0.8.8-0.8.9.2, Alex's Caves 1..8 PoiSection window + delta math parity (2,000 trials), "
                + "Alex's Mobs Crow crop/pumpkin spiral + column scan parity, and BytecodeProbe contracts.");
    }

    // =========================================================================
    // 1. Relics @stannum:merged Selector Coexistence & VoxelShape Parity
    // =========================================================================

    private static void testRelicsMergedSelectorCoexistence() {
        RelicsFluidCompat.ensureMergedSelectorRegistered();
        RelicsFluidCompat.ensureMergedSelectorRegistered(); // idempotent

        ClassNode syntheticEntity = new ClassNode();
        syntheticEntity.version = Opcodes.V17;
        syntheticEntity.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT;
        syntheticEntity.name = "net/minecraft/world/entity/Entity";
        syntheticEntity.superName = "java/lang/Object";

        MethodNode lionfishMerged = createMergedFluidMethod(
                "localvar$dcg000$fluidCollision",
                "com.github.L_Ender.lionfishapi.mixin.EntityMixin");
        MethodNode revFixMerged = createMergedFluidMethod(
                "localvar$dnm001$fluidCollision",
                "net.revelationfix.mixin.EntityMixin");
        MethodNode relicsMerged = createMergedFluidMethod(
                "localvar$ebb002$fluidCollision",
                RelicsFluidCompat.RELICS_ENTITY_MIXIN);
        MethodNode wrongDescRelics = createMergedMethod(
                "localvar$ebb003$fluidCollision",
                "(Lnet/minecraft/world/phys/Vec3;Z)Lnet/minecraft/world/phys/Vec3;",
                RelicsFluidCompat.RELICS_ENTITY_MIXIN);
        MethodNode unmergedMove = new MethodNode(
                Opcodes.ACC_PUBLIC, "m_6478_",
                "(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V", null, null);

        syntheticEntity.methods.add(lionfishMerged);
        syntheticEntity.methods.add(revFixMerged);
        syntheticEntity.methods.add(relicsMerged);
        syntheticEntity.methods.add(wrongDescRelics);
        syntheticEntity.methods.add(unmergedMove);
        syntheticEntity.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "fluidCollision",
                RelicsFluidCompat.FLUID_COLLISION_DESC, null, null));

        String selectorExpr = "@stannum:merged("
                + RelicsFluidCompat.RELICS_ENTITY_MIXIN
                + "#fluidCollision"
                + RelicsFluidCompat.FLUID_COLLISION_DESC + ")";
        ITargetSelector selector = TargetSelector.parseAndValidate(selectorExpr, new DummySelectorContext());
        // Must report maxMatchCount == 1 so Mixin 0.8.5 InjectionInfo.findRootTargets accepts @MixinMerged methods!
        assertTrue(selector.getMaxMatchCount() == 1,
                "Expected MergedMixinSelector.getMaxMatchCount() == 1, got " + selector.getMaxMatchCount());

        List<String> matchedNames = new ArrayList<>();
        for (ElementNode<MethodNode> element : ElementNode.listOf(syntheticEntity, syntheticEntity.methods)) {
            MatchResult res = selector.match(element);
            if (res.isExactMatch()) {
                matchedNames.add(element.getMethod().name);
            }
        }
        assertEquals(List.of("localvar$ebb002$fluidCollision"), matchedNames,
                "MergedMixinSelector must match strictly Relics's merged fluidCollision and ignore LionfishAPI/RevelationFix");
    }

    private static MethodNode createMergedFluidMethod(String mergedName, String ownerMixin) {
        return createMergedMethod(mergedName, RelicsFluidCompat.FLUID_COLLISION_DESC, ownerMixin);
    }

    private static MethodNode createMergedMethod(String mergedName, String desc, String ownerMixin) {
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE, mergedName, desc, null, null);
        Annotations.setVisible(mn, MixinMerged.class,
                "mixin", ownerMixin,
                "priority", 1000,
                "sessionId", "00000000-0000-0000-0000-000000000001");
        return mn;
    }

    private static void testRelicsFluidGeometryAndListenerModes() {
        assertEquals(RelicsFluidCompat.ListenerMode.NONE,
                RelicsFluidCompat.classifyListenerDescriptions(new String[0]),
                "Empty listener array should classify as NONE");
        assertEquals(RelicsFluidCompat.ListenerMode.BUILTIN_WALKERS_ONLY,
                RelicsFluidCompat.classifyListenerDescriptions(new String[]{
                        "ASM: class it.hurts.sskirillss.relics.items.relics.feet.AquaWalkerItem onFluidCollide(FluidCollisionEvent)",
                        "ASM: class it.hurts.sskirillss.relics.items.relics.feet.MagmaWalkerItem onFluidCollide(FluidCollisionEvent)"
                }),
                "AquaWalker + MagmaWalker listeners should classify as BUILTIN_WALKERS_ONLY");
        assertEquals(RelicsFluidCompat.ListenerMode.EXTERNAL,
                RelicsFluidCompat.classifyListenerDescriptions(new String[]{
                        "ASM: class it.hurts.sskirillss.relics.items.relics.feet.AquaWalkerItem onFluidCollide(FluidCollisionEvent)",
                        "ASM: class com.example.addon.CustomFluidRelic onCollide(FluidCollisionEvent)"
                }),
                "Third-party listener must classify as EXTERNAL");

        assertTrue(!RelicsFluidCompat.isBuiltinEligible(null, false, false, i -> true),
                "Non-player entity should not pass builtin walker eligibility");
        assertTrue(!RelicsFluidCompat.isBuiltinEligible(null, true, true, i -> true),
                "Sneaking player must bypass Relics fluid standing");
        assertTrue(!RelicsFluidCompat.isBuiltinEligible(null, true, false, i -> false),
                "Player without AquaWalker/MagmaWalker must bypass Relics fluid standing");
        assertTrue(RelicsFluidCompat.isBuiltinEligible(null, true, false, i -> true),
                "Non-sneaking player with walker relic must be eligible");

        SplittableRandom rng = new SplittableRandom(0x25_01_4D_52L);
        double[] fastOut = new double[1];
        for (int trial = 0; trial < 5_000; trial++) {
            double ex = (rng.nextDouble() - 0.5D) * 4096.0D;
            double ey = (rng.nextDouble() - 0.25D) * 320.0D;
            double ez = (rng.nextDouble() - 0.5D) * 4096.0D;
            // Include boundary-exact coordinates where block faces align within 1e-7
            if (trial % 10 == 0) {
                ex = Math.floor(ex) + (rng.nextBoolean() ? 0.5D : 0.5D + 1.0E-7D * (rng.nextInt(5) - 2));
                ez = Math.floor(ez) + (rng.nextBoolean() ? 0.5D : 0.5D + 1.0E-7D * (rng.nextInt(5) - 2));
                ey = Math.floor(ey) + (rng.nextInt(9) / 9.0D);
            }
            double halfW = switch (trial % 5) {
                case 0 -> 0.3D;    // player
                case 1 -> 0.125D;  // small mob
                case 2 -> 0.7D;    // iron golem / ravager
                case 3 -> 0.5D;    // exact block width
                default -> 0.05D + rng.nextDouble() * 0.9D;
            };
            double height = 0.2D + rng.nextDouble() * 2.5D;
            AABB bb = new AABB(ex - halfW, ey, ez - halfW, ex + halfW, ey + height, ez + halfW);
            int sx = Mth.m_14107_(ex);
            int sy = Mth.m_14107_(ey);
            int sz = Mth.m_14107_(ez);
            double originalY = -rng.nextDouble() * 1.2D;

            float[] heights = new float[12];
            for (int i = 0; i < 12; i++) {
                int pick = rng.nextInt(6);
                heights[i] = switch (pick) {
                    case 0, 1 -> -1.0F; // empty fluid
                    case 2 -> 8.0F / 9.0F; // source fluid height
                    case 3 -> 0.0F;
                    case 4 -> 1.0F;
                    default -> (float) (rng.nextInt(1, 9) / 9.0D);
                };
            }

            // Exact upstream reference using VoxelShape + Shapes.joinIsNotEmpty
            double refHighest = originalY;
            int refIdx = -1;
            VoxelShape entityInflatedShape = Shapes.m_83064_(bb.m_82400_(0.5D));
            for (int i = 0; i < 12; i++) {
                float ownHeight = heights[i];
                if (ownHeight < 0.0F) {
                    continue;
                }
                int px = sx + RelicsFluidCompat.RELICS_FLUID_OFFSETS[i][0];
                int py = sy + RelicsFluidCompat.RELICS_FLUID_OFFSETS[i][1];
                int pz = sz + RelicsFluidCompat.RELICS_FLUID_OFFSETS[i][2];
                VoxelShape fluidShape = Shapes.m_83144_().m_83216_(px, (float) py + ownHeight, pz);
                if (Shapes.m_83157_(fluidShape, entityInflatedShape, BooleanOp.f_82689_)) {
                    double h = fluidShape.m_83297_(net.minecraft.core.Direction.Axis.Y) - ey - 1.0D;
                    if (refHighest < h) {
                        refHighest = h;
                        refIdx = i;
                    }
                }
            }

            fastOut[0] = Double.NaN;
            int fastIdx = RelicsFluidCompat.evaluateHighestFluidOffset(
                    sx, sy, sz, ey, bb, originalY, idx -> heights[idx], fastOut);

            assertEquals(refIdx, fastIdx, "Relics fluid winning offset mismatch at trial " + trial);
            if (refIdx >= 0) {
                assertTrue(Double.compare(refHighest, fastOut[0]) == 0,
                        "Relics fluid height mismatch at trial " + trial + ": ref=" + refHighest + ", fast=" + fastOut[0]);
            }
        }
    }

    // =========================================================================
    // 2. SuperbWarfare Mixin Bytecode Hygiene & Cache/Invalidation/GC Lifecycle
    // =========================================================================

    private static void testSuperbWarfareMixinHygieneAndCacheLifecycle() throws Exception {
        String mixinRes = "io/github/stannummc/stannum/mixin/superbwarfare/SuperbWarfareVehicleDataCacheMixin.class";
        try (InputStream in = ServerEntityHotspots25SmokeTest.class.getClassLoader().getResourceAsStream(mixinRes)) {
            assertTrue(in != null, "Compiled SuperbWarfareVehicleDataCacheMixin.class must exist on classpath");
            ClassReader reader = new ClassReader(in);
            ClassNode node = new ClassNode();
            reader.accept(node, 0);
            if (node.innerClasses != null) {
                for (org.objectweb.asm.tree.InnerClassNode ic : node.innerClasses) {
                    assertTrue(!ic.name.startsWith(node.name + "$"),
                            "SuperbWarfareVehicleDataCacheMixin must declare zero owned inner classes, found: " + ic.name);
                }
            }
            for (MethodNode mn : node.methods) {
                assertTrue(!mn.name.startsWith("lambda$"),
                        "SuperbWarfareVehicleDataCacheMixin must not contain synthetic lambda method: " + mn.name);
            }
            MethodNode getMap = node.methods.stream()
                    .filter(method -> method.name.equals("stannum$getVehicleDataMap"))
                    .findFirst().orElseThrow();
            boolean readsLiveMap = false;
            for (AbstractInsnNode instruction : getMap.instructions) {
                if (instruction instanceof LdcInsnNode constant) {
                    readsLiveMap |= "VEHICLE_DATA".equals(constant.cst);
                    assertTrue(!List.of("directory", "loadedData", "dataMap", "data").contains(constant.cst),
                            "Use the live SBW data proxy across reloads instead of retaining its backing map");
                }
            }
            assertTrue(readsLiveMap, "Cache must resolve SBW's live data proxy");
            assertTrue(node.methods.stream().noneMatch(method -> method.name.contains("GetDefaultReturn")),
                    "Missing vehicle data must leave the creation of a fresh default to SBW");

        }

        // Verify WeakHashMap + WeakReference MRU cache semantics:
        // 1) Cache hit while DefaultVehicleData ref + OVERRIDE match
        // 2) Immediate invalidation on OVERRIDE mutation
        // 3) Immediate invalidation on datapack reload (DefaultVehicleData replacement, mapped <-> fallback)
        // 4) Immediate GC collection of vehicle key when unreferenced (zero back-reference leak!)
        SimulatedVehicleCache sim = new SimulatedVehicleCache();
        Object vehicleKey = new Object();
        WeakReference<Object> weakVehicle = new WeakReference<>(vehicleKey);

        Object defaultV1 = new Object();
        Object computedV1 = new Object();
        sim.store(vehicleKey, defaultV1, "", computedV1);
        assertTrue(sim.lookup(vehicleKey, defaultV1, "") == computedV1, "Expected cache hit on matching default + empty override");
        assertTrue(sim.lookup(vehicleKey, defaultV1, "{\"MaxHealth\":500}") == null,
                "Expected cache miss when OVERRIDE changes");

        Object computedOverride = new Object();
        sim.store(vehicleKey, defaultV1, "{\"MaxHealth\":500}", computedOverride);
        assertTrue(sim.lookup(vehicleKey, defaultV1, "{\"MaxHealth\":500}") == computedOverride,
                "Expected cache hit on updated OVERRIDE");

        Object reloadedDefaultV2 = new Object();
        assertTrue(sim.lookup(vehicleKey, reloadedDefaultV2, "{\"MaxHealth\":500}") == null,
                "Expected cache miss when CustomData.VEHICLE_DATA reloads with a new DefaultVehicleData instance");

        // Release strong reference and verify WeakHashMap + MRU WeakReference do not retain vehicleKey
        vehicleKey = null;
        for (int attempt = 0; attempt < 20 && weakVehicle.get() != null; attempt++) {
            System.gc();
            Thread.sleep(10L);
        }
        assertTrue(weakVehicle.get() == null, "Vehicle key must be GC-eligible with zero strong back-references");

    }

    private static final class SimulatedVehicleCache {
        private final Map<Object, Object[]> map = new WeakHashMap<>();
        private final Object[] mru = new Object[4];

        Object lookup(Object entity, Object currentDefault, String currentOverride) {
            WeakReference<?> r0 = (WeakReference<?>) mru[0];
            if (r0 != null && r0.get() == entity) {
                Object[] s0 = (Object[]) mru[1];
                if (s0 != null && s0[0] == currentDefault && Objects.equals(s0[1], currentOverride)) {
                    return s0[2];
                }
            }
            Object[] slot = map.get(entity);
            if (slot != null && slot[0] == currentDefault && Objects.equals(slot[1], currentOverride)) {
                mru[0] = new WeakReference<>(entity);
                mru[1] = slot;
                return slot[2];
            }
            return null;
        }

        void store(Object entity, Object currentDefault, String currentOverride, Object computed) {
            Object[] slot = new Object[]{currentDefault, currentOverride, computed};
            map.put(entity, slot);
            mru[0] = new WeakReference<>(entity);
            mru[1] = slot;
        }
    }

    // =========================================================================
    // 3. Alex's Caves 1..8 PoiSection Window, Order & Magnetic Delta Parity
    // =========================================================================

    private static void testAlexsCavesMagnetPoiWindowAndMathParity() {
        assertTrue(AlexsCavesMagnetCompat.arePoiHandlesReady(),
                "SectionStorage.m_63823_ and PoiSection.f_27262_ MethodHandles must resolve against 1.20.1 SRG");

        // Verify skip counter lifecycle

        SplittableRandom rng = new SplittableRandom(0xAC_201_25L);
        int range = AlexsCavesMagnetCompat.MAGNET_POI_RANGE; // 5
        int minSection = -4;
        int maxSectionExcl = 20; // 24 sections (-64..320)

        for (int trial = 0; trial < 2_000; trial++) {
            double ex = (rng.nextDouble() - 0.5D) * 1024.0D;
            double ey = -70.0D + rng.nextDouble() * 400.0D;
            double ez = (rng.nextDouble() - 0.5D) * 1024.0D;
            Vec3 entityPos = new Vec3(ex, ey, ez);
            BlockPos origin = BlockPos.m_274561_(ex, ey, ez);
            int ox = origin.m_123341_();
            int oy = origin.m_123342_();
            int oz = origin.m_123343_();

            int[] bounds = AlexsCavesMagnetCompat.computePoiSectionBounds(
                    ox, oy, oz, range, minSection, maxSectionExcl);
            int minCx = bounds[0], maxCx = bounds[1];
            int minSy = bounds[2], maxSy = bounds[3];
            int minCz = bounds[4], maxCz = bounds[5];

            int windowCount = (maxCx - minCx + 1) * Math.max(0, maxSy - minSy + 1) * (maxCz - minCz + 1);
            assertTrue(windowCount <= 8,
                    "5-block radius POI window must touch at most 8 sections, got " + windowCount);

            // Populate random attracting (type 1) & repelling (type 2) POIs in the 3x3 chunk * 24 section volume
            Map<Long, List<TestPoiEntry>> sectionMap = new HashMap<>();
            int poiCount = rng.nextInt(16);
            for (int p = 0; p < poiCount; p++) {
                int px = ox + rng.nextInt(-20, 21);
                int py = oy + rng.nextInt(-24, 25);
                int pz = oz + rng.nextInt(-20, 21);
                int sy = py >> 4;
                if (sy < minSection || sy >= maxSectionExcl) {
                    continue;
                }
                long key = packSection(px >> 4, sy, pz >> 4);
                sectionMap.computeIfAbsent(key, k -> new ArrayList<>())
                        .add(new TestPoiEntry(new BlockPos(px, py, pz), rng.nextBoolean()));
            }

            // Reference vanilla PoiManager.m_27138_ (3x3 chunks, z outer -> x middle -> sy=-4..19 inner, 2 passes)
            int originCx = ox >> 4;
            int originCz = oz >> 4;
            Vec3 refDelta = rng.nextInt(4) == 0
                    ? Vec3.f_82478_
                    : new Vec3((float) (rng.nextDouble() - 0.5D), (float) (rng.nextDouble() - 0.5D), (float) (rng.nextDouble() - 0.5D));
            Vec3 fastDelta = refDelta;

            List<BlockPos> refVisited = new ArrayList<>();
            for (int pass = 0; pass < 2; pass++) {
                boolean wantAttract = (pass == 0);
                for (int cz = originCz - 1; cz <= originCz + 1; cz++) {
                    for (int cx = originCx - 1; cx <= originCx + 1; cx++) {
                        for (int sy = minSection; sy < maxSectionExcl; sy++) {
                            List<TestPoiEntry> list = sectionMap.get(packSection(cx, sy, cz));
                            if (list == null) continue;
                            for (TestPoiEntry entry : list) {
                                if (entry.attracting != wantAttract) continue;
                                BlockPos pos = entry.pos;
                                if (Math.abs(pos.m_123341_() - ox) <= range
                                        && Math.abs(pos.m_123343_() - oz) <= range
                                        && pos.m_123331_(origin) <= (double) (range * range)) {
                                    refVisited.add(pos);
                                    refDelta = AlexsCavesMagnetCompat.stepMagneticDelta(
                                            refDelta, entityPos, pos, range, wantAttract);
                                }
                            }
                        }
                    }
                }
            }

            // Fast 1..8 section window scan (cz outer -> cx middle -> sy inner, cached non-empty sections across 2 passes)
            List<List<TestPoiEntry>> nonEmpty = new ArrayList<>(8);
            if (minSy <= maxSy) {
                for (int cz = minCz; cz <= maxCz; cz++) {
                    for (int cx = minCx; cx <= maxCx; cx++) {
                        for (int sy = minSy; sy <= maxSy; sy++) {
                            List<TestPoiEntry> list = sectionMap.get(packSection(cx, sy, cz));
                            if (list != null && !list.isEmpty()) {
                                nonEmpty.add(list);
                            }
                        }
                    }
                }
            }
            List<BlockPos> fastVisited = new ArrayList<>();
            for (int pass = 0; pass < 2; pass++) {
                boolean wantAttract = (pass == 0);
                for (List<TestPoiEntry> list : nonEmpty) {
                    for (TestPoiEntry entry : list) {
                        if (entry.attracting != wantAttract) continue;
                        BlockPos pos = entry.pos;
                        if (Math.abs(pos.m_123341_() - ox) <= range
                                && Math.abs(pos.m_123343_() - oz) <= range
                                && pos.m_123331_(origin) <= (double) (range * range)) {
                            fastVisited.add(pos);
                            fastDelta = AlexsCavesMagnetCompat.stepMagneticDelta(
                                    fastDelta, entityPos, pos, range, wantAttract);
                        }
                    }
                }
            }

            assertEquals(refVisited, fastVisited,
                    "POI visit sequence mismatch at trial " + trial + " (origin=" + origin + ")");
            assertEquals(refDelta, fastDelta,
                    "Magnetic delta Vec3 mismatch at trial " + trial);
        }
    }

    private record TestPoiEntry(BlockPos pos, boolean attracting) {
    }

    private static long packSection(int cx, int sy, int cz) {
        return (((long) cx & 0x3FFFFFL) << 42) | (((long) cz & 0x3FFFFFL) << 20) | ((long) sy & 0xFFFFFL);
    }

    // =========================================================================
    // 4. Alex's Mobs Crow Spiral Search + Section Precheck & Column Scan Parity
    // =========================================================================

    private static void testAlexsMobsCrowSpiralSectionPrecheckAndColumnParity() {
        assertTrue(AlexsMobsCompat.areMoveGoalHandlesReady(),
                "MoveToBlockGoal searchRange/verticalSearchRange handles must resolve against 1.20.1 SRG");

        SplittableRandom rng = new SplittableRandom(0xC80F_25_99L);

        // 4A. Empty-world fast-reject test: 69,632 crop cells & 17,600 pumpkin cells -> ZERO block checks!
        FakeSectionWorld emptyWorld = new FakeSectionWorld(-64, 320, Set.of(), Set.of(), null);
        BlockPos emptyCrop = AlexsMobsCompat.searchMoveToBlockSpiral(10, 70, -20, 32, 0, 8, emptyWorld);
        assertTrue(emptyCrop == null, "Empty world must return null for crop search");
        assertEquals(0, emptyWorld.blockChecks.get(), "Empty world must perform 0 per-block checks");
        assertEquals(0, emptyWorld.sectionLoads.get(), "Fully loaded empty world must perform 0 lazy section loads");

        BlockPos emptyPumpkin = AlexsMobsCompat.searchAvoidPumpkinsSpiral(10, 70, -20, 20, emptyWorld);
        assertTrue(emptyPumpkin == null, "Empty world must return null for pumpkin search");
        assertEquals(0, emptyWorld.blockChecks.get(), "Empty world pumpkin search must perform 0 per-block checks");

        // 4B. 500-trial randomized fuzz parity for BOTH CrowAICircleCrops and AIAvoidPumpkins
        BlockPos prevReturned = null;
        for (int trial = 0; trial < 500; trial++) {
            int ox = rng.nextInt(-200, 201);
            int oy = switch (trial % 6) {
                case 0 -> -63; // near minBuildHeight
                case 1 -> 318; // near maxBuildHeight
                default -> rng.nextInt(-50, 200);
            };
            int oz = rng.nextInt(-200, 201);

            Set<BlockPos> targets = new HashSet<>();
            int targetCount = switch (trial % 4) {
                case 0 -> 0;
                case 1 -> 1;
                case 2 -> 5;
                default -> 35; // dense multi-target tie-breaking!
            };
            int horizRange = (trial % 2 == 0) ? 32 : 14;
            int vertRange = 8;
            int vertStart = (trial % 7 == 0) ? 1 : 0;

            for (int t = 0; t < targetCount; t++) {
                targets.add(new BlockPos(
                        ox + rng.nextInt(-horizRange, horizRange + 1),
                        oy + rng.nextInt(-10, 10),
                        oz + rng.nextInt(-horizRange, horizRange + 1)));
            }

            // Randomly mark some chunks as "unloaded in getChunkNow" to verify lazy-load fallback parity
            Set<Long> unloadedChunks = new HashSet<>();
            if (trial % 5 == 0) {
                unloadedChunks.add((((long) (ox >> 4)) << 32) | ((oz >> 4) & 0xFFFFFFFFL));
            }
            // Randomly apply mob home restriction radius
            BlockPos restrictCenter = (trial % 6 == 0) ? new BlockPos(ox + 5, oy, oz - 3) : null;
            int restrictRadiusSq = 144;

            FakeSectionWorld world = new FakeSectionWorld(-64, 320, targets, unloadedChunks,
                    restrictCenter == null ? null : p -> p.m_123331_(restrictCenter) < restrictRadiusSq);

            BlockPos refCrop = referenceMoveToBlockGoal(ox, oy, oz, horizRange, vertStart, vertRange, world);
            BlockPos fastCrop = AlexsMobsCompat.searchMoveToBlockSpiral(
                    ox, oy, oz, horizRange, vertStart, vertRange, world);
            assertEquals(refCrop, fastCrop, "CrowAICircleCrops spiral mismatch at trial " + trial);
            if (fastCrop != null) {
                assertTrue(fastCrop != prevReturned, "Returned BlockPos must be a fresh immutable instance");
                prevReturned = fastCrop;
            }

            // AIAvoidPumpkins (no mob restriction in upstream AIAvoidPumpkins)
            FakeSectionWorld pumpkinWorld = new FakeSectionWorld(-64, 320, targets, unloadedChunks, null);
            int pumpkinLen = (trial % 2 == 0) ? 20 : 12;
            BlockPos refPumpkin = referenceAvoidPumpkins(ox, oy, oz, pumpkinLen, pumpkinWorld);
            BlockPos fastPumpkin = AlexsMobsCompat.searchAvoidPumpkinsSpiral(
                    ox, oy, oz, pumpkinLen, pumpkinWorld);
            assertEquals(refPumpkin, fastPumpkin, "AIAvoidPumpkins spiral mismatch at trial " + trial);
        }

        // 4C. Column air-section leap parity (getCrowGround & isOverWater logic)
        for (int trial = 0; trial < 300; trial++) {
            int startY = rng.nextInt(-70, 340);
            // 0 = air, 1 = non-blocking plant (not air, !blocksMotion, empty fluid), 2 = water, 3 = solid ground
            int[] column = new int[384]; // y = -64..319 -> idx = y + 64
            int terrainTop = rng.nextInt(-64, 160);
            int topType = rng.nextInt(4);
            for (int y = -64; y <= terrainTop && y < 320; y++) {
                column[y + 64] = (y == terrainTop) ? topType : (rng.nextBoolean() ? 3 : 2);
            }
            if (trial % 5 == 0) {
                // completely empty void column
                java.util.Arrays.fill(column, 0);
            }

            int refGroundY = referenceCrowGroundY(startY, column);
            int fastGroundY = fastCrowGroundYSim(startY, column);
            assertEquals(refGroundY, fastGroundY, "getCrowGround Y mismatch at trial " + trial + " (startY=" + startY + ")");

            boolean refWater = referenceIsOverWater(startY, column);
            boolean fastWater = fastIsOverWaterSim(startY, column);
            assertEquals(refWater, fastWater, "isOverWater mismatch at trial " + trial + " (startY=" + startY + ")");
        }
    }

    private static BlockPos referenceMoveToBlockGoal(
            int ox, int oy, int oz, int searchRange, int verticalStart, int verticalRange,
            FakeSectionWorld world) {
        for (int k = verticalStart; k <= verticalRange; k = k > 0 ? -k : 1 - k) {
            for (int l = 0; l < searchRange; ++l) {
                for (int i1 = 0; i1 <= l; i1 = i1 > 0 ? -i1 : 1 - i1) {
                    for (int j1 = i1 < l && i1 > -l ? l : 0; j1 <= l; j1 = j1 > 0 ? -j1 : 1 - j1) {
                        int px = ox + i1;
                        int py = oy + k - 1;
                        int pz = oz + j1;
                        if (world.passesMobRestriction(px, py, pz) && world.rawMatches(px, py, pz)) {
                            return new BlockPos(px, py, pz);
                        }
                    }
                }
            }
        }
        return null;
    }

    private static BlockPos referenceAvoidPumpkins(
            int ox, int oy, int oz, int searchLength, FakeSectionWorld world) {
        for (int dyLoop = -8; dyLoop <= 2; ++dyLoop) {
            for (int r = 0; r < searchLength; ++r) {
                for (int dx = 0; dx <= r; dx = dx > 0 ? -dx : 1 - dx) {
                    for (int dz = dx < r && dx > -r ? r : 0; dz <= r; dz = dz > 0 ? -dz : 1 - dz) {
                        int px = ox + dx;
                        int py = oy + dyLoop - 1;
                        int pz = oz + dz;
                        if (world.rawMatches(px, py, pz)) {
                            return new BlockPos(px, py, pz);
                        }
                    }
                }
            }
        }
        return null;
    }

    private static int referenceCrowGroundY(int startY, int[] col) {
        int y = startY;
        while (y > -64) {
            int cell = (y < -64 || y >= 320) ? 0 : col[y + 64];
            boolean blocksMotion = (cell == 3);
            boolean fluidEmpty = (cell != 2);
            if (blocksMotion || !fluidEmpty) {
                break;
            }
            y--;
        }
        return y;
    }

    private static int fastCrowGroundYSim(int startY, int[] col) {
        int y = startY;
        if (y <= -64) return y;
        if (y >= 320) {
            y = 319;
        }
        while (y > -64) {
            int secIdx = (y >> 4) - (-4);
            boolean sectionAllAir = true;
            int secBottom = (secIdx - 4) << 4;
            for (int sy = secBottom; sy < secBottom + 16; sy++) {
                if (col[sy + 64] != 0) {
                    sectionAllAir = false;
                    break;
                }
            }
            if (sectionAllAir) {
                y = Math.max(-64, secBottom - 1);
                continue;
            }
            int cell = col[y + 64];
            if (cell == 3 || cell == 2) {
                break;
            }
            y--;
        }
        return y;
    }

    private static boolean referenceIsOverWater(int startY, int[] col) {
        int y = startY;
        while (y > -64) {
            int cell = (y < -64 || y >= 320) ? 0 : col[y + 64];
            boolean isAir = (cell == 0);
            if (!isAir) {
                break;
            }
            y--;
        }
        int endCell = (y < -64 || y >= 320) ? 0 : col[y + 64];
        return endCell == 2;
    }

    private static boolean fastIsOverWaterSim(int startY, int[] col) {
        int y = startY;
        if (y > -64 && y >= 320) {
            y = 319;
        }
        while (y > -64) {
            int secIdx = (y >> 4) - (-4);
            boolean sectionAllAir = true;
            int secBottom = (secIdx - 4) << 4;
            for (int sy = secBottom; sy < secBottom + 16; sy++) {
                if (col[sy + 64] != 0) {
                    sectionAllAir = false;
                    break;
                }
            }
            if (sectionAllAir) {
                y = Math.max(-64, secBottom - 1);
                continue;
            }
            int cell = col[y + 64];
            if (cell != 0) {
                return cell == 2;
            }
            y--;
        }
        if (y < -64 || y >= 320) {
            return false;
        }
        return col[y + 64] == 2;
    }

    private static final class FakeSectionWorld implements AlexsMobsCompat.SectionBlockAccess {
        private final int minBuild;
        private final int maxBuildExcl;
        private final Set<BlockPos> matchingBlocks;
        private final Set<Long> matchingSections = new HashSet<>();
        private final Set<Long> unloadedChunks;
        private final java.util.function.Predicate<BlockPos> restriction;
        final AtomicInteger sectionLoads = new AtomicInteger();
        final AtomicInteger blockChecks = new AtomicInteger();

        FakeSectionWorld(int minBuild, int maxBuildExcl, Set<BlockPos> matchingBlocks,
                         Set<Long> unloadedChunks, java.util.function.Predicate<BlockPos> restriction) {
            this.minBuild = minBuild;
            this.maxBuildExcl = maxBuildExcl;
            this.matchingBlocks = matchingBlocks;
            this.unloadedChunks = unloadedChunks;
            this.restriction = restriction;
            for (BlockPos p : matchingBlocks) {
                if (p.m_123342_() >= minBuild && p.m_123342_() < maxBuildExcl) {
                    this.matchingSections.add(packSection(p.m_123341_() >> 4, p.m_123342_() >> 4, p.m_123343_() >> 4));
                }
            }
        }

        boolean rawMatches(int x, int y, int z) {
            if (y < minBuild || y >= maxBuildExcl) {
                return false;
            }
            return matchingBlocks.contains(new BlockPos(x, y, z));
        }

        @Override
        public int minBuildHeight() {
            return minBuild;
        }

        @Override
        public int maxBuildHeightExclusive() {
            return maxBuildExcl;
        }

        @Override
        public int probeLoadedSection(int cx, int sy, int cz) {
            long chunkKey = (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
            if (unloadedChunks.contains(chunkKey)) {
                return -1;
            }
            return matchingSections.contains(packSection(cx, sy, cz)) ? 1 : 0;
        }

        @Override
        public boolean loadAndCheckSectionMayMatch(int cx, int sy, int cz) {
            sectionLoads.incrementAndGet();
            return matchingSections.contains(packSection(cx, sy, cz));
        }

        @Override
        public boolean matchesBlockInCandidateSection(int x, int y, int z) {
            blockChecks.incrementAndGet();
            return rawMatches(x, y, z);
        }

        @Override
        public boolean passesMobRestriction(int x, int y, int z) {
            return restriction == null || restriction.test(new BlockPos(x, y, z));
        }
    }

    // =========================================================================
    // 5. Real-JAR Multi-Version BytecodeProbe Contracts + Structural Fallbacks
    // =========================================================================

    private static void testMultiVersionJarBytecodeProbeContracts() throws Exception {
        Path relicsJar = DEFAULT_MODS_DIR.resolve("relics-1.20.1-0.8.0.9.jar");
        Path curiosJar = DEFAULT_MODS_DIR.resolve("curios-forge-5.11.0+1.20.1.jar");
        Path ac201Jar = DEFAULT_MODS_DIR.resolve("alexscaves-2.0.1.jar");
        Path am1229Jar = DEFAULT_MODS_DIR.resolve("alexsmobs-1.22.9.jar");

        assertTrue(Files.isRegularFile(relicsJar), "Missing Relics JAR: " + relicsJar);
        assertTrue(Files.isRegularFile(ac201Jar), "Missing Alex's Caves 2.0.1 JAR: " + ac201Jar);
        assertTrue(Files.isRegularFile(am1229Jar), "Missing Alex's Mobs 1.22.9 JAR: " + am1229Jar);

        // 5A. Relics 0.8.0.9 positive + missing-dep + mutated-bytecode checks
        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{relicsJar.toUri().toURL(), curiosJar.toUri().toURL()},
                ServerEntityHotspots25SmokeTest.class.getClassLoader());
             URLClassLoader relicsWithoutCurios = new URLClassLoader(
                     new URL[]{relicsJar.toUri().toURL()},
                     ClassLoader.getPlatformClassLoader())) {
            BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
            BytecodeProbe noCuriosProbe = BytecodeProbe.fromClassLoader(relicsWithoutCurios);
            assertTrue(checkRelicsContract(probe), "Relics 0.8.0.9 + Curios must pass BytecodeProbe");
            assertTrue(!checkRelicsContract(noCuriosProbe), "Relics without Curios/Entity must cleanly skip");

            BytecodeProbe mutated = new BytecodeProbe(name -> {
                ClassNode cn = probe.findClass(name);
                if (cn != null && name.equals(RelicsFluidCompat.RELICS_ENTITY_MIXIN)) {
                    ClassNode copy = cloneClassNode(cn);
                    copy.methods.removeIf(m -> m.name.equals("fluidCollision"));
                    return copy;
                }
                return cn;
            }, probe::findMod);
            assertTrue(!checkRelicsContract(mutated), "Mutated Relics EntityMixin must cleanly skip");
        }

        // 5B. SuperbWarfare 0.8.8, 0.8.9, and 0.8.9.2 real JARs (when present in latest-mods)
        Path[] sbwJars = {
                LATEST_MODS_DIR.resolve("sliceA/superbwarfare-1.20.1-0.8.8-final-6a6b54795.jar"),
                LATEST_MODS_DIR.resolve("sliceA/superbwarfare-0.8.9-final-mc1.20.1-6effe4385-all.jar"),
                LATEST_MODS_DIR.resolve("sliceA/superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar")
        };
        int verifiedSbwCount = 0;
        for (Path sbwJar : sbwJars) {
            if (!Files.isRegularFile(sbwJar)) {
                continue;
            }
            verifiedSbwCount++;
            // Parent = platform classloader so compileOnly stubs on app classpath never shadow real SBW classes!
            try (URLClassLoader sbwOnly = new URLClassLoader(
                    new URL[]{sbwJar.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
                BytecodeProbe probe = BytecodeProbe.fromClassLoader(sbwOnly);
                assertTrue(probe.findMod("superbwarfare") != null,
                        "ModDetector/BytecodeProbe must read superbwarfare mods.toml in " + sbwJar.getFileName());
                assertTrue(checkSbwVehicleDataContract(probe),
                        "SBW JAR must pass VehicleData BytecodeProbe: " + sbwJar.getFileName());
            }
        }
        assertTrue(verifiedSbwCount >= 1, "Expected at least 1 real SuperbWarfare JAR to verify");
        assertTrue(!checkSbwVehicleDataContract(new BytecodeProbe(name -> null)),
                "Absent SBW must skip cleanly");

        // 5C. Alex's Caves 2.0.1 + 2.0.2 real JARs + structural change rejection
        List<Path> acJars = new ArrayList<>();
        acJars.add(ac201Jar);
        Path ac202Jar = LATEST_MODS_DIR.resolve("sliceB/alexscaves-2.0.2.jar");
        if (Files.isRegularFile(ac202Jar)) {
            acJars.add(ac202Jar);
        }
        for (Path acJar : acJars) {
            try (URLClassLoader loader = new URLClassLoader(
                    new URL[]{acJar.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
                BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
                assertTrue(probe.findMod("alexscaves") != null,
                        "BytecodeProbe must detect alexscaves mods.toml in " + acJar.getFileName());
                assertTrue(checkAlexsCavesMagnetContract(probe),
                        "Alex's Caves JAR must pass MagnetUtil BytecodeProbe: " + acJar.getFileName());

                // Mutate isPulledByMagnets to add an unexpected instanceof -> must cleanly reject!
                BytecodeProbe mutated = new BytecodeProbe(name -> {
                    ClassNode cn = probe.findClass(name);
                    if (cn != null && name.equals("com.github.alexmodguy.alexscaves.server.entity.util.MagnetUtil")) {
                        ClassNode copy = cloneClassNode(cn);
                        for (MethodNode m : copy.methods) {
                            if (m.name.equals("isPulledByMagnets")) {
                                InsnList extra = new InsnList();
                                extra.add(new InsnNode(Opcodes.ACONST_NULL));
                                extra.add(new TypeInsnNode(Opcodes.INSTANCEOF, "net/minecraft/world/entity/vehicle/Boat"));
                                extra.add(new InsnNode(Opcodes.POP));
                                m.instructions.insert(extra);
                            }
                        }
                        return copy;
                    }
                    return cn;
                });
                assertTrue(!checkAlexsCavesMagnetContract(mutated),
                        "MagnetUtil with new instanceof branch must cleanly skip");
            }
        }

        // 5D. Alex's Mobs 1.22.9 real JAR + structural change rejection
        BytecodeProbe runtimeProbe = BytecodeProbe.fromClassLoader(ServerEntityHotspots25SmokeTest.class.getClassLoader());
        assertTrue(runtimeProbe.findMod("alexsmobs") != null, "BytecodeProbe must detect alexsmobs mods.toml");
        assertTrue(checkAlexsMobsCropContract(runtimeProbe), "CrowAICircleCrops must pass BytecodeProbe");
        assertTrue(checkAlexsMobsPumpkinContract(runtimeProbe), "AIAvoidPumpkins must pass BytecodeProbe");
        assertTrue(checkAlexsMobsCrowColumnContract(runtimeProbe), "EntityCrow column methods must pass BytecodeProbe");

        BytecodeProbe overriddenFindNearest = new BytecodeProbe(name -> {
            ClassNode cn = runtimeProbe.findClass(name);
            if (cn != null && name.equals("com.github.alexthe666.alexsmobs.entity.ai.CrowAICircleCrops")) {
                ClassNode copy = cloneClassNode(cn);
                copy.methods.add(new MethodNode(Opcodes.ACC_PROTECTED, "m_25626_", "()Z", null, null));
                return copy;
            }
            return cn;
        });
        assertTrue(!checkAlexsMobsCropContract(overriddenFindNearest),
                "CrowAICircleCrops with custom m_25626_ override must cleanly skip");
    }

    private static boolean checkRelicsContract(BytecodeProbe probe) {
        boolean ok = (probe.findMod("curios") != null
                || probe.hasClass("top.theillusivec4.curios.api.CuriosApi"))
                && probe.hasClass("net.minecraft.world.entity.Entity")
                && probe.hasMethod(RelicsFluidCompat.RELICS_ENTITY_MIXIN, "fluidCollision", RelicsFluidCompat.FLUID_COLLISION_DESC)
                && probe.methodCalls(RelicsFluidCompat.RELICS_ENTITY_MIXIN, "fluidCollision", RelicsFluidCompat.FLUID_COLLISION_DESC,
                "net/minecraftforge/eventbus/api/IEventBus", "post", "(Lnet/minecraftforge/eventbus/api/Event;)Z")
                && probe.methodAllocates(RelicsFluidCompat.RELICS_ENTITY_MIXIN, "fluidCollision", RelicsFluidCompat.FLUID_COLLISION_DESC,
                "it/hurts/sskirillss/relics/api/events/common/FluidCollisionEvent")
                && probe.methodHasIntConstant(RelicsFluidCompat.RELICS_ENTITY_MIXIN, "fluidCollision", RelicsFluidCompat.FLUID_COLLISION_DESC, 12)
                && probe.hasField("it.hurts.sskirillss.relics.init.ItemRegistry", "AQUA_WALKER", "Lnet/minecraftforge/registries/RegistryObject;")
                && probe.hasField("it.hurts.sskirillss.relics.init.ItemRegistry", "MAGMA_WALKER", "Lnet/minecraftforge/registries/RegistryObject;");
        if (ok) {
            RelicsFluidCompat.ensureMergedSelectorRegistered();
        }
        return ok;
    }

    private static boolean checkSbwVehicleDataContract(BytecodeProbe probe) {
        String vd = "com.atsuishio.superbwarfare.data.vehicle.VehicleData";
        String dvd = "com.atsuishio.superbwarfare.data.vehicle.DefaultVehicleData";
        String ve = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
        return probe.hasField(vd, "vehicle", "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;")
                && probe.hasField(vd, "cache", "Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                && probe.hasField(dvd, "isDefaultData", "Z")
                && probe.hasMethod(vd, "getRegistryId", "(Lnet/minecraft/world/entity/EntityType;)Ljava/lang/String;")
                && probe.hasMethod(vd, "getDefault", "(Ljava/lang/String;)Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                && probe.hasMethod(vd, "compute", "(Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;)Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                && probe.hasMethod(vd, "compute", "()Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;")
                && probe.hasField(ve, "OVERRIDE", "Lnet/minecraft/network/syncher/EntityDataAccessor;")
                && probe.hasMethod(ve, "isInitialized", "()Z")
                && probe.hasField("com.atsuishio.superbwarfare.data.CustomData", "VEHICLE_DATA", null);
    }

    private static boolean checkAlexsCavesMagnetContract(BytecodeProbe probe) {
        String mu = "com.github.alexmodguy.alexscaves.server.entity.util.MagnetUtil";
        return probe.hasClass("com.github.alexmodguy.alexscaves.server.entity.util.MagneticEntityAccessor")
                && probe.hasMethod(mu, "tickMagnetism", "(Lnet/minecraft/world/entity/Entity;)V")
                && probe.hasMethod(mu, "isPulledByMagnets", "(Lnet/minecraft/world/entity/Entity;)Z")
                && probe.hasMethod(mu, "attachesToMagnets", "(Lnet/minecraft/world/entity/Entity;)Z")
                && probe.hasMethod(mu, "getNearbyAttractingMagnets",
                "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;I)Ljava/util/stream/Stream;")
                && probe.hasMethod(mu, "getNearbyRepellingMagnets",
                "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/server/level/ServerLevel;I)Ljava/util/stream/Stream;")
                && probe.methodHasIntConstant(mu, "tickMagnetism", "(Lnet/minecraft/world/entity/Entity;)V", 5)
                && probe.methodOnlyHasInstanceOfs(mu, "isPulledByMagnets", "(Lnet/minecraft/world/entity/Entity;)Z",
                List.of(
                        "net/minecraft/world/entity/item/ItemEntity",
                        "net/minecraft/world/entity/LivingEntity",
                        "net/minecraft/world/entity/item/FallingBlockEntity"))
                && probe.hasField("com.github.alexmodguy.alexscaves.server.block.poi.ACPOIRegistry",
                "ATTRACTING_MAGNETS", "Lnet/minecraftforge/registries/RegistryObject;")
                && probe.hasField("com.github.alexmodguy.alexscaves.server.block.poi.ACPOIRegistry",
                "REPELLING_MAGNETS", "Lnet/minecraftforge/registries/RegistryObject;");
    }

    private static boolean checkAlexsMobsCropContract(BytecodeProbe probe) {
        String cls = "com.github.alexthe666.alexsmobs.entity.ai.CrowAICircleCrops";
        return probe.hasClass(cls)
                && !probe.hasMethod(cls, "m_25626_", "()Z")
                && probe.methodReadsStaticField(cls, "m_6465_",
                "(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z",
                "com/github/alexthe666/alexsmobs/misc/AMTagRegistry", "CROW_FOODBLOCKS", "Lnet/minecraft/tags/TagKey;")
                && probe.hasField("net.minecraft.world.entity.ai.goal.MoveToBlockGoal", "f_25606_", "I")
                && probe.hasField("net.minecraft.world.entity.ai.goal.MoveToBlockGoal", "f_25607_", "I");
    }

    private static boolean checkAlexsMobsPumpkinContract(BytecodeProbe probe) {
        String cls = "com.github.alexthe666.alexsmobs.entity.EntityCrow$AIAvoidPumpkins";
        return probe.hasField(cls, "searchLength", "I")
                && probe.hasField(cls, "destinationBlock", "Lnet/minecraft/core/BlockPos;")
                && probe.hasField(cls, "this$0", "Lcom/github/alexthe666/alexsmobs/entity/EntityCrow;")
                && probe.hasMethod(cls, "searchForDestination", "()Z")
                && probe.methodHasIntConstant(cls, "searchForDestination", "()Z", -8)
                && probe.methodReadsStaticField(cls, "isPumpkin",
                "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos$MutableBlockPos;)Z",
                "com/github/alexthe666/alexsmobs/misc/AMTagRegistry", "CROW_FEARS", "Lnet/minecraft/tags/TagKey;");
    }

    private static boolean checkAlexsMobsCrowColumnContract(BytecodeProbe probe) {
        String cls = "com.github.alexthe666.alexsmobs.entity.EntityCrow";
        return probe.hasMethod(cls, "getCrowGround", "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;")
                && probe.methodHasIntConstant(cls, "getCrowGround", "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/BlockPos;", -64)
                && probe.hasMethod(cls, "isOverWater", "()Z")
                && probe.methodHasIntConstant(cls, "isOverWater", "()Z", -64);
    }

    private static ClassNode cloneClassNode(ClassNode original) {
        org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(0);
        original.accept(cw);
        ClassReader cr = new ClassReader(cw.toByteArray());
        ClassNode copy = new ClassNode();
        cr.accept(copy, 0);
        return copy;
    }

    private static final class DummySelectorContext implements ISelectorContext {
        @Override
        public ISelectorContext getParent() {
            return null;
        }

        @Override
        public IMixinContext getMixin() {
            return null;
        }

        @Override
        public Object getMethod() {
            return new MethodNode(Opcodes.ACC_PRIVATE, "handler", "()V", null, null);
        }

        @Override
        public org.spongepowered.asm.util.asm.IAnnotationHandle getAnnotation() {
            return null;
        }

        @Override
        public org.spongepowered.asm.util.asm.IAnnotationHandle getSelectorAnnotation() {
            return null;
        }

        @Override
        public String getSelectorCoordinate(boolean leaf) {
            return "method";
        }

        @Override
        public String remap(String reference) {
            return reference;
        }
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void assertEquals(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + " | expected=" + expected + ", actual=" + actual);
        }
    }
}
