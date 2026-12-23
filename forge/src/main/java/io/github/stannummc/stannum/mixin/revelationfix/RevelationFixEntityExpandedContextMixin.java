package io.github.stannummc.stannum.mixin.revelationfix;

import com.mega.revelationfix.safe.entity.EntityExpandedContext;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.CompletableFuture;

/**
 * Eliminates {@code RevelationFix 4.0}'s off-thread {@code CompletableFuture.runAsync} and
 * unsynchronized {@code Object2ObjectOpenHashMap.containsKey} race in
 * {@link EntityExpandedContext#EntityExpandedContext}, routing directly to our synchronous
 * {@code ConcurrentHashMap}-backed {@code EntityActuallyHurt.checkAndSave} lookup.
 */
@Pseudo
@Mixin(value = EntityExpandedContext.class, remap = false)
public abstract class RevelationFixEntityExpandedContextMixin {

    @Redirect(
            method = "<init>(Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lit/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap;containsKey(Ljava/lang/Object;)Z"
            ),
            require = 0
    )
    private boolean stannum$forceSynchronousHealthResolution(
            Object2ObjectOpenHashMap<?, ?> map, Object key) {
        return true;
    }

    @Redirect(
            method = "<init>(Lnet/minecraft/world/entity/LivingEntity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;runAsync(Ljava/lang/Runnable;)Ljava/util/concurrent/CompletableFuture;"
            ),
            require = 0
    )
    private CompletableFuture<Void> stannum$runSynchronouslyIfReached(Runnable runnable) {
        if (runnable != null) {
            runnable.run();
        }
        return CompletableFuture.completedFuture(null);
    }
}
