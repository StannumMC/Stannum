package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.stannummc.stannum.compat.EntityBatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "com.mojang.blaze3d.vertex.VertexMultiConsumer$Double", remap = false)
public interface VertexMultiConsumerDoubleAccess extends EntityBatch.Pair {
    @Accessor("first")
    VertexConsumer stannum$first();

    @Accessor("second")
    VertexConsumer stannum$second();
}
