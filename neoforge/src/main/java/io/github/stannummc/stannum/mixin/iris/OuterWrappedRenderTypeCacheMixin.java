package io.github.stannummc.stannum.mixin.iris;

import net.irisshaders.batchedentityrendering.impl.wrappers.TaggingRenderTypeWrapper;
import net.irisshaders.iris.layer.OuterWrappedRenderType;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.lang.ref.WeakReference;

@Mixin(value = OuterWrappedRenderType.class, remap = false)
abstract class OuterWrappedRenderTypeCacheMixin {
    // Only retain wrappers already reachable by the current render pipeline.
    @Unique private static final WeakReference<?>[] stannum$slots = new WeakReference<?>[256];

    @Redirect(method = "wrapExactlyOnce", at = @At(value = "NEW",
            target = "net/irisshaders/iris/layer/OuterWrappedRenderType"))
    private static OuterWrappedRenderType stannum$cached(String name, RenderType wrapped, RenderStateShard extra) {
        // Iris creates a fresh tag for each banner layer. It cannot hit an identity cache.
        if (wrapped instanceof TaggingRenderTypeWrapper || name == null || wrapped == null || extra == null) {
            return new OuterWrappedRenderType(name, wrapped, extra);
        }
        int index = (System.identityHashCode(wrapped) * 31 ^ System.identityHashCode(extra) ^ name.hashCode()) & 255;
        WeakReference<?> slot = stannum$slots[index];
        if (slot != null && slot.get() instanceof OuterWrappedRenderType hit
                && hit.unwrap() == wrapped && ((OuterWrappedRenderTypeCacheMixin) (Object) hit).stannum$matches(name, extra)) {
            return hit;
        }
        var value = new OuterWrappedRenderType(name, wrapped, extra);
        var cached = (OuterWrappedRenderTypeCacheMixin) (Object) value;
        cached.stannum$name = name;
        stannum$slots[index] = new WeakReference<>(value);
        return value;
    }

    @Unique private String stannum$name;
    @Shadow @Final private RenderStateShard extra;

    @Unique
    private boolean stannum$matches(String name, RenderStateShard extra) {
        return extra == this.extra && name.equals(stannum$name);
    }
}
