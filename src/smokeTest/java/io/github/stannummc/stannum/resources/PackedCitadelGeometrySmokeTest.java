package io.github.stannummc.stannum.resources;

import com.github.alexthe666.citadel.client.model.AdvancedModelBox;
import com.github.alexthe666.citadel.client.model.TabulaModelRenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.stannummc.stannum.compat.tacz.TacZModelBuffer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class PackedCitadelGeometrySmokeTest {
    public static void main(String[] args) throws Exception {
        verifyRawBitsNormalComparison();
        verifyBoneTransformEquivalence();

        var poseCtor = PoseStack.Pose.class.getDeclaredConstructor(Matrix4f.class, Matrix3f.class);
        poseCtor.setAccessible(true);
        List<PoseStack.Pose> poses = List.of(
                poseCtor.newInstance(new Matrix4f(), new Matrix3f()),
                poseCtor.newInstance(
                        new Matrix4f().translation(-3.2f, 1.8f, 9.5f).rotateXYZ(0.35f, -0.82f, 1.14f).scale(1.4f, 0.8f, -1.2f),
                        new Matrix3f().rotationXYZ(0.35f, -0.82f, 1.14f).scale(0.71f, 1.25f, -0.83f)),
                poseCtor.newInstance(
                        new Matrix4f().perspective(1.05f, 1.77f, 0.05f, 256.0f),
                        new Matrix3f().rotationY(-1.9f)));

        AdvancedModelBox dummyBox = allocateDummyAdvancedModelBox();
        Method doRender = AdvancedModelBox.class.getDeclaredMethod("doRender",
                PoseStack.Pose.class, VertexConsumer.class,
                int.class, int.class, float.class, float.class, float.class, float.class);
        doRender.setAccessible(true);

        Random rng = new Random(0xC17ADE1L);
        int checkedVertices = 0;
        List<PackedTestBox> sampleBoxes = new ArrayList<>();

        for (int trial = 0; trial < 40; trial++) {
            int texOffX = rng.nextInt(128);
            int texOffY = rng.nextInt(128);
            float x = (rng.nextFloat() - 0.5f) * 32.0f;
            float y = (rng.nextFloat() - 0.5f) * 32.0f;
            float z = (rng.nextFloat() - 0.5f) * 32.0f;
            float w = rng.nextInt(16) + rng.nextFloat();
            float h = rng.nextInt(16) + rng.nextFloat();
            float d = rng.nextInt(16) + rng.nextFloat();
            float dx = (rng.nextFloat() - 0.5f) * 2.0f;
            float dy = (rng.nextFloat() - 0.5f) * 2.0f;
            float dz = (rng.nextFloat() - 0.5f) * 2.0f;
            boolean mirror = (trial & 1) == 1;
            float texW = 64.0f * (1 + rng.nextInt(4));
            float texH = 64.0f * (1 + rng.nextInt(4));

            PackedTestBox box = new PackedTestBox(
                    texOffX, texOffY, x, y, z, w, h, d, dx, dy, dz, mirror, texW, texH);
            if (sampleBoxes.size() < 4) {
                sampleBoxes.add(box);
            }

            dummyBox.cubeList.clear();
            dummyBox.cubeList.add(box);

            for (PoseStack.Pose pose : poses) {
                int light = 0x00F000A0;
                int overlay = 0x000A0003;
                float r = 0.25f, g = 0.55f, b = 0.85f, a = 0.95f;

                List<int[]> expected = new ArrayList<>(24);
                List<int[]> actualConsumer = new ArrayList<>(24);
                doRender.invoke(dummyBox, pose, recordRawBits(expected), light, overlay, r, g, b, a);
                PackedCitadelGeometry.renderBox(box.packed, pose, recordRawBits(actualConsumer), null,
                        light, overlay, r, g, b, a);

                assertSameVertices(expected, actualConsumer, "trial=" + trial + " mirror=" + mirror);
                checkedVertices += actualConsumer.size();
            }
        }

        // Verify multi-cube batching & fallback parity for counts 1, 5, 10, 12 -> [24], [120], [240], [240] (falls back on first 0)
        int[] counts = {1, 5, 10, 12};
        int[] expectedFirstReserve = {24, 120, 240, 240};
        for (int idx = 0; idx < counts.length; idx++) {
            int count = counts[idx];
            ObjectArrayList<TabulaModelRenderUtils.ModelBox> cubes = new ObjectArrayList<>(count);
            for (int i = 0; i < count; i++) {
                cubes.add(sampleBoxes.get(i % sampleBoxes.size()));
            }
            dummyBox.cubeList.clear();
            dummyBox.cubeList.addAll(cubes);

            for (PoseStack.Pose pose : poses) {
                List<int[]> expected = new ArrayList<>(count * 24);
                doRender.invoke(dummyBox, pose, recordRawBits(expected), 180, 9, 0.9f, 0.7f, 0.4f, 1.0f);

                List<int[]> actual = new ArrayList<>(count * 24);
                BatchRecordingTarget target = new BatchRecordingTarget();
                boolean handled = PackedCitadelGeometry.renderCubes(
                        cubes, pose, recordRawBits(actual), target, 180, 9, 0.9f, 0.7f, 0.4f, 1.0f);
                if (!handled) {
                    throw new AssertionError("Expected packed cubes to be handled");
                }
                if (target.requestedBatches.size() != 1
                        || target.requestedBatches.get(0) != expectedFirstReserve[idx]) {
                    throw new AssertionError("Unexpected batch request " + target.requestedBatches);
                }
                assertSameVertices(expected, actual, "batch count=" + count);
                checkedVertices += actual.size();
            }
        }

        System.out.println("PASS: Citadel bit-exact shared-corner & batch parity across "
                + checkedVertices + " vertices.");
    }

    private static void verifyRawBitsNormalComparison() {
        Matrix3f a = new Matrix3f().rotationXYZ(0.3f, -0.7f, 1.1f);
        Matrix3f b = new Matrix3f(a);
        if (!PackedCitadelGeometry.sameNormalMatrix(a, b)) {
            throw new AssertionError("Identical Matrix3f should match raw bits");
        }
        Matrix3f negZero = new Matrix3f().identity();
        negZero.m01 = -0.0f;
        if (PackedCitadelGeometry.sameNormalMatrix(new Matrix3f().identity(), negZero)) {
            throw new AssertionError("Raw bits must distinguish +0.0f and -0.0f");
        }
    }

    private static void verifyBoneTransformEquivalence() {
        Random rng = new Random(42L);
        Quaternionf scratch = new Quaternionf();
        for (int i = 0; i < 50; i++) {
            float px = (i % 3 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 16.0f;
            float py = (i % 3 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 16.0f;
            float pz = (i % 3 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 16.0f;
            float rx = (i % 2 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 3.14f;
            float ry = (rng.nextFloat() - 0.5f) * 3.14f;
            float rz = (i % 4 == 0) ? 0.0f : (rng.nextFloat() - 0.5f) * 3.14f;
            float sx = (i % 2 == 0) ? 1.0f : 0.5f + rng.nextFloat();
            float sy = (i % 2 == 0) ? 1.0f : 0.5f + rng.nextFloat();
            float sz = (i % 2 == 0) ? 1.0f : 0.5f + rng.nextFloat();

            PoseStack vanilla = new PoseStack();
            vanilla.m_85837_(px / 16.0F, py / 16.0F, pz / 16.0F);
            if (rz != 0.0F) vanilla.m_252781_(Axis.f_252403_.m_252961_(rz));
            if (ry != 0.0F) vanilla.m_252781_(Axis.f_252436_.m_252961_(ry));
            if (rx != 0.0F) vanilla.m_252781_(Axis.f_252529_.m_252961_(rx));
            vanilla.m_85841_(sx, sy, sz);

            PoseStack fast = new PoseStack();
            if (px != 0.0F || py != 0.0F || pz != 0.0F) {
                fast.m_252880_(px / 16.0F, py / 16.0F, pz / 16.0F);
            }
            if (rz != 0.0F) fast.m_252781_(scratch.rotationZ(rz));
            if (ry != 0.0F) fast.m_252781_(scratch.rotationY(ry));
            if (rx != 0.0F) fast.m_252781_(scratch.rotationX(rx));
            if (sx != 1.0F || sy != 1.0F || sz != 1.0F) {
                fast.m_85841_(sx, sy, sz);
            }

            if (!vanilla.m_85850_().m_252922_().equals(fast.m_85850_().m_252922_())
                    || !PackedCitadelGeometry.sameNormalMatrix(
                            vanilla.m_85850_().m_252943_(), fast.m_85850_().m_252943_())) {
                throw new AssertionError("Bone transform matrix mismatch at trial " + i);
            }
        }
    }

    private static void assertSameVertices(List<int[]> expected, List<int[]> actual, String context) {
        if (expected.size() != actual.size()) {
            throw new AssertionError("Vertex count mismatch (" + context + "): "
                    + expected.size() + " vs " + actual.size());
        }
        for (int v = 0; v < expected.size(); v++) {
            int[] exp = expected.get(v);
            int[] act = actual.get(v);
            for (int k = 0; k < exp.length; k++) {
                if (exp[k] != act[k]) {
                    throw new AssertionError("Bit mismatch (" + context + ") vertex=" + v
                            + " component=" + k
                            + " expected=" + Integer.toHexString(exp[k])
                            + " actual=" + Integer.toHexString(act[k]));
                }
            }
        }
    }

    private static AdvancedModelBox allocateDummyAdvancedModelBox() throws Exception {
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Method allocateInstance = unsafeClass.getMethod("allocateInstance", Class.class);
        AdvancedModelBox box = (AdvancedModelBox) allocateInstance.invoke(unsafe, AdvancedModelBox.class);
        box.cubeList = new ObjectArrayList<>();
        box.childModels = new ObjectArrayList<>();
        return box;
    }

    private static VertexConsumer recordRawBits(List<int[]> out) {
        return (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
                new Class<?>[] {VertexConsumer.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("m_5954_")) {
                        throw new AssertionError("Unexpected VertexConsumer call: " + method.getName());
                    }
                    int[] bits = new int[14];
                    for (int i = 0; i < 9; i++) {
                        bits[i] = Float.floatToRawIntBits((Float) args[i]);
                    }
                    bits[9] = (Integer) args[9];
                    bits[10] = (Integer) args[10];
                    bits[11] = Float.floatToRawIntBits((Float) args[11]);
                    bits[12] = Float.floatToRawIntBits((Float) args[12]);
                    bits[13] = Float.floatToRawIntBits((Float) args[13]);
                    out.add(bits);
                    return null;
                });
    }

    private static final class PackedTestBox extends TabulaModelRenderUtils.ModelBox
            implements PackedCitadelGeometry.Holder {
        private final float[] packed;

        private PackedTestBox(int texOffX, int texOffY, float x, float y, float z,
                              float w, float h, float d, float dx, float dy, float dz,
                              boolean mirror, float texW, float texH) {
            super(texOffX, texOffY, x, y, z, w, h, d, dx, dy, dz, mirror, texW, texH);
            this.packed = PackedCitadelGeometry.pack(
                    texOffX, texOffY, x, y, z, w, h, d, dx, dy, dz, mirror, texW, texH);
        }

        @Override
        public float[] stannum$packedGeometry() {
            return packed;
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
