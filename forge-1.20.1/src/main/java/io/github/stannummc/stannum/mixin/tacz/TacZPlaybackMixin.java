package io.github.stannummc.stannum.mixin.tacz;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import com.tacz.guns.client.event.PlayGunSoundEvent;
import io.github.stannummc.stannum.audio.OwnedAudioChannel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = PlayGunSoundEvent.class, remap = false)
abstract class TacZPlaybackMixin {
    @Redirect(method = "onPlaySoundSource(Lnet/minecraftforge/client/event/sound/PlaySoundSourceEvent;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/mojang/blaze3d/audio/Channel;m_83656_(Lcom/mojang/blaze3d/audio/SoundBuffer;)V"))
    private static void stannum$takeOwnership(Channel channel, SoundBuffer buffer) {
        ((OwnedAudioChannel) (Object) channel).stannum$attachOwnedBuffer(buffer);
    }
}
