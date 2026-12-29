package io.github.stannummc.stannum.compat;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import software.bernie.geckolib.animation.AnimationProcessor.QueuedAnimation;
import software.bernie.geckolib.animation.state.BoneSnapshot;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.HashMap;
import java.util.Map;

public final class TransitionBoneNames {
    private TransitionBoneNames() {}

    public static boolean save(QueuedAnimation queued, Map<String, BoneSnapshot> snapshots, Map<String, BoneSnapshot> output) {
        if (queued == null || queued.animation() == null || snapshots == null || output == null || snapshots == output
                || snapshots.getClass() != Object2ObjectOpenHashMap.class || output.getClass() != Object2ObjectOpenHashMap.class
                || snapshots.size() < 32) return false;
        var tracks = queued.animation().boneAnimations();
        if (tracks == null || tracks.length < 16 || tracks.length > 4096) return false;
        // Reject optional subclasses before consulting any custom getters or writing the destination.
        for (Object value : snapshots.values()) {
            if (value == null || value.getClass() != BoneSnapshot.class) return false;
            var bone = ((BoneSnapshot) value).getBone();
            if (bone == null || bone.getClass() != GeoBone.class) return false;
        }
        var names = HashMap.<String, String>newHashMap(tracks.length);
        for (var track : tracks) {
            if (track == null || track.boneName() == null) return false;
            names.putIfAbsent(track.boneName(), track.boneName());
        }
        for (var snapshot : snapshots.values()) {
            String name = names.get(snapshot.getBone().getName());
            if (name != null) output.put(name, BoneSnapshot.copy(snapshot));
        }
        return true;
    }
}
