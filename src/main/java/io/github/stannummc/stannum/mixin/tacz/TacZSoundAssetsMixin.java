package io.github.stannummc.stannum.mixin.tacz;

import com.tacz.guns.client.resource.manager.SoundAssetsManager;
import com.tacz.guns.client.resource.manager.SoundAssetsManager.SoundData;
import io.github.stannummc.stannum.audio.GunSoundCache;
import io.github.stannummc.stannum.audio.GunSoundWarmup;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = SoundAssetsManager.class, remap = false)
abstract class TacZSoundAssetsMixin {
    @Shadow @Final
    private FileToIdConverter filetoidconverter;

    @Unique
    private volatile GunSoundCache stannum$sounds;

    // These are Forge's SRG bridge methods in the installed TacZ build.
    @Inject(method = "m_5944_(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/lang/Object;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$indexSounds(ResourceManager manager, ProfilerFiller profiler,
                                     CallbackInfoReturnable<Object> callback) {
        if (Boolean.parseBoolean(System.getProperty("stannum.taczLazyAudio", "true"))) {
            callback.setReturnValue(GunSoundCache.index(manager, filetoidconverter));
        }
    }

    @Inject(method = "m_5787_(Ljava/lang/Object;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), cancellable = true)
    private void stannum$publishSounds(Object prepared, ResourceManager manager, ProfilerFiller profiler,
                                       CallbackInfo callback) {
        if (prepared instanceof GunSoundCache cache) {
            stannum$sounds = cache;
            callback.cancel();
        } else {
            stannum$sounds = null;
        }
        GunSoundWarmup.publish(stannum$sounds);
    }

    @Inject(method = "getData(Lnet/minecraft/resources/ResourceLocation;)Lcom/tacz/guns/client/resource/manager/SoundAssetsManager$SoundData;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$getSound(ResourceLocation id, CallbackInfoReturnable<SoundData> callback) {
        GunSoundCache cache = stannum$sounds;
        if (cache != null) {
            callback.setReturnValue(id == null ? null : cache.get(id));
        }
    }
}
