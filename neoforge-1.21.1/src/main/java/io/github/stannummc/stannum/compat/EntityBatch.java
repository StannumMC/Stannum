package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.natives.NativeEntityArena;
import io.github.stannummc.stannum.natives.NativeKernels;
import net.minecraft.util.FastColor;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** One handle per model part. Mutable baked vertices are checked before every reuse. */
public final class EntityBatch {
    public interface Output {
        // Stride of the staging format. An extended shader format can still consume standard entity vertices.
        int stannum$stagingStride();
        void stannum$appendBatch(ByteBuffer source, int offset, int count);
    }

    public interface Pair {
        VertexConsumer stannum$first();
        VertexConsumer stannum$second();
    }

    public interface ShaderOutput {
        boolean stannum$extendedEntity();
        void stannum$appendExtended(long address, int count);
    }

    private static boolean accepts(VertexConsumer consumer) {
        if (consumer instanceof Output output) return output.stannum$stagingStride() == 36;
        if (!(consumer instanceof Pair pair) || !(pair.stannum$first() instanceof Output first)
                || !(pair.stannum$second() instanceof Output second) || first == second) return false;
        int a = first.stannum$stagingStride();
        int b = second.stannum$stagingStride();
        return a == 36 && b == 20 || a == 20 && b == 36;
    }

    private static final ThreadLocal<ByteBuffer> STAGING = new ThreadLocal<>();
    private static final int LIMIT = 1024;
    private final float[] data;
    private NativeEntityArena.GeometryHandle handle;
    private int cursor;
    private boolean changed;

    private EntityBatch(int cubes) {
        data = new float[23 * 6 * cubes];
    }

    public static EntityBatch begin(EntityBatch previous, VertexConsumer consumer, int cubes) {
        if (cubes < 2 || cubes > LIMIT || ByteOrder.nativeOrder() != ByteOrder.LITTLE_ENDIAN
                || !RenderSystem.isOnRenderThread() || !accepts(consumer) || !NativeEntityArena.isAvailable()) return null;
        int capacity = cubes * 6 * 23;
        EntityBatch batch = previous;
        if (batch == null || batch.data.length < capacity) {
            if (batch != null) batch.release();
            batch = new EntityBatch(cubes);
        }
        batch.cursor = 0;
        return batch;
    }

    private void put(float value) {
        if (Float.floatToRawIntBits(data[cursor]) != Float.floatToRawIntBits(value)) {
            data[cursor] = value;
            changed = true;
        }
        cursor++;
    }

    public void normal(Vector3f normal) {
        put(normal.x);
        put(normal.y);
        put(normal.z);
    }

    public void vertex(Vector3f position, float scale, float u, float v) {
        put(position.x * scale);
        put(position.y * scale);
        put(position.z * scale);
        put(u);
        put(v);
    }

    /** Copy complete object-space quads (one normal and four xyz/uv tuples each). */
    public void append(float[] geometry) {
        if (geometry.length % 23 != 0 || geometry.length > data.length - cursor) {
            throw new IllegalArgumentException("Invalid entity geometry");
        }
        for (float value : geometry) put(value);
    }

    private void release() {
        if (handle != null) handle.close();
        handle = null;
    }

    public boolean draw(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay, int argb) {
        if (cursor % 23 != 0 || cursor < 12 * 23) return false;
        int quads = cursor / 23;
        if (changed || handle == null || handle.vertexCount() != quads * 4) {
            release();
            handle = NativeEntityArena.uploadExpandedPart(data, quads);
            changed = false;
            if (handle == null) return false;
        }
        if (!accepts(consumer)) return false;
        int vertices = handle.vertexCount();
        int mainBytes = vertices * 36;
        int foilBytes = consumer instanceof Pair ? vertices * 20 : 0;
        int bytes = mainBytes + foilBytes;
        ByteBuffer buffer = STAGING.get();
        if (buffer == null || buffer.capacity() < bytes) {
            buffer = NativeKernels.tryAllocateDirect(Math.max(4096, bytes));
            if (buffer == null) return false;
            STAGING.set(buffer);
        }
        long address = MemoryUtil.memAddress(buffer);
        int color = FastColor.ABGR32.fromArgb32(argb);
        if (consumer instanceof Pair pair) {
            if (!NativeEntityArena.writeVanilla36Foil(handle, pose.pose(), pose.normal(), address, mainBytes,
                    address + mainBytes, foilBytes, color, overlay, light)) return false;
            Output first = (Output) pair.stannum$first();
            Output second = (Output) pair.stannum$second();
            boolean foilFirst = first.stannum$stagingStride() == 20;
            first.stannum$appendBatch(buffer, foilFirst ? mainBytes : 0, vertices);
            second.stannum$appendBatch(buffer, foilFirst ? 0 : mainBytes, vertices);
        } else {
            if (!NativeEntityArena.writeVanilla36(handle, pose.pose(), pose.normal(), address, bytes,
                    color, overlay, light)) return false;
            ((Output) consumer).stannum$appendBatch(buffer, 0, vertices);
        }
        return true;
    }
}
