package io.github.stannummc.stannum.audio;

import com.mojang.blaze3d.audio.OggAudioStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public final class GunSoundCacheSmokeTest {
    public static void main(String[] args) throws Exception {
        byte[] ogg = Files.readAllBytes(Path.of(args[0]));
        ByteBuffer expected;
        javax.sound.sampled.AudioFormat expectedFormat;
        try (var stream = new OggAudioStream(new ByteArrayInputStream(ogg))) {
            expected = stream.m_83764_();
            expectedFormat = stream.m_6206_();
        }
        var opens = new AtomicInteger();
        // Only the stream supplier is accessed by the cache.
        Resource resource = new Resource(null, () -> {
            opens.incrementAndGet();
            return new ByteArrayInputStream(ogg);
        });
        var firstId = new ResourceLocation("bench", "first");
        var secondId = new ResourceLocation("bench", "second");
        var absent = new ResourceLocation("bench", "absent");
        var cache = new GunSoundCache(Map.of(firstId, resource, secondId, resource), expected.capacity());
        check(opens.get() == 0, "Resource was opened before first play");
        check(cache.get(absent) == null && opens.get() == 0, "Unknown sound should not be read");
        var first = cache.get(firstId);
        check(first.byteBuffer().equals(expected), "Decoded PCM differs from vanilla");
        check(first.audioFormat().matches(expectedFormat), "Audio format differs from vanilla");
        first.byteBuffer().position(first.byteBuffer().limit());
        check(cache.get(firstId).byteBuffer().equals(expected), "Playback changed the cached cursor");
        check(opens.get() == 1, "Repeated use decoded a cached sound");
        check(cache.get(secondId).byteBuffer().equals(expected), "Second sound did not decode");
        check(cache.get(firstId).byteBuffer().equals(expected), "Evicted sound did not reload");
        check(opens.get() == 3, "Weighted eviction did not occur");
        var reload = new GunSoundCache(Map.of(), expected.capacity());
        check(reload.get(firstId) == null, "Reload reused the previous generation");
        var disabled = new GunSoundCache(Map.of(firstId, resource), 0);
        disabled.get(firstId);
        disabled.get(firstId);
        check(opens.get() == 5, "Zero cache incorrectly retained PCM");
        System.out.println("PASS: lazy open, vanilla PCM/format, independent cursors, eviction, reload, zero cache.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
