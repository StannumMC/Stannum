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
import java.util.Objects;
import java.util.Set;
import java.util.function.LongSupplier;

public final class GunSoundCache {
    private static final int MAX_CACHE_MIB = 256;

    // Ordinary misses of the same ID share one decode. Never use a pack-owned object as a lock.
    private record Source(Resource resource) {}
    private final Map<ResourceLocation, Source> resources;
    private final LongSupplier budgetBytes;
    private final Map<ResourceLocation, SoundData> decoded = new LinkedHashMap<>(32, 0.75f, true);
    // Speculative entries are FIFO and never refresh the playback LRU.
    private final Map<ResourceLocation, SoundData> prefetched = new LinkedHashMap<>();
    private final Set<ResourceLocation> failed = new HashSet<>();
    private long cachedBytes;

    GunSoundCache(Map<ResourceLocation, Resource> resources, long maxBytes) {
        this(resources, () -> maxBytes);
    }

    private GunSoundCache(Map<ResourceLocation, Resource> resources, LongSupplier budgetBytes) {
        Map<ResourceLocation, Source> sources = new HashMap<>(resources.size());
        resources.forEach((id, resource) -> sources.put(id, new Source(Objects.requireNonNull(resource))));
        this.resources = Map.copyOf(sources);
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

    public SoundData get(ResourceLocation id) {
        Source source = resources.get(id);
        synchronized (this) {
            long maxBytes = budgetBytes.getAsLong();
            if (cachedBytes > maxBytes) evictUntilFits(0, maxBytes);
            if (source == null || failed.contains(id)) return null;
            SoundData sound = playbackHit(id);
            if (sound != null) return view(sound);
        }
        // A first play racing speculation may decode independently. Waiting here would put
        // the speculative work on the critical path for every subsequent channel request.
        synchronized (source) {
            synchronized (this) {
                SoundData sound = playbackHit(id);
                if (sound != null) return view(sound);
                if (failed.contains(id)) return null;
            }
            return load(id, source.resource(), null);
        }
    }

    // Caller holds this cache's monitor. Promotion preserves total bytes and resets recency once.
    private SoundData playbackHit(ResourceLocation id) {
        SoundData played = decoded.get(id);
        if (played == null && !prefetched.isEmpty()) {
            played = prefetched.remove(id);
            if (played != null) decoded.put(id, played);
        }
        return played;
    }

    void prewarm(ResourceLocation id, GunSoundWarmup.Generation ticket) {
        Source source = resources.get(id);
        if (source == null) return;
        synchronized (this) {
            if (!ticket.current() || failed.contains(id) || decoded.containsKey(id) || prefetched.containsKey(id)
                    || cachedBytes >= budgetBytes.getAsLong()) return;
        }
        load(id, source.resource(), ticket);
    }

    private SoundData load(ResourceLocation id, Resource resource, GunSoundWarmup.Generation ticket) {
        SoundData sound;
        try (InputStream input = resource.m_215507_(); OggAudioStream stream = new OggAudioStream(input)) {
            sound = new SoundData(stream.m_83764_(), stream.m_6206_());
        } catch (IOException error) {
            if (ticket != null) {
                System.getLogger("Stannum").log(System.Logger.Level.DEBUG, "Could not prewarm " + id, error);
                return null;
            }
            synchronized (this) {
                SoundData winner = playbackHit(id);
                if (winner != null) return view(winner);
                failed.add(id);
            }
            Stannum.LOGGER.warn("Could not decode TacZ sound {}", id, error);
            return null;
        }
        int size = sound.byteBuffer().capacity();
        synchronized (this) {
            long maxBytes = budgetBytes.getAsLong();
            if (ticket != null) {
                // Only publish to the same active cache and only into unused space.
                synchronized (GunSoundWarmup.class) {
                    if (ticket.current() && !failed.contains(id) && !decoded.containsKey(id)
                            && !prefetched.containsKey(id) && maxBytes > 0 && cachedBytes + size <= maxBytes) {
                        prefetched.put(id, sound);
                        cachedBytes += size;
                    }
                }
                return null;
            }
            SoundData winner = playbackHit(id);
            if (winner != null) return view(winner);
            if (maxBytes > 0 && size <= maxBytes) {
                evictUntilFits(size, maxBytes);
                decoded.put(id, sound);
                cachedBytes += size;
            }
        }
        return view(sound);
    }

    private void evictUntilFits(int size, long maxBytes) {
        if (!prefetched.isEmpty()) evict(prefetched, size, maxBytes);
        if (cachedBytes + size > maxBytes) evict(decoded, size, maxBytes);
    }

    private void evict(Map<ResourceLocation, SoundData> entries, int size, long maxBytes) {
        var oldest = entries.values().iterator();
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
