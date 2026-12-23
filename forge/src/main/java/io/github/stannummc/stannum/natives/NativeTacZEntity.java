package io.github.stannummc.stannum.natives;

import com.tacz.guns.client.model.bedrock.BedrockCube;
import io.github.stannummc.stannum.resources.PackedTacZGeometry;
import org.joml.Matrix4f;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.List;

public final class NativeTacZEntity {
    private static final int MIN_VERTICES = 48;
    private static final int MIN_FOIL_VERTICES = 192;
    private static final int MAX_VERTICES = 256;
    private static final int MATRIX_FLOATS = 12;
    // With 64 one-face cubes the per-cube headers occupy the most space.
    private static final int MAX_FLOATS = MATRIX_FLOATS + (MAX_VERTICES / 4) * 41;
    private static final boolean JOML_FUSES = org.joml.Math.fma(4097.0f, 4097.0f, -16_785_408.0f) == 1.0f;
    private static final ThreadLocal<Batch> WORK = ThreadLocal.withInitial(Batch::new);

    private NativeTacZEntity() {}

    /** The destination is the still-uncommitted ENTITY range returned by the active buffer builder. */
    public static boolean tryWrite(List<BedrockCube> cubes, int first, int end, Matrix4f matrix,
                                   long destination, int vertices, int color, int overlay, int light,
                                   int entityIds, short item) {
        return write(NativeKernels.Kernel.ENTITY, cubes, first, end, matrix, destination, 0, vertices,
                color, overlay, light, entityIds, item);
    }

    /** Both output ranges must be reserved by different builders and remain uncommitted. */
    public static boolean tryWriteFoil(List<BedrockCube> cubes, int first, int end, Matrix4f matrix,
                                      long destination, long positionTex, int vertices, int color, int overlay,
                                      int light, int entityIds, short item) {
        return vertices >= MIN_FOIL_VERTICES && write(NativeKernels.Kernel.FOIL_ENTITY, cubes, first, end,
                matrix, destination, positionTex, vertices, color, overlay, light, entityIds, item);
    }

    private static boolean write(NativeKernels.Kernel kernel, List<BedrockCube> cubes, int first, int end, Matrix4f matrix,
                                 long destination, long positionTex, int vertices, int color, int overlay,
                                 int light, int entityIds, short item) {
        if (vertices < MIN_VERTICES || vertices > MAX_VERTICES || !NativeKernels.Kernel.ENTITY.enabled
                || !NativeKernels.available(kernel)) {
            return false;
        }
        Batch batch = WORK.get();
        if (!batch.ensureBuffer()) {
            return false;
        }
        FloatBuffer input = batch.input.clear();
        input.put(matrix.m00()).put(matrix.m10()).put(matrix.m20()).put(matrix.m30());
        input.put(matrix.m01()).put(matrix.m11()).put(matrix.m21()).put(matrix.m31());
        input.put(matrix.m02()).put(matrix.m12()).put(matrix.m22()).put(matrix.m32());
        for (int i = first; i < end; i++) {
            float[] geometry = ((PackedTacZGeometry.Holder) cubes.get(i)).stannum$packedGeometry();
            if (geometry.length != 0) {
                input.put(geometry.length).put(geometry);
            }
        }
        return NativeKernels.entity(kernel, batch.bytes, input.position(), destination, positionTex, vertices, JOML_FUSES,
                color, overlay, light, entityIds, item);
    }

    private static final class Batch {
        ByteBuffer bytes;
        FloatBuffer input;

        boolean ensureBuffer() {
            if (bytes == null) {
                ByteBuffer next = NativeKernels.tryAllocateDirect(MAX_FLOATS * Float.BYTES);
                if (next == null) {
                    return false;
                }
                bytes = next;
                input = next.asFloatBuffer();
            }
            return true;
        }
    }
}
