package io.github.stannummc.stannum.audio;

import com.mojang.blaze3d.audio.OggAudioStream;
import com.tacz.guns.client.resource.manager.SoundAssetsManager.SoundData;
import io.github.stannummc.stannum.Stannum;
import io.github.stannummc.stannum.config.PerformanceSettings;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

public final class GunSoundCache {
    private static final int MAX_CACHE_MIB = 256;

    private final Map<ResourceLocation, Resource> resources;
    private final LongSupplier budgetBytes;
    private final Map<ResourceLocation, SoundData> decoded = new LinkedHashMap<>(32, 0.75f, true);
    private final Set<ResourceLocation> failed = new HashSet<>();
    private long cachedBytes;

    GunSoundCache(Map<ResourceLocation, Resource> resources, long maxBytes) {
        this(resources, () -> maxBytes);
    }

    private GunSoundCache(Map<ResourceLocation, Resource> resources, LongSupplier budgetBytes) {
        this.resources = Map.copyOf(resources);
        this.budgetBytes = budgetBytes;
    }

    public static GunSoundCache index(ResourceManager manager, FileToIdConverter converter) {
        Map<ResourceLocation, Resource> resources = new HashMap<>();
        converter.m_247457_(manager).forEach((path, resource) ->
                resources.put(converter.m_245273_(path), resource));
        Integer override = Integer.getInteger("stannum.taczSoundCacheMiB");
        LongSupplier budget = override == null
                ? () -> PerformanceSettings.active().audioCacheMiB() * 1024L * 1024L
                : () -> Math.max(0, Math.min(MAX_CACHE_MIB, override)) * 1024L * 1024L;
        Stannum.LOGGER.info("Indexed {} TacZ sounds with a {} MiB decoded audio cache",
                resources.size(), budget.getAsLong() / (1024L * 1024L));
        return new GunSoundCache(resources, budget);
    }

    public synchronized SoundData get(ResourceLocation id) {
        long maxBytes = budgetBytes.getAsLong();
        if (cachedBytes > maxBytes) {
            evictUntilFits(0, maxBytes);
        }
        SoundData sound = decoded.get(id);
        if (sound != null) {
            return view(sound);
        }
        Resource resource = resources.get(id);
        if (resource == null || failed.contains(id)) {
            return null;
        }
        try (InputStream input = resource.m_215507_(); OggAudioStream stream = new OggAudioStream(input)) {
            sound = new SoundData(stream.m_83764_(), stream.m_6206_());
        } catch (IOException error) {
            failed.add(id);
            Stannum.LOGGER.warn("Could not decode TacZ sound {}", id, error);
            return null;
        }
        int size = sound.byteBuffer().capacity();
        if (maxBytes > 0 && size <= maxBytes) {
            evictUntilFits(size, maxBytes);
            decoded.put(id, sound);
            cachedBytes += size;
        }
        return view(sound);
    }

    private void evictUntilFits(int size, long maxBytes) {
        var oldest = decoded.values().iterator();
        while (cachedBytes + size > maxBytes && oldest.hasNext()) {
            cachedBytes -= oldest.next().byteBuffer().capacity();
            oldest.remove();
        }
    }

    private static SoundData view(SoundData sound) {
        ByteBuffer buffer = sound.byteBuffer();
        return new SoundData(buffer.duplicate().order(buffer.order()), sound.audioFormat());
    }
}
