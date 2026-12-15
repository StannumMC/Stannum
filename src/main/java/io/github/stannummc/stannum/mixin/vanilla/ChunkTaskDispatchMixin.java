package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.datafixers.util.Either;
import net.minecraft.server.level.ChunkTaskPriorityQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(value = ChunkTaskPriorityQueue.class, remap = false)
abstract class ChunkTaskDispatchMixin<T> {
    @Shadow private Runnable m_140525_(long position) { throw new AssertionError(); }

    @Inject(method = "m_140527_(JLjava/util/Optional;)Lcom/mojang/datafixers/util/Either;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$dispatchChunkTask(long position, Optional<T> task,
                                           CallbackInfoReturnable<Either<T, Runnable>> callback) {
        callback.setReturnValue(task.isPresent() ? Either.left(task.get()) : Either.right(m_140525_(position)));
    }
}
