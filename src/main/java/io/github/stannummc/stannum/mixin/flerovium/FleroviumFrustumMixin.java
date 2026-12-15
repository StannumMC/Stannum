package io.github.stannummc.stannum.mixin.flerovium;

import com.moepus.flerovium.functions.Chunk.FastSimpleFrustum;
import org.joml.FrustumIntersection;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;

@Pseudo
@Mixin(value = FastSimpleFrustum.class, remap = false)
abstract class FleroviumFrustumMixin {
    @Unique
    private static final MethodHandle STANNUM$PLANES_GETTER = stannum$resolvePlanesGetter();

    @Unique
    private static MethodHandle stannum$resolvePlanesGetter() {
        try {
            Field field = FrustumIntersection.class.getDeclaredField("planes");
            field.setAccessible(true);
            if (field.getType() != Vector4f[].class) {
                return null;
            }
            return MethodHandles.lookup()
                    .unreflectGetter(field)
                    .asType(MethodType.methodType(Vector4f[].class, FrustumIntersection.class));
        } catch (Throwable unavailable) {
            return null;
        }
    }

    @Inject(
            method = "getFrustumPlanes(Ljava/lang/Object;)[Lorg/joml/Vector4f;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$getCachedFrustumPlanes(
            Object frustum,
            CallbackInfoReturnable<Vector4f[]> cir
    ) {
        MethodHandle getter = STANNUM$PLANES_GETTER;
        if (getter == null || !(frustum instanceof FrustumIntersection intersection)) {
            return;
        }
        try {
            cir.setReturnValue((Vector4f[]) getter.invokeExact(intersection));
        } catch (Throwable fallback) {
            // Fall through to upstream reflection path if invocation fails unexpectedly.
        }
    }
}
