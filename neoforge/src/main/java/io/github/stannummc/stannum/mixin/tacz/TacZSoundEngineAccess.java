package io.github.stannummc.stannum.mixin.tacz;

import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundBufferLibrary;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundEngine.class)
public interface TacZSoundEngineAccess {
    @Accessor("soundBuffers")
    SoundBufferLibrary stannum$soundBuffers();
}
