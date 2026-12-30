package io.github.stannummc.stannum.audio;

import com.mojang.blaze3d.audio.OggAudioStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
        checkPrewarm(ogg, firstId, secondId);
        checkPriority(ogg, expected.capacity(), firstId, secondId, absent);
        System.out.println("PASS: lazy open, PCM/format, cursors, eviction, reload, zero cache and speculative reads.");
    }

    private static void checkPrewarm(byte[] ogg, ResourceLocation gun, ResourceLocation other) throws Exception {
        var opens = new AtomicInteger();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var source = new Resource(null, () -> {
            if (opens.incrementAndGet() == 1) {
                started.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) throw new AssertionError("Speculative read did not finish");
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new IOException(failure);
                }
            }
            return new ByteArrayInputStream(ogg);
        });
        var simple = new Resource(null, () -> new ByteArrayInputStream(ogg));
        var cache = new GunSoundCache(Map.of(gun, source, other, simple), Long.MAX_VALUE);
        var sounds = new HashMap<String, ResourceLocation>();
        for (int i = 0; i < 16; i++) sounds.put("attachment_" + i, other);
        sounds.put("shoot", gun);
        var queued = new ArrayList<Runnable>();
        GunSoundWarmup.publish(null);
        check(!GunSoundWarmup.warm(sounds, queued::add) && queued.isEmpty(), "Prewarmed before publication");
        GunSoundWarmup.publish(cache);
        check(GunSoundWarmup.warm(sounds, queued::add), "Not queued");
        GunSoundWarmup.publish(null);
        GunSoundWarmup.reset();
        check(!GunSoundWarmup.warm(sounds, queued::add), "Warmed vanilla fallback");
        GunSoundWarmup.publish(cache);
        queued.get(0).run();
        check(opens.get() == 0, "Stale job decoded audio");
        var worker = Executors.newSingleThreadExecutor();
        var player = Executors.newSingleThreadExecutor();
        try {
            check(GunSoundWarmup.warm(sounds, worker), "Not submitted after reset");
            check(started.await(5, TimeUnit.SECONDS), "Shot not prioritized");
            check(!GunSoundWarmup.warm(sounds, worker), "Two pending jobs");
            check(player.submit(() -> cache.get(other)).get(5, TimeUnit.SECONDS) != null,
                    "Unrelated playback waited for speculation");
            GunSoundWarmup.reset();
            release.countDown();
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            check(cache.get(gun) != null && opens.get() == 2, "Stale PCM published after reset");
            var failures = new AtomicInteger();
            var retry = new Resource(null, () -> {
                if (failures.incrementAndGet() == 1) throw new IOException("Test speculative failure");
                return new ByteArrayInputStream(ogg);
            });
            var fresh = new GunSoundCache(Map.of(gun, retry), Long.MAX_VALUE);
            GunSoundWarmup.publish(fresh);
            check(GunSoundWarmup.warm(sounds, Runnable::run), "New cache did not schedule");
            check(fresh.get(gun) != null && failures.get() == 2, "Failed speculative read poisoned playback");
        } finally {
            release.countDown();
            worker.shutdownNow();
            player.shutdownNow();
            GunSoundWarmup.publish(null);
        }
    }

    private static void checkPriority(byte[] ogg, int size, ResourceLocation a, ResourceLocation b, ResourceLocation c) {
        var opens = new AtomicInteger();
        var source = new Resource(null, () -> {
            opens.incrementAndGet();
            return new ByteArrayInputStream(ogg);
        });
        var cache = new GunSoundCache(Map.of(a, source, b, source, c, source), 2L * size);
        GunSoundWarmup.publish(cache);
        try {
            cache.get(a);
            check(GunSoundWarmup.warm(Map.of("shoot", b), Runnable::run), "B not scheduled");
            check(opens.get() == 2, "B was not prefetched");
            cache.get(c);
            cache.get(a);
            check(opens.get() == 3, "Speculative B displaced played A");
            cache.get(b);
            check(opens.get() == 4, "B was not evicted first");

            var next = new GunSoundCache(Map.of(a, source, b, source, c, source), 2L * size);
            GunSoundWarmup.publish(next);
            next.get(a);
            check(GunSoundWarmup.warm(Map.of("shoot", b), Runnable::run), "B not queued on replacement");
            next.get(b);
            check(opens.get() == 6, "Playing prefetched B should promote it without decoding");
            check(GunSoundWarmup.warm(Map.of("shoot", a), Runnable::run), "A not queued");
            next.get(c);
            next.get(b);
            check(opens.get() == 7, "Prewarming already-played A refreshed the LRU or B was not promoted");
            next.get(a);
            check(opens.get() == 8, "A was not the least-recently played sound");
        } finally {
            GunSoundWarmup.publish(null);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
