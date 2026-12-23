package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "com.mojang.blaze3d.vertex.VertexMultiConsumer$Double", remap = false)
public interface VertexMultiConsumerDoubleAccess {
    @Accessor("f_86171_")
    VertexConsumer stannum$first();

    @Accessor("f_86172_")
    VertexConsumer stannum$second();
}
