package io.github.stannummc.stannum.mixin.vanilla;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import io.github.stannummc.stannum.audio.OwnedAudioChannel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = Channel.class, remap = false)
abstract class AudioChannelMixin implements OwnedAudioChannel {
    @Shadow public abstract void m_83656_(SoundBuffer buffer);

    @Unique private List<SoundBuffer> stannum$ownedBuffers;

    @Override
    public void stannum$attachOwnedBuffer(SoundBuffer buffer) {
        if (stannum$ownedBuffers == null) {
            stannum$ownedBuffers = new ArrayList<>(1);
        }
        stannum$ownedBuffers.add(buffer);
        m_83656_(buffer);
    }

    @Inject(method = "m_83665_()V", at = @At("RETURN"))
    private void stannum$releaseOwnedBuffers(CallbackInfo callback) {
        if (stannum$ownedBuffers != null) {
            // Release only after OpenAL has stopped and deleted the attached source.
            stannum$ownedBuffers.forEach(SoundBuffer::m_83801_);
            stannum$ownedBuffers = null;
        }
    }
}
