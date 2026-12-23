package io.github.stannummc.stannum.mixin.iceandfire;

import io.github.stannummc.stannum.resources.AsyncDragonTextures;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Pseudo
@Mixin(targets = "com.github.alexthe666.iceandfire.client.texture.ArrayLayeredTexture", remap = false)
abstract class IceAndFireDragonTextureMixin extends AbstractTexture implements AsyncDragonTextures.GenerationTracker {
    @Shadow(remap = false) @Final public List<String> layeredTextureNames;

    @Unique private volatile int stannum$loadGeneration;
    @Unique private volatile boolean stannum$closed;

    @Inject(method = "m_6704_(Lnet/minecraft/server/packs/resources/ResourceManager;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$loadAsync(ResourceManager manager, CallbackInfo callback) {
        if (!AsyncDragonTextures.ENABLED) {
            return;
        }
        callback.cancel();
        int gen;
        synchronized (this) {
            stannum$closed = false;
            gen = ++stannum$loadGeneration;
        }
        AsyncDragonTextures.load(this, manager, layeredTextureNames, gen, this);
    }

    @Override
    public boolean stannum$isGenerationActive(int expected) {
        return !stannum$closed && stannum$loadGeneration == expected;
    }

    @Override
    public void close() {
        synchronized (this) {
            stannum$closed = true;
            stannum$loadGeneration++;
        }
        super.close();
    }

    @Override
    public void m_117964_() {
        synchronized (this) {
            stannum$loadGeneration++;
        }
        super.m_117964_();
    }
}
