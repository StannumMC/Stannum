package io.github.stannummc.stannum;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import com.tacz.guns.client.model.bedrock.BedrockCubePerFace;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import com.tacz.guns.client.model.bedrock.BedrockVertex;
import com.tacz.guns.client.resource.pojo.model.FaceItem;
import com.tacz.guns.client.resource.pojo.model.FaceUVsItem;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import io.github.stannummc.stannum.compat.xaero.XaeroRenderRadarCompat;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import io.github.stannummc.stannum.resources.PackedTacZGeometry;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.caffeinemc.mods.sodium.api.util.ColorABGR;
import net.caffeinemc.mods.sodium.api.util.NormI8;
import net.caffeinemc.mods.sodium.api.vertex.format.common.ModelVertex;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.tree.ClassNode;
import xaero.map.palette.FastIntPalette;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class TacZPerFaceAndXaeroSmokeTest {
    private static final int EXPECTED_SHARED_BASE = 28;
    private static final int EXPECTED_SHARED_PER_FACE = 12;

    public static void main(String[] args) throws Exception {
        bootstrapOfflineModelVertex();
        var poseCtor = PoseStack.Pose.class.getDeclaredConstructor(Matrix4f.class, Matrix3f.class);
        poseCtor.setAccessible(true);
        List<PoseStack.Pose> poses = List.of(
                poseCtor.newInstance(new Matrix4f(), new Matrix3f()),
                poseCtor.newInstance(
                        new Matrix4f().translation(3.5f, -1.25f, 0.75f).rotateXYZ(0.35f, -0.6f, 0.2f).scale(1.4f, 0.8f, -1.5f),
                        new Matrix3f().rotationXYZ(0.35f, -0.6f, 0.2f)),
                poseCtor.newInstance(
                        new Matrix4f().translation(-4.0f, 2.0f, 5.0f).rotateY(1.1f),
                        new Matrix3f().rotationY(1.1f).scale(0.9f, 1.1f, -1.0f)));

        verifyZeroActiveFaces(poses);
        int checkedVertices = verifyPerFaceCountsAndDirectParity(poses);
        verifyXaeroGlowCacheAndInvalidation();
        verifyXaeroFastIntPaletteInvariant();
        verifyRadarOverrideDetection();
        verifyBytecodeProbesStockLatestAndMutated();

        System.out.println("PASS: TacZ per-face (0..6 faces, " + checkedVertices
                + " verified vertices) and Xaero WorldMap/Minimap smoke tests succeeded.");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void bootstrapOfflineModelVertex() throws Exception {
        var registry = net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatRegistry.instance();
        Field descField = registry.getClass().getDeclaredField("descriptions");
        descField.setAccessible(true);
        var descProxy = Proxy.newProxyInstance(
                net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription.class.getClassLoader(),
                new Class<?>[] {net.caffeinemc.mods.sodium.api.vertex.format.VertexFormatDescription.class},
                (p, m, a) -> 36);
        ((java.util.Map) descField.get(registry)).put(
                com.mojang.blaze3d.vertex.DefaultVertexFormat.f_85812_, descProxy);
    }

    private static void verifyZeroActiveFaces(List<PoseStack.Pose> poses) throws Exception {
        BedrockPolygon[] allNullSix = new BedrockPolygon[6];
        float[] packedSix = PackedTacZGeometry.pack(allNullSix);
        if (packedSix == null || packedSix.length != 0) {
            throw new AssertionError("Expected EMPTY_GEOMETRY (float[0]) for 6-null BedrockPolygon[], got "
                    + (packedSix == null ? "null" : packedSix.length));
        }
        float[] packedEmpty = PackedTacZGeometry.pack(new BedrockPolygon[0]);
        if (packedEmpty == null || packedEmpty.length != 0) {
            throw new AssertionError("Expected EMPTY_GEOMETRY for BedrockPolygon[0]");
        }
        if (PackedTacZGeometry.pack(null) != null) {
            throw new AssertionError("pack(null) must return null");
        }

        List<VertexRecord> emitted = new ArrayList<>();
        PackedTacZGeometry.render(packedSix, poses.get(1), captureConsumer(emitted), 240, 10, 1f, 1f, 1f, 1f);
        if (!emitted.isEmpty()) {
            throw new AssertionError("0-face packed geometry must emit 0 vertices");
        }

        AtomicInteger fallbackCompileCalls = new AtomicInteger();
        BedrockCube emptyHolderCube = new HolderTestCube(packedSix, fallbackCompileCalls);
        ObjectArrayList<BedrockCube> onlyEmpty = new ObjectArrayList<>(List.of(emptyHolderCube, emptyHolderCube));
        DirectNativeTarget nativeTarget = new DirectNativeTarget(64);
        try {
            PackedTacZGeometry.renderPartCubes(onlyEmpty, poses.get(0), captureConsumer(emitted),
                    240, 10, 1f, 1f, 1f, 1f);
            invokeRenderPartCubesWithTarget(onlyEmpty, poses.get(0), captureConsumer(emitted), nativeTarget,
                    240, 10, 1f, 1f, 1f, 1f);
            if (!emitted.isEmpty() || !nativeTarget.batches.isEmpty() || fallbackCompileCalls.get() != 0) {
                throw new AssertionError("All-empty part cubes must emit 0 vertices, 0 reservations, 0 fallback compiles");
            }
        } finally {
            nativeTarget.close();
        }
    }

    private static int verifyPerFaceCountsAndDirectParity(List<PoseStack.Pose> poses) throws Exception {
        int[] activeFaceCounts = {1, 3, 5, 6};
        int verifiedVertices = 0;
        List<BedrockCube> mixedBatchCubes = new ArrayList<>();
        List<BedrockPolygon[]> mixedReferencePolygons = new ArrayList<>();

        AtomicInteger unusedCompileCounter = new AtomicInteger();
        mixedBatchCubes.add(new HolderTestCube(PackedTacZGeometry.pack(new BedrockPolygon[6]), unusedCompileCounter));

        for (int faceCount : activeFaceCounts) {
            // Also verify real upstream BedrockCubePerFace with (6 - faceCount) FaceItem.EMPTY faces (9-corner path)
            BedrockCubePerFace fullEmptyPaddedCube = createUpstreamPerFaceCube(faceCount);
            float[] packedEmptyPadded = PackedTacZGeometry.pack(extractPolygons(fullEmptyPaddedCube));
            if (packedEmptyPadded == null || packedEmptyPadded.length != EXPECTED_SHARED_BASE + 6 * EXPECTED_SHARED_PER_FACE) {
                throw new AssertionError("Expected 100-float shared layout for FaceItem.EMPTY-padded BedrockCubePerFace");
            }
            List<VertexRecord> expectedPadded = new ArrayList<>();
            List<VertexRecord> actualPadded = new ArrayList<>();
            fullEmptyPaddedCube.compile(poses.get(1), captureConsumer(expectedPadded), 240, 10, 0.5f, 0.6f, 0.7f, 1f);
            PackedTacZGeometry.render(packedEmptyPadded, poses.get(1), captureConsumer(actualPadded), 240, 10, 0.5f, 0.6f, 0.7f, 1f);
            if (!expectedPadded.equals(actualPadded)) {
                throw new AssertionError("Mismatch on FaceItem.EMPTY-padded BedrockCubePerFace for faceCount=" + faceCount);
            }
            verifiedVertices += actualPadded.size();

            // Now test BedrockPolygon[6] where (6 - faceCount) culled faces are null!
            BedrockPolygon[] sharedPolygons = createNullCulledPolygons(fullEmptyPaddedCube, faceCount);
            int actualNonNull = countNonNull(sharedPolygons);
            if (actualNonNull != faceCount) {
                throw new AssertionError("Expected " + faceCount + " non-null faces, got " + actualNonNull);
            }

            // Variant A: shared corner Vector3f references with null culled faces
            float[] packedSharedRefs = PackedTacZGeometry.pack(sharedPolygons);
            int expectedLength = EXPECTED_SHARED_BASE + faceCount * EXPECTED_SHARED_PER_FACE;
            if (packedSharedRefs == null || packedSharedRefs.length != expectedLength) {
                throw new AssertionError("Expected compact shared length " + expectedLength
                        + " for faceCount=" + faceCount + ", got "
                        + (packedSharedRefs == null ? "null" : packedSharedRefs.length));
            }

            // Variant B: cloned polygons with fresh Vector3f instances having bit-identical coordinates
            BedrockPolygon[] distinctRefPolygons = cloneWithDistinctVectorInstances(sharedPolygons);
            float[] packedDistinctRefs = PackedTacZGeometry.pack(distinctRefPolygons);
            if (packedDistinctRefs == null || packedDistinctRefs.length != expectedLength) {
                throw new AssertionError("Distinct Vector3f instances with equal bits must deduplicate to shared layout");
            }

            mixedBatchCubes.add(new HolderTestCube(packedSharedRefs, unusedCompileCounter));
            mixedReferencePolygons.add(sharedPolygons);

            for (float[] candidate : List.of(packedSharedRefs, packedDistinctRefs)) {
                for (PoseStack.Pose pose : poses) {
                    int light = 0x00F00080;
                    int overlay = 0x000A0003;
                    float r = 0.25f, g = 0.55f, b = 0.85f, a = 0.9f;

                    List<VertexRecord> expected = new ArrayList<>();
                    compileReferenceNullSafe(sharedPolygons, pose, captureConsumer(expected), light, overlay, r, g, b, a);
                    if (expected.size() != faceCount * 4) {
                        throw new AssertionError("Unexpected reference vertex count " + expected.size());
                    }

                    // Generic VertexConsumer path (target == null, e.g. Oculus FullyBufferedMultiBufferSource)
                    List<VertexRecord> consumerActual = new ArrayList<>();
                    PackedTacZGeometry.render(candidate, pose, captureConsumer(consumerActual),
                            light, overlay, r, g, b, a);
                    if (!expected.equals(consumerActual)) {
                        throw new AssertionError("VertexConsumer mismatch for faceCount=" + faceCount);
                    }

                    // Direct TacZModelBuffer path (SodiumBufferBuilder / ModelVertex.write)
                    ObjectArrayList<BedrockCube> single = new ObjectArrayList<>(
                            List.of(new HolderTestCube(candidate, unusedCompileCounter)));
                    DirectNativeTarget directTarget = new DirectNativeTarget(faceCount * 4 + 8);
                    try {
                        List<VertexRecord> unexpectedFallback = new ArrayList<>();
                        invokeRenderPartCubesWithTarget(single, pose, captureConsumer(unexpectedFallback),
                                directTarget, light, overlay, r, g, b, a);
                        if (!unexpectedFallback.isEmpty()) {
                            throw new AssertionError("Direct buffer path fell back to VertexConsumer");
                        }
                        if (!directTarget.batches.equals(List.of(faceCount * 4))) {
                            throw new AssertionError("Unexpected direct reservation " + directTarget.batches);
                        }
                        assertDirectMatchesExpected(directTarget.readWrittenVertices(), expected,
                                ColorABGR.pack(r, g, b, a));
                    } finally {
                        directTarget.close();
                    }
                    verifiedVertices += expected.size() * 2;
                }
            }
        }

        // Verify -0.0f vs +0.0f raw-bits distinction in corner deduplication
        verifySignedZeroPositionDistinction();

        // Verify mixed [0, 1, 3, 5, 6]-face cubes coalesce into a single 60-vertex direct batch (4+12+20+24 = 60)
        ObjectArrayList<BedrockCube> mixedList = new ObjectArrayList<>(mixedBatchCubes);
        for (PoseStack.Pose pose : poses) {
            List<VertexRecord> expectedMixed = new ArrayList<>();
            for (BedrockPolygon[] ref : mixedReferencePolygons) {
                compileReferenceNullSafe(ref, pose, captureConsumer(expectedMixed), 200, 7, 0.7f, 0.4f, 0.2f, 1.0f);
            }
            DirectNativeTarget mixedTarget = new DirectNativeTarget(128);
            try {
                List<VertexRecord> unexpected = new ArrayList<>();
                invokeRenderPartCubesWithTarget(mixedList, pose, captureConsumer(unexpected),
                        mixedTarget, 200, 7, 0.7f, 0.4f, 0.2f, 1.0f);
                if (!mixedTarget.batches.equals(List.of(60)) || unusedCompileCounter.get() != 0 || !unexpected.isEmpty()) {
                    throw new AssertionError("Expected single [60] batch for [0,1,3,5,6]-face cubes, got "
                            + mixedTarget.batches);
                }
                assertDirectMatchesExpected(mixedTarget.readWrittenVertices(), expectedMixed,
                        ColorABGR.pack(0.7f, 0.4f, 0.2f, 1.0f));
                verifiedVertices += expectedMixed.size();
            } finally {
                mixedTarget.close();
            }
        }

        // Verify > 256 vertex split with variable face counts: twenty-two 3-face cubes (12v each): 21*12 = 252 <= 256, + 12 -> [252, 12]
        BedrockCube threeFacePacked = mixedBatchCubes.get(2); // index 0=0-face, 1=1-face, 2=3-face
        ObjectArrayList<BedrockCube> manyThreeFace = new ObjectArrayList<>();
        for (int i = 0; i < 22; i++) {
            manyThreeFace.add(threeFacePacked);
        }
        DirectNativeTarget splitTarget = new DirectNativeTarget(300);
        try {
            invokeRenderPartCubesWithTarget(manyThreeFace, poses.get(0), captureConsumer(new ArrayList<>()),
                    splitTarget, 150, 0, 1f, 1f, 1f, 1f);
            if (!splitTarget.batches.equals(List.of(252, 12))) {
                throw new AssertionError("Expected [252, 12] batches for 22x 3-face cubes, got " + splitTarget.batches);
            }
            verifiedVertices += 264;
        } finally {
            splitTarget.close();
        }

        return verifiedVertices;
    }

    private static void verifySignedZeroPositionDistinction() throws Exception {
        BedrockPolygon[] polys = new BedrockPolygon[6];
        Constructor<BedrockVertex> vCtor = BedrockVertex.class.getDeclaredConstructor(
                float.class, float.class, float.class, float.class, float.class);
        vCtor.setAccessible(true);
        BedrockVertex vPosZero = vCtor.newInstance(0.0f, 1.0f, 2.0f, 0.1f, 0.2f);
        BedrockVertex vNegZero = vCtor.newInstance(-0.0f, 1.0f, 2.0f, 0.3f, 0.4f);
        BedrockVertex v2 = vCtor.newInstance(1.0f, 1.0f, 2.0f, 0.5f, 0.6f);
        BedrockVertex v3 = vCtor.newInstance(1.0f, 0.0f, 2.0f, 0.7f, 0.8f);
        polys[0] = createPolygon(new BedrockVertex[] {vPosZero, vNegZero, v2, v3}, new Vector3f(0, 0, 1));
        float[] packed = PackedTacZGeometry.pack(polys);
        if (packed == null || (int) packed[0] != 4) {
            throw new AssertionError("Expected +0.0f and -0.0f corners to remain distinct (4 corners), got "
                    + (packed == null ? "null" : (int) packed[0]));
        }
    }

    private static void verifyXaeroGlowCacheAndInvalidation() {
        XaeroRenderRadarCompat.invalidateGlowCache();
        Object stateStone = new Object();
        Object stateLantern = new Object();
        AtomicInteger stoneCalls = new AtomicInteger();
        AtomicInteger lanternCalls = new AtomicInteger();

        for (int i = 0; i < 500; i++) {
            int s = XaeroRenderRadarCompat.getCachedIntByIdentity(stateStone, () -> {
                stoneCalls.incrementAndGet();
                return 0;
            });
            int l = XaeroRenderRadarCompat.getCachedIntByIdentity(stateLantern, () -> {
                lanternCalls.incrementAndGet();
                return 15;
            });
            if (s != 0 || l != 15) {
                throw new AssertionError("Unexpected cached light emission values: " + s + ", " + l);
            }
        }
        if (stoneCalls.get() != 1 || lanternCalls.get() != 1) {
            throw new AssertionError("Expected exactly 1 supplier call per BlockState key, got "
                    + stoneCalls.get() + " and " + lanternCalls.get());
        }

        XaeroRenderRadarCompat.invalidateGlowCache();
        int afterInvalidate = XaeroRenderRadarCompat.getCachedIntByIdentity(stateLantern, () -> {
            lanternCalls.incrementAndGet();
            return 7;
        });
        if (afterInvalidate != 7 || lanternCalls.get() != 2) {
            throw new AssertionError("invalidateGlowCache() failed to evict stale value");
        }
    }

    private static void verifyXaeroFastIntPaletteInvariant() {
        FastIntPalette palette = FastIntPalette.Builder.begin().setMaxCountPerElement(64).build();
        for (int i = 0; i < 32; i++) {
            int idx = palette.add(1000 + i);
            if (idx != i || palette.getSize() != palette.getNonNullCount()) {
                throw new AssertionError("Dense palette invariant violated at i=" + i);
            }
        }
        if (palette.add(1005) != 5) {
            throw new AssertionError("Existing palette lookup mismatch");
        }
        palette.remove(5);
        if (palette.getSize() <= palette.getNonNullCount()) {
            throw new AssertionError("Mid-palette remove(5) must create a null hole (size > nonNullCount)");
        }
        int reused = palette.add(9999);
        if (reused != 5 || palette.getSize() != palette.getNonNullCount()) {
            throw new AssertionError("Expected hole at index 5 to be reused and restore dense invariant, got " + reused);
        }
        palette.addNull();
        if (palette.getSize() <= palette.getNonNullCount()) {
            throw new AssertionError("addNull() must make size > nonNullCount");
        }
        int filledNull = palette.add(8888);
        if (filledNull != 32 || palette.getSize() != palette.getNonNullCount()) {
            throw new AssertionError("Expected trailing null slot 32 to be reused, got " + filledNull);
        }
    }

    private static void verifyRadarOverrideDetection() {
        if (XaeroRenderRadarCompat.overridesIsInvisibleTo(Entity.class)) {
            throw new AssertionError("Base Entity.class must not be marked as overriding m_20177_");
        }
        if (XaeroRenderRadarCompat.overridesIsInvisibleTo(Zombie.class)) {
            throw new AssertionError("Vanilla Zombie.class must not override m_20177_");
        }
        if (!XaeroRenderRadarCompat.overridesIsInvisibleTo(CustomInvisibleEntity.class)) {
            throw new AssertionError("Subclass overriding m_20177_ must be detected");
        }
    }

    private static void verifyBytecodeProbesStockLatestAndMutated() throws Exception {
        // 1. Dependency missing -> all predicates false without loading classes
        BytecodeProbe emptyProbe = new BytecodeProbe(name -> null);
        if (matchesGlowMixin(emptyProbe) || matchesPaletteMixin(emptyProbe) || matchesRadarMixin(emptyProbe)) {
            throw new AssertionError("Predicates must evaluate to false when Xaero mods are absent");
        }

        // 2. Stock classpath JARs (Xaero World Map 1.39.4, Xaero Minimap 25.2.0, TacZ 1.1.7)
        BytecodeProbe stockProbe = BytecodeProbe.fromClassLoader(TacZPerFaceAndXaeroSmokeTest.class.getClassLoader());
        if (!matchesGlowMixin(stockProbe)) {
            throw new AssertionError("XaeroWorldMapGlowMixin predicate failed on stock World Map 1.39.4");
        }
        if (!matchesPaletteMixin(stockProbe)) {
            throw new AssertionError("XaeroWorldMapPaletteMixin predicate failed on stock World Map 1.39.4");
        }
        if (!matchesRadarMixin(stockProbe)) {
            throw new AssertionError("XaeroMinimapRadarMixin predicate failed on stock Minimap 25.2.0");
        }

        // 3. Latest upstream JARs if available in the fixture directory
        Path latestWorldMap = TestPaths.fixtures().resolve("sliceC/xaeroworldmap-forge-1.20.1-1.47.0.jar");
        Path latestMinimap = TestPaths.fixtures().resolve("sliceC/xaerominimap-forge-1.20.1-26.6.0.jar");
        Path latestTacZ = TestPaths.fixtures().resolve("sliceA/tacz-forge-1.20.1-1.2.0-hotfix.jar");
        if (Files.isRegularFile(latestWorldMap) && Files.isRegularFile(latestMinimap)) {
            try (URLClassLoader latestLoader = new URLClassLoader(new URL[] {
                    latestWorldMap.toUri().toURL(),
                    latestMinimap.toUri().toURL()
            }, null)) {
                BytecodeProbe latestProbe = BytecodeProbe.fromClassLoader(latestLoader);
                if (!matchesGlowMixin(latestProbe)) {
                    throw new AssertionError("XaeroWorldMapGlowMixin predicate failed on World Map 1.47.0");
                }
                if (!matchesPaletteMixin(latestProbe)) {
                    throw new AssertionError("XaeroWorldMapPaletteMixin predicate failed on World Map 1.47.0");
                }
                if (!matchesRadarMixin(latestProbe)) {
                    throw new AssertionError("XaeroMinimapRadarMixin predicate failed on Minimap 26.6.0");
                }
            }
        }
        if (Files.isRegularFile(latestTacZ)) {
            try (URLClassLoader latestTacZLoader = new URLClassLoader(new URL[] {latestTacZ.toUri().toURL()}, null)) {
                BytecodeProbe latestTacZProbe = BytecodeProbe.fromClassLoader(latestTacZLoader);
                ClassNode perFaceNode = latestTacZProbe.findClass("com.tacz.guns.client.model.bedrock.BedrockCubePerFace");
                long initCount = perFaceNode.methods.stream().filter(m -> m.name.equals("<init>")).count();
                if (initCount < 2) {
                    throw new AssertionError("Expected overloaded <init> in TacZ 1.2.0 BedrockCubePerFace");
                }
            }
        }

        // 4. Mutated structure -> affected predicate returns false while unaffected predicates remain true
        BytecodeProbe mutatedProbe = new BytecodeProbe(name -> {
            ClassNode node = stockProbe.findClass(name);
            if (node == null) {
                return null;
            }
            if (name.equals("xaero.map.MapWriter")) {
                ClassNode copy = new ClassNode();
                node.accept(copy);
                copy.methods.removeIf(m -> m.name.equals("isGlowing"));
                return copy;
            }
            return node;
        });
        if (matchesGlowMixin(mutatedProbe)) {
            throw new AssertionError("Mutated MapWriter without isGlowing must disable XaeroWorldMapGlowMixin");
        }
        if (!matchesPaletteMixin(mutatedProbe)) {
            throw new AssertionError("Unrelated FastIntPalette optimization must remain enabled when MapWriter mutates");
        }
    }

    private static boolean matchesGlowMixin(BytecodeProbe probe) {
        return probe.methodCallsOnce(
                "xaero.map.MapWriter",
                "isGlowing",
                "(Lnet/minecraft/world/level/block/state/BlockState;)Z",
                "net/minecraft/world/level/block/state/BlockState",
                "m_60791_",
                "()I")
                && probe.hasMethod("xaero.map.MapWriter", "requestCachedColoursClear", "()V");
    }

    private static boolean matchesPaletteMixin(BytecodeProbe probe) {
        return probe.hasField("xaero.map.palette.FastIntPalette", "indexHelper",
                "Lit/unimi/dsi/fastutil/ints/Int2IntMap;")
                && probe.hasField("xaero.map.palette.FastIntPalette", "elements", "Ljava/util/List;")
                && probe.methodCalls("xaero.map.palette.FastIntPalette", "add", "(I)I",
                "java/util/List", "size", "()I");
    }

    private static boolean matchesRadarMixin(BytecodeProbe probe) {
        return probe.hasMethod(
                "xaero.hud.minimap.radar.state.RadarStateUpdater",
                "update",
                "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)V")
                && probe.methodCallsOnce(
                "xaero.hud.minimap.radar.state.RadarStateUpdater",
                "isInvisibleTo",
                "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/player/Player;)Z",
                "net/minecraft/world/entity/Entity",
                "m_20177_",
                "(Lnet/minecraft/world/entity/player/Player;)Z");
    }

    private static BedrockCubePerFace createUpstreamPerFaceCube(int activeFaces) throws Exception {
        FaceUVsItem faces = new FaceUVsItem();
        String[] fieldNames = {"north", "south", "east", "west", "up", "down"};
        for (int i = 0; i < fieldNames.length; i++) {
            Field f = FaceUVsItem.class.getDeclaredField(fieldNames[i]);
            f.setAccessible(true);
            if (i < activeFaces) {
                f.set(faces, createFaceItem(i * 2.0f + 1.0f, i * 3.0f + 2.0f, 4.0f + i, 5.0f + i));
            } else {
                f.set(faces, null);
            }
        }
        return new BedrockCubePerFace(-2.0f, 1.5f, 3.0f, 4.0f, 5.0f, 6.0f, 0.125f, 64.0f, 64.0f, faces);
    }

    private static BedrockPolygon[] createNullCulledPolygons(BedrockCubePerFace source, int activeFaces)
            throws Exception {
        BedrockPolygon[] orig = extractPolygons(source);
        BedrockPolygon[] culled = new BedrockPolygon[orig.length];
        // Null out (6 - activeFaces) slots at varied indices to exercise non-contiguous null faces
        int kept = 0;
        int[] indices = {0, 2, 4, 1, 5, 3};
        for (int idx : indices) {
            if (kept < activeFaces && orig[idx] != null) {
                culled[idx] = orig[idx];
                kept++;
            }
        }
        return culled;
    }

    private static void compileReferenceNullSafe(BedrockPolygon[] polygons, PoseStack.Pose pose,
                                                 VertexConsumer consumer, int light, int overlay,
                                                 float red, float green, float blue, float alpha) {
        Matrix4f matrix = pose.m_252922_();
        Matrix3f normalMatrix = pose.m_252943_();
        for (BedrockPolygon polygon : polygons) {
            if (polygon == null) {
                continue;
            }
            Vector3f normal = new Vector3f(polygon.normal);
            normal.mul(normalMatrix);
            float nx = normal.x();
            float ny = normal.y();
            float nz = normal.z();
            for (BedrockVertex vertex : polygon.vertices) {
                float x = vertex.pos.x() / 16.0f;
                float y = vertex.pos.y() / 16.0f;
                float z = vertex.pos.z() / 16.0f;
                org.joml.Vector4f vec = new org.joml.Vector4f(x, y, z, 1.0f);
                vec.mul(matrix);
                consumer.m_5954_(vec.x(), vec.y(), vec.z(), red, green, blue, alpha,
                        vertex.u, vertex.v, overlay, light, nx, ny, nz);
            }
        }
    }

    private static FaceItem createFaceItem(float u, float v, float uw, float vh) throws Exception {
        FaceItem item = new FaceItem();
        Field uvField = FaceItem.class.getDeclaredField("uv");
        Field uvSizeField = FaceItem.class.getDeclaredField("uvSize");
        uvField.setAccessible(true);
        uvSizeField.setAccessible(true);
        uvField.set(item, new float[] {u, v});
        uvSizeField.set(item, new float[] {uw, vh});
        return item;
    }

    private static BedrockPolygon[] extractPolygons(BedrockCubePerFace cube) throws Exception {
        Field f = BedrockCubePerFace.class.getDeclaredField("polygons");
        f.setAccessible(true);
        return (BedrockPolygon[]) f.get(cube);
    }

    private static int countNonNull(BedrockPolygon[] polygons) {
        int c = 0;
        for (BedrockPolygon p : polygons) {
            if (p != null) {
                c++;
            }
        }
        return c;
    }

    private static BedrockPolygon[] cloneWithDistinctVectorInstances(BedrockPolygon[] source) throws Exception {
        Constructor<BedrockVertex> vCtor = BedrockVertex.class.getDeclaredConstructor(
                Vector3f.class, float.class, float.class);
        vCtor.setAccessible(true);
        BedrockPolygon[] cloned = new BedrockPolygon[source.length];
        for (int i = 0; i < source.length; i++) {
            BedrockPolygon poly = source[i];
            if (poly == null) {
                continue;
            }
            BedrockVertex[] verts = new BedrockVertex[poly.vertices.length];
            for (int v = 0; v < verts.length; v++) {
                BedrockVertex orig = poly.vertices[v];
                verts[v] = vCtor.newInstance(
                        new Vector3f(orig.pos.x(), orig.pos.y(), orig.pos.z()),
                        orig.u,
                        orig.v);
            }
            cloned[i] = createPolygon(verts, new Vector3f(poly.normal.x(), poly.normal.y(), poly.normal.z()));
        }
        return cloned;
    }

    private static BedrockPolygon createPolygon(BedrockVertex[] exactVertices, Vector3f exactNormal) {
        BedrockVertex[] seed = new BedrockVertex[exactVertices.length];
        System.arraycopy(exactVertices, 0, seed, 0, exactVertices.length);
        BedrockPolygon poly = new BedrockPolygon(seed, 0f, 0f, 1f, 1f, 16f, 16f, false, Direction.SOUTH);
        System.arraycopy(exactVertices, 0, poly.vertices, 0, exactVertices.length);
        poly.normal.set(exactNormal);
        return poly;
    }

    private static void invokeRenderPartCubesWithTarget(List<BedrockCube> cubes, PoseStack.Pose pose,
                                                        VertexConsumer consumer, TacZModelBuffer target,
                                                        int light, int overlay,
                                                        float r, float g, float b, float a) throws Exception {
        var method = PackedTacZGeometry.class.getDeclaredMethod(
                "renderPartCubes",
                List.class, int.class, PoseStack.Pose.class, VertexConsumer.class,
                TacZModelBuffer.class, int.class, int.class,
                float.class, float.class, float.class, float.class);
        method.setAccessible(true);
        method.invoke(null, cubes, cubes.size(), pose, consumer, target, light, overlay, r, g, b, a);
    }

    private static void assertDirectMatchesExpected(List<DirectVertexRecord> actual,
                                                    List<VertexRecord> expected,
                                                    int expectedAbgr) {
        if (actual.size() != expected.size()) {
            throw new AssertionError("Direct vertex count " + actual.size() + " != expected " + expected.size());
        }
        Vector3f tmpNormal = new Vector3f();
        for (int i = 0; i < expected.size(); i++) {
            VertexRecord exp = expected.get(i);
            DirectVertexRecord act = actual.get(i);
            int expectedNormal = NormI8.pack(tmpNormal.set(
                    Float.intBitsToFloat(exp.nxBits),
                    Float.intBitsToFloat(exp.nyBits),
                    Float.intBitsToFloat(exp.nzBits)));
            if (act.xBits != exp.xBits || act.yBits != exp.yBits || act.zBits != exp.zBits
                    || act.uBits != exp.uBits || act.vBits != exp.vBits
                    || act.color != expectedAbgr
                    || act.overlay != exp.overlay
                    || act.light != exp.light
                    || act.normal != expectedNormal) {
                throw new AssertionError("Direct vertex mismatch at index " + i + ": actual=" + act + " expected=" + exp);
            }
        }
    }

    private static VertexConsumer captureConsumer(List<VertexRecord> sink) {
        return (VertexConsumer) Proxy.newProxyInstance(
                VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("m_5954_")) {
                        throw new AssertionError("Unexpected VertexConsumer call: " + method.getName());
                    }
                    sink.add(new VertexRecord(
                            Float.floatToRawIntBits((Float) args[0]),
                            Float.floatToRawIntBits((Float) args[1]),
                            Float.floatToRawIntBits((Float) args[2]),
                            Float.floatToRawIntBits((Float) args[3]),
                            Float.floatToRawIntBits((Float) args[4]),
                            Float.floatToRawIntBits((Float) args[5]),
                            Float.floatToRawIntBits((Float) args[6]),
                            Float.floatToRawIntBits((Float) args[7]),
                            Float.floatToRawIntBits((Float) args[8]),
                            (Integer) args[9],
                            (Integer) args[10],
                            Float.floatToRawIntBits((Float) args[11]),
                            Float.floatToRawIntBits((Float) args[12]),
                            Float.floatToRawIntBits((Float) args[13])));
                    return null;
                });
    }

    private record VertexRecord(
            int xBits, int yBits, int zBits,
            int rBits, int gBits, int bBits, int aBits,
            int uBits, int vBits,
            int overlay, int light,
            int nxBits, int nyBits, int nzBits) {}

    private record DirectVertexRecord(
            int xBits, int yBits, int zBits,
            int color, int uBits, int vBits,
            int overlay, int light, int normal) {}

    private static final class HolderTestCube implements BedrockCube, PackedTacZGeometry.Holder {
        private final float[] packed;
        private final AtomicInteger fallbackCompileCalls;

        HolderTestCube(float[] packed, AtomicInteger fallbackCompileCalls) {
            this.packed = packed;
            this.fallbackCompileCalls = fallbackCompileCalls;
        }

        @Override
        public float[] stannum$packedGeometry() {
            return packed;
        }

        @Override
        public void compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                            float red, float green, float blue, float alpha) {
            fallbackCompileCalls.incrementAndGet();
        }
    }

    private static final class DirectNativeTarget implements TacZModelBuffer, AutoCloseable {
        private final ByteBuffer buffer;
        private final long baseAddress;
        private final int capacityVertices;
        private int committedVertices;
        private int pendingVertices = -1;
        final List<Integer> batches = new ArrayList<>();

        DirectNativeTarget(int capacityVertices) {
            this.capacityVertices = capacityVertices;
            this.buffer = ByteBuffer.allocateDirect(capacityVertices * ModelVertex.STRIDE)
                    .order(ByteOrder.nativeOrder());
            this.baseAddress = MemoryUtil.memAddress(this.buffer);
        }

        @Override
        public long stannum$reserveModelVertices(int vertices) {
            if (vertices <= 0 || committedVertices + vertices > capacityVertices) {
                throw new AssertionError("Invalid vertex reservation: " + vertices);
            }
            batches.add(vertices);
            pendingVertices = vertices;
            return baseAddress + (long) committedVertices * ModelVertex.STRIDE;
        }

        @Override
        public void stannum$commitModelVertices(int vertices) {
            if (vertices != pendingVertices) {
                throw new AssertionError("Commit mismatch: expected " + pendingVertices + ", got " + vertices);
            }
            committedVertices += vertices;
            pendingVertices = -1;
        }

        List<DirectVertexRecord> readWrittenVertices() {
            List<DirectVertexRecord> out = new ArrayList<>(committedVertices);
            for (int i = 0; i < committedVertices; i++) {
                int base = i * ModelVertex.STRIDE;
                out.add(new DirectVertexRecord(
                        buffer.getInt(base),
                        buffer.getInt(base + 4),
                        buffer.getInt(base + 8),
                        buffer.getInt(base + 12),
                        buffer.getInt(base + 16),
                        buffer.getInt(base + 20),
                        buffer.getInt(base + 24),
                        buffer.getInt(base + 28),
                        buffer.getInt(base + 32)));
            }
            return out;
        }

        @Override
        public void close() {
            // Direct ByteBuffer is GC-managed; nothing extra required.
        }
    }

    private static abstract class CustomInvisibleEntity extends Entity {
        CustomInvisibleEntity(EntityType<?> type, Level level) {
            super(type, level);
        }

        @Override
        public boolean m_20177_(Player player) {
            return true;
        }

        @Override
        protected void m_8097_() {}

        @Override
        protected void m_7378_(CompoundTag tag) {}

        @Override
        protected void m_7380_(CompoundTag tag) {}
    }
}
