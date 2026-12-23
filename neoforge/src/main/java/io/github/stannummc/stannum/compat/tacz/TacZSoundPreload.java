package io.github.stannummc.stannum.compat.tacz;

import com.tacz.guns.client.resource.pojo.display.SoundData;
import io.github.stannummc.stannum.mixin.tacz.TacZSoundEngineAccess;
import io.github.stannummc.stannum.mixin.tacz.TacZSoundManagerAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Decode one gun sound at a time. Minecraft owns and releases all audio buffers. */
public final class TacZSoundPreload {
    private static final FileToIdConverter SOUNDS = new FileToIdConverter("tacz_sounds", ".ogg");
    private static final Set<ResourceLocation> VISITED = new HashSet<>();
    private static final int MAX_SOUNDS = 64;
    private static final boolean ENABLED = Integer.getInteger("stannum.taczSoundCacheMiB", 64) > 0;
    private static CompletableFuture<?> pending;

    private TacZSoundPreload() {}

    static void reset() {
        VISITED.clear();
        pending = null;
    }

    public static boolean warm(Map<String, ?> sounds) {
        if (!ENABLED || sounds == null || sounds.isEmpty() || VISITED.size() >= MAX_SOUNDS
                || pending != null && !pending.isDone()) return false;
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread() || !((Object) mc.getSoundManager() instanceof TacZSoundManagerAccess manager)
                || !((Object) manager.stannum$soundEngine() instanceof TacZSoundEngineAccess engine)) return false;
        for (Object entry : sounds.values()) {
            if (!(entry instanceof SoundData sound)) continue;
            ResourceLocation id = sound.getSound();
            if (id == null || !VISITED.add(id)) continue;
            ResourceLocation path = SOUNDS.idToFile(id);
            if (mc.getResourceManager().getResource(path).isPresent()) {
                pending = engine.stannum$soundBuffers().getCompleteBuffer(path).thenRun(() -> {});
                return true;
            }
            if (VISITED.size() >= MAX_SOUNDS) break;
        }
        return false;
    }
}
