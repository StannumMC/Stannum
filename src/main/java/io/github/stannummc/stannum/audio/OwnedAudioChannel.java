package io.github.stannummc.stannum.audio;

import com.mojang.blaze3d.audio.SoundBuffer;

public interface OwnedAudioChannel {
    void stannum$attachOwnedBuffer(SoundBuffer buffer);
}
