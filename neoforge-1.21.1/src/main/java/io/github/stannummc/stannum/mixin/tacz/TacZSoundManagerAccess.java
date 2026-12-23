package io.github.stannummc.stannum.mixin.tacz;

import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SoundManager.class)
public interface TacZSoundManagerAccess {
    @Accessor("soundEngine")
    SoundEngine stannum$soundEngine();
}
