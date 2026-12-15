package io.github.stannummc.stannum.resources;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import com.tacz.guns.client.model.bedrock.BedrockCubeBox;
import com.tacz.guns.client.model.bedrock.BedrockCubePerFace;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import com.tacz.guns.client.model.bedrock.BedrockPolygon;
import com.tacz.guns.client.resource.pojo.model.FaceUVsItem;
import com.tacz.guns.compat.ar.ARCompat;
import io.github.stannummc.stannum.compat.tacz.TacZDirectVertices;
import io.github.stannummc.stannum.compat.tacz.TacZLeafPoseReuse;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class PackedTacZGeometrySmokeTest {
    public static void main(String[] args) throws Exception {
        verifyRawBitsNormalComparison();
        verifyNullAdditionalQuaternionAndArGuards();

        var constructor = PoseStack.Pose.class.getDeclaredConstructor(Matrix4f.class, Matrix3f.class);
        constructor.setAccessible(true);
        var poses = List.of(
                constructor.newInstance(new Matrix4f(), new Matrix3f()),
                constructor.newInstance(new Matrix4f().translation(6, -2, 1).rotateX(0.45f).scale(1.7f, 0.6f, -2.0f),
                        new Matrix3f().rotationY(0.45f).scale(0.59f, 1.67f, -0.5f)),
                constructor.newInstance(new Matrix4f().perspective(0.9f, 1.5f, 0.01f, 500f), new Matrix3f()));
        List<BedrockCube> cubes = List.of(
                new BedrockCubeBox(1, 2, -3, 4, 5, 6, 7, 8, 0.25f, false, 32, 64),
                new BedrockCubeBox(1, 2, -3, 4, 5, 6, 7, 8, 0.25f, true, 32, 64),
                new BedrockCubeBox(1, 2, -0.0f, 2, -3, 0, 8, 7, 0, true, 16, 16),
                new BedrockCubePerFace(-1, 2, 3, 4, 5, 6, 0.25f, 32, 64, FaceUVsItem.singleSouthFace()));

        int totalVertices = 0;
        List<TestPackedCube> packedCubes = new ArrayList<>();
        for (BedrockCube cube : cubes) {
            var field = cube.getClass().getDeclaredField("polygons");
            field.setAccessible(true);
            BedrockPolygon[] polygons = (BedrockPolygon[]) field.get(cube);
            float[] packed = PackedTacZGeometry.pack(polygons);
            packedCubes.add(new TestPackedCube(cube, packed));
            for (PoseStack.Pose pose : poses) {
                List<List<Object>> expected = new ArrayList<>();
                List<List<Object>> actual = new ArrayList<>();
                List<List<Object>> nested = new ArrayList<>();
                List<List<Object>> expectedNested = new ArrayList<>();
                cube.compile(pose, record(expected, null), 42, 23, 0.2f, 0.4f, 0.6f, 0.8f);
                cube.compile(poses.get(1), record(expectedNested, null), 31, 19, 0.8f, 0.5f, 0.3f, 1.0f);
                var consumer = record(actual, () -> PackedTacZGeometry.render(packed, poses.get(1),
                        record(nested, null), 31, 19, 0.8f, 0.5f, 0.3f, 1.0f));
                PackedTacZGeometry.render(packed, pose, consumer, 42, 23, 0.2f, 0.4f, 0.6f, 0.8f);
                if (expected.isEmpty() || !expected.equals(actual) || !expectedNested.equals(nested)) {
                    throw new AssertionError("Packed geometry changed " + cube.getClass().getSimpleName());
                }
                totalVertices += actual.size() + nested.size();
            }
        }

        totalVertices += verifyPartCubeBatching(poses, packedCubes);
        System.out.println("PASS: identical packed and batched streams for " + totalVertices + " vertices.");
    }

    private static void verifyNullAdditionalQuaternionAndArGuards() {
        BedrockPart part = new BedrockPart("null_quat_test");
        part.additionalQuaternion = null;
        part.offsetX = 0.25f;
        part.x = 2.0f;
        part.xScale = 1.5f;
        PoseStack stack = new PoseStack();
        TacZLeafPoseReuse.translateAndRotateAndScale(part, stack);
        if (Math.abs(stack.m_85850_().m_252922_().m30() - (0.25f + 2.0f / 16.0f)) > 1.0e-5f) {
            throw new AssertionError("Null additionalQuaternion translation mismatch");
        }

        var captured = new ArrayList<List<Object>>();
        VertexConsumer proxyConsumer = record(captured, null);
        part.cubes.add(new BedrockCubeBox(0, 0, 0, 0, 0, 0, 16, 16, 0, false, 16, 16));
        boolean prevLoaded = ARCompat.LOADED;
        try {
            ARCompat.LOADED = false;
            if (!TacZDirectVertices.canUsePackedConsumer(proxyConsumer)) {
                throw new AssertionError("Proxy consumer must be allowed when AcceleratedRendering is absent");
            }
            if (!PackedTacZGeometry.tryRenderPartCubes(part.cubes, stack.m_85850_(), proxyConsumer,
                    0, 0, 1, 1, 1, 1) || captured.isEmpty()) {
                throw new AssertionError("Ordinary part rendering must still emit vertices");
            }
            captured.clear();
            ARCompat.LOADED = true;
            if (TacZDirectVertices.canUsePackedConsumer(proxyConsumer)) {
                throw new AssertionError("Non-BufferBuilder consumer (e.g. CulledMeshCollector) must bypass packed cubes when ARCompat.LOADED");
            }
            if (PackedTacZGeometry.tryRenderPartCubes(part.cubes, stack.m_85850_(), proxyConsumer,
                    0, 0, 1, 1, 1, 1) || !captured.isEmpty()) {
                throw new AssertionError("Part batching must use the same consumer guard and leave the stream untouched");
            }
        } finally {
            ARCompat.LOADED = prevLoaded;
        }
    }

    private static void verifyRawBitsNormalComparison() {
        Matrix3f a = new Matrix3f().rotationXYZ(0.3f, -0.7f, 1.1f);
        Matrix3f b = new Matrix3f(a);
        if (!PackedTacZGeometry.sameNormalMatrix(a, b)) {
            throw new AssertionError("Identical Matrix3f should match raw bits");
        }
        float[] snapshot = {a.m00, a.m01, a.m02, a.m10, a.m11, a.m12, a.m20, a.m21, a.m22};
        for (int index = 0; index < 9; index++) {
            Matrix3f mutated = new Matrix3f(a);
            mutated.set(index / 3, index % 3, snapshot[index] + 1e-6f);
            if (PackedTacZGeometry.sameNormalMatrix(a, mutated)) {
                throw new AssertionError("Mutated element " + index + " was not detected");
            }
        }

        Matrix3f posZero = new Matrix3f().identity();
        Matrix3f negZero = new Matrix3f().identity();
        negZero.m01 = -0.0f;
        if (PackedTacZGeometry.sameNormalMatrix(posZero, negZero)) {
            throw new AssertionError("Raw bits must conservatively distinguish +0.0f and -0.0f");
        }
        if (!PackedTacZGeometry.sameNormalMatrix(negZero, new Matrix3f(negZero))) {
            throw new AssertionError("Copied -0.0f Matrix3f should match raw bits");
        }

        Matrix3f nanA = new Matrix3f().identity();
        Matrix3f nanB = new Matrix3f().identity();
        nanA.m22 = Float.NaN;
        nanB.m22 = Float.NaN;
        if (!PackedTacZGeometry.sameNormalMatrix(nanA, nanB)) {
            throw new AssertionError("Canonical NaN raw bits should match without Float.isNaN branching");
        }
    }

    private static int verifyPartCubeBatching(List<PoseStack.Pose> poses, List<TestPackedCube> packedCubes)
            throws Exception {
        int checkedVertices = 0;

        // 0 cubes fast return
        ObjectArrayList<BedrockCube> empty = new ObjectArrayList<>();
        BatchRecordingTarget emptyTarget = new BatchRecordingTarget();
        PackedTacZGeometry.renderPartCubes(empty, poses.get(0), record(new ArrayList<>(), null),
                15, 0, 1f, 1f, 1f, 1f);
        if (!emptyTarget.requestedBatches.isEmpty()) {
            throw new AssertionError("Empty cubes should not reserve vertices");
        }

        // Batch sizes: 1 -> [24], 5 -> [120], 10 -> [240], 12 -> [240, 48]
        int[] counts = {1, 5, 10, 12};
        List<List<Integer>> expectedBatches = List.of(
                List.of(24),
                List.of(120),
                List.of(240),
                List.of(240, 48));
        for (int idx = 0; idx < counts.length; idx++) {
            int cubeCount = counts[idx];
            ObjectArrayList<BedrockCube> partCubes = new ObjectArrayList<>(cubeCount);
            for (int i = 0; i < cubeCount; i++) {
                partCubes.add(packedCubes.get(i % packedCubes.size()));
            }
            for (PoseStack.Pose pose : poses) {
                List<List<Object>> expectedStream = new ArrayList<>();
                for (BedrockCube c : partCubes) {
                    ((TestPackedCube) c).delegate.compile(
                            pose, record(expectedStream, null), 120, 7, 0.3f, 0.6f, 0.9f, 0.75f);
                }

                List<List<Object>> actualConsumer = new ArrayList<>();
                PackedTacZGeometry.renderPartCubes(partCubes, partCubes.size(), pose,
                        record(actualConsumer, null), null, 120, 7, 0.3f, 0.6f, 0.9f, 0.75f);
                if (!expectedStream.equals(actualConsumer)) {
                    throw new AssertionError("Consumer batch mismatch for count=" + cubeCount);
                }

                List<List<Object>> fallbackStream = new ArrayList<>();
                BatchRecordingTarget batchRecorder = new BatchRecordingTarget();
                PackedTacZGeometry.renderPartCubes(partCubes, partCubes.size(), pose,
                        record(fallbackStream, null), batchRecorder, 120, 7, 0.3f, 0.6f, 0.9f, 0.75f);
                if (!batchRecorder.requestedBatches.equals(expectedBatches.get(idx))) {
                    throw new AssertionError("Unexpected batch sizes " + batchRecorder.requestedBatches
                            + " vs " + expectedBatches.get(idx));
                }
                if (!expectedStream.equals(fallbackStream)) {
                    throw new AssertionError("Batch fallback stream mismatch for count=" + cubeCount);
                }
                checkedVertices += actualConsumer.size() + fallbackStream.size();
            }
        }

        // Mixed list: [shared, shared, expanded5Face, shared, unpacked, shared, shared, shared] -> batches [48, 24, 72]
        var polyField = BedrockCubeBox.class.getDeclaredField("polygons");
        polyField.setAccessible(true);
        BedrockCubeBox fiveFaceSource = new BedrockCubeBox(0, 1, 2, 3, 4, 5, 0, 0, 0f, false, 32, 32);
        BedrockPolygon[] fivePolygons = Arrays.copyOf((BedrockPolygon[]) polyField.get(fiveFaceSource), 5);
        polyField.set(fiveFaceSource, fivePolygons);
        float[] expandedPacked = PackedTacZGeometry.pack(fivePolygons);
        if (expandedPacked == null || expandedPacked.length == PackedTacZGeometry.SHARED_CUBE_COMPONENTS) {
            throw new AssertionError("Expected expanded layout for 5-polygon cube");
        }
        ObjectArrayList<BedrockCube> mixed = new ObjectArrayList<>(List.of(
                packedCubes.get(0),
                packedCubes.get(1),
                new TestPackedCube(fiveFaceSource, expandedPacked),
                packedCubes.get(2),
                packedCubes.get(3).delegate,
                packedCubes.get(0),
                packedCubes.get(1),
                packedCubes.get(2)));
        List<BedrockCube> rawOrder = List.of(
                packedCubes.get(0).delegate,
                packedCubes.get(1).delegate,
                fiveFaceSource,
                packedCubes.get(2).delegate,
                packedCubes.get(3).delegate,
                packedCubes.get(0).delegate,
                packedCubes.get(1).delegate,
                packedCubes.get(2).delegate);
        List<List<Object>> expectedMixed = new ArrayList<>();
        for (BedrockCube raw : rawOrder) {
            raw.compile(poses.get(1), record(expectedMixed, null), 99, 5, 0.5f, 0.5f, 0.5f, 1f);
        }

        List<List<Object>> actualMixed = new ArrayList<>();
        BatchRecordingTarget mixedRecorder = new BatchRecordingTarget();
        PackedTacZGeometry.renderPartCubes(mixed, mixed.size(), poses.get(1),
                record(actualMixed, null), mixedRecorder, 99, 5, 0.5f, 0.5f, 0.5f, 1f);
        boolean nativeArenaBatched = io.github.stannummc.stannum.natives.NativeEntityArena.isAvailable()
                && Boolean.parseBoolean(System.getProperty("stannum.taczNativeArena", "true"));
        List<Integer> expectedMixedBatches = nativeArenaBatched ? List.of(92, 72) : List.of(48, 24, 72);
        if (!mixedRecorder.requestedBatches.equals(expectedMixedBatches)) {
            throw new AssertionError("Unexpected mixed batches: " + mixedRecorder.requestedBatches
                    + " expected=" + expectedMixedBatches);
        }
        if (!expectedMixed.equals(actualMixed)) {
            throw new AssertionError("Mixed packed/expanded/unpacked cubes stream mismatch");
        }
        checkedVertices += actualMixed.size();
        return checkedVertices;
    }

    private static VertexConsumer record(List<List<Object>> target, Runnable onFirstVertex) {
        return (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("m_5954_")) {
                        throw new AssertionError("Unexpected vertex method " + method.getName());
                    }
                    target.add(List.of(args));
                    if (target.size() == 1 && onFirstVertex != null) {
                        onFirstVertex.run();
                    }
                    return null;
                });
    }

    private record TestPackedCube(BedrockCube delegate, float[] packed)
            implements BedrockCube, PackedTacZGeometry.Holder {
        @Override
        public float[] stannum$packedGeometry() {
            return packed;
        }

        @Override
        public void compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                            float red, float green, float blue, float alpha) {
            PackedTacZGeometry.render(packed, pose, consumer, light, overlay, red, green, blue, alpha);
        }
    }

    private static final class BatchRecordingTarget implements TacZModelBuffer {
        private final List<Integer> requestedBatches = new ArrayList<>();

        @Override
        public long stannum$reserveModelVertices(int vertices) {
            requestedBatches.add(vertices);
            return 0;
        }

        @Override
        public void stannum$commitModelVertices(int vertices) {
            throw new AssertionError("Should not commit when reserve returns 0");
        }
    }
}
