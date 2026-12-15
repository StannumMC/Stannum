package io.github.stannummc.stannum.mixin.embeddium;

import me.jellysquid.mods.sodium.client.render.vertex.buffer.SodiumBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SodiumBufferBuilder.class, remap = false)
public interface TacZSodiumConsumerAccess {
    @Accessor("writtenAttributes")
    int stannum$writtenAttributes();
}
