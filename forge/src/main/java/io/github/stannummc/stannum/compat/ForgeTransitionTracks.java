package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.core.animation.AnimationProcessor.QueuedAnimation;
import software.bernie.geckolib.core.state.BoneSnapshot;

import java.util.HashMap;
import java.util.Map;

/** GeckoLib 4.x uses CoreGeoBone. Reject custom name accessors before copying any snapshot. */
public final class ForgeTransitionTracks {
    private ForgeTransitionTracks() {}

    public static boolean save(QueuedAnimation queued, Map<String, BoneSnapshot> snapshots, Map<String, BoneSnapshot> output) {
        if (snapshots == null || output == null || snapshots == output || queued == null || queued.animation() == null
                || snapshots.getClass() != Object2ObjectOpenHashMap.class || output.getClass() != Object2ObjectOpenHashMap.class
                || snapshots.size() < 32) return false;
        var tracks = queued.animation().boneAnimations();
        if (tracks == null || tracks.length < 16 || tracks.length > 4096) return false;
        for (Object value : snapshots.values()) {
            if (value == null || value.getClass() != BoneSnapshot.class) return false;
            var bone = ((BoneSnapshot) value).getBone();
            if (bone == null || bone.getClass() != GeoBone.class) return false;
        }
        Map<String, String> names = new HashMap<>(tracks.length * 4 / 3 + 1);
        for (var track : tracks) {
            if (track == null || track.boneName() == null) return false;
            names.putIfAbsent(track.boneName(), track.boneName());
        }
        for (var snapshot : snapshots.values()) {
            String match = names.get(snapshot.getBone().getName());
            if (match != null) output.put(match, BoneSnapshot.copy(snapshot));
        }
        return true;
    }
}
