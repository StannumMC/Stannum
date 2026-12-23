package io.github.stannummc.stannum.mixin.iris;

import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Iris 1.8 packs the normal and tangent into one word before writing the quad. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.vertices.sodium.terrain.XHFPTerrainVertex", remap = false)
abstract class ChunkMeshBufferBuilderXhfpMixin {
    // One small table per encoder, just like the encoder's own scratch vectors.
    @Unique private final long[] stannum$directions = new long[64];

    @Unique
    private static int stannum$axis(Vector3f v) {
        if (v.x == 0 && v.y == 0 && Math.abs(v.z) == 1) return v.z > 0 ? 1 : 2;
        if (v.x == 0 && v.z == 0 && Math.abs(v.y) == 1) return v.y > 0 ? 3 : 4;
        if (v.y == 0 && v.z == 0 && Math.abs(v.x) == 1) return v.x > 0 ? 5 : 6;
        return 0;
    }

    @Unique
    private static int stannum$signs(Vector3f v) {
        return (Float.floatToRawIntBits(v.x) >>> 31) | ((Float.floatToRawIntBits(v.y) >>> 31) << 1)
                | ((Float.floatToRawIntBits(v.z) >>> 31) << 2);
    }

    @Redirect(method = "write", at = @At(value = "INVOKE",
            target = "Lnet/irisshaders/iris/vertices/NormalHelper;encodeNormalTangent("
                    + "Lorg/joml/Vector3f;Lorg/joml/Vector3f;Lorg/joml/Vector3f;Lorg/joml/Vector3f;Lorg/joml/Vector3f;)I"))
    private int stannum$encode(Vector3f normal, Vector3f tangent, Vector3f a, Vector3f b, Vector3f out) {
        int n = stannum$axis(normal);
        int t = stannum$axis(tangent);
        if (n == 0 || t == 0) return IrisNormalAccess.stannum$encode(normal, tangent, a, b, out);
        int index = n * 8 + t;
        int key = 64 | stannum$signs(normal) << 3 | stannum$signs(tangent);
        long cached = stannum$directions[index];
        if (cached >>> 32 == key) return (int) cached;
        int value = IrisNormalAccess.stannum$encode(normal, tangent, a, b, out);
        stannum$directions[index] = (long) key << 32 | Integer.toUnsignedLong(value);
        return value;
    }
}
