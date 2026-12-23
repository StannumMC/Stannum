package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.client.lighting.LightPositionRegistry;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(value = LightPositionRegistry.class, remap = false)
public abstract class SuperbWarfareLightRegistryMixin {
    @Shadow(remap = false)
    @Final
    private static Long2LongOpenHashMap sparks;

    @Shadow(remap = false)
    @Final
    private static LongOpenHashSet active;

    @Shadow(remap = false)
    @Final
    private static LongArrayList expiredBuf;

    @Shadow(remap = false)
    private static long currentTick;

    @Unique
    private static final Object STANNUM_LOCK = new Object();

    @Unique
    private static final Long2ByteOpenHashMap stannum$lastLevels = stannum$createLevelMap();

    @Unique
    private static final LongArrayList stannum$refreshBuf = new LongArrayList(256);

    @Unique
    private static final LongArrayList stannum$deferredRefresh = new LongArrayList(64);

    @Unique
    private static volatile SuperbWarfareCompat.LightSnapshot stannum$snapshot =
            SuperbWarfareCompat.LightSnapshot.EMPTY;

    @Unique
    private static Long2ByteOpenHashMap stannum$createLevelMap() {
        Long2ByteOpenHashMap map = new Long2ByteOpenHashMap(512);
        map.defaultReturnValue((byte) -1);
        return map;
    }

    @Overwrite(remap = false)
    public static int getLevel(long pos) {
        return stannum$snapshot.getLevel(pos);
    }

    @Overwrite(remap = false)
    public static boolean isEmpty() {
        return stannum$snapshot.isEmpty();
    }

    @Overwrite(remap = false)
    public static void putSpark(long pos, int maxLevel, int minLevel, int duration) {
        if (maxLevel <= 0 || duration <= 0) {
            return;
        }
        int maxLv = Math.max(1, Math.min(15, maxLevel));
        int minLv = Math.max(1, Math.min(maxLv, minLevel));
        synchronized (STANNUM_LOCK) {
            if (!active.contains(pos) && active.size() >= 2048) {
                return;
            }
            long end = currentTick + duration;
            long packed = ((long) maxLv << 48)
                    | ((long) minLv << 32)
                    | ((currentTick & 0xFFFFL) << 16)
                    | (end & 0xFFFFL);
            sparks.put(pos, packed);
            active.add(pos);
            stannum$snapshot = SuperbWarfareCompat.LightSnapshot.fromMap(sparks, currentTick);
        }
    }

    @Overwrite(remap = false)
    public static void removeSpark(long pos) {
        boolean onRenderThread = RenderSystem.isOnRenderThread();
        boolean removed;
        synchronized (STANNUM_LOCK) {
            long prev = sparks.remove(pos);
            boolean wasActive = active.remove(pos);
            byte prevLv = stannum$lastLevels.remove(pos);
            removed = prev != 0L || wasActive || prevLv != (byte) -1;
            if (removed) {
                stannum$snapshot = SuperbWarfareCompat.LightSnapshot.fromMap(sparks, currentTick);
                if (!onRenderThread) {
                    stannum$deferredRefresh.add(pos);
                }
            }
        }
        if (removed && onRenderThread) {
            ClientLevel level = Minecraft.m_91087_().f_91073_;
            if (level != null) {
                LevelLightEngine engine = level.m_5518_();
                if (engine != null) {
                    engine.m_7174_(BlockPos.m_122022_(pos));
                }
            }
        }
    }

    @Overwrite(remap = false)
    public static void tick() {
        long[] toRefresh = null;
        int refreshCount = 0;
        synchronized (STANNUM_LOCK) {
            currentTick++;
            if (sparks.isEmpty() && stannum$deferredRefresh.isEmpty()) {
                stannum$lastLevels.clear();
                stannum$snapshot = SuperbWarfareCompat.LightSnapshot.EMPTY;
                return;
            }
            expiredBuf.clear();
            stannum$refreshBuf.clear();
            if (!stannum$deferredRefresh.isEmpty()) {
                stannum$refreshBuf.addAll(stannum$deferredRefresh);
                stannum$deferredRefresh.clear();
            }
            long now = currentTick & 0xFFFFL;
            for (Long2LongMap.Entry entry : sparks.long2LongEntrySet()) {
                long key = entry.getLongKey();
                long packed = entry.getLongValue();
                int nextLevel = SuperbWarfareCompat.LightSnapshot.computeSparkLevel(packed, now);
                if (nextLevel < 0) {
                    expiredBuf.add(key);
                } else {
                    byte encoded = (byte) nextLevel;
                    if (stannum$lastLevels.get(key) != encoded) {
                        stannum$lastLevels.put(key, encoded);
                        stannum$refreshBuf.add(key);
                    }
                }
            }
            if (!expiredBuf.isEmpty()) {
                for (int i = 0, n = expiredBuf.size(); i < n; i++) {
                    long expiredPos = expiredBuf.getLong(i);
                    sparks.remove(expiredPos);
                    active.remove(expiredPos);
                    if (stannum$lastLevels.remove(expiredPos) != (byte) -1) {
                        stannum$refreshBuf.add(expiredPos);
                    }
                }
                expiredBuf.clear();
            }
            refreshCount = stannum$refreshBuf.size();
            if (refreshCount > 0) {
                toRefresh = stannum$refreshBuf.toLongArray();
                stannum$refreshBuf.clear();
            }
            stannum$snapshot = SuperbWarfareCompat.LightSnapshot.fromMap(sparks, currentTick);
        }
        if (refreshCount > 0) {
            ClientLevel level = Minecraft.m_91087_().f_91073_;
            if (level != null) {
                LevelLightEngine engine = level.m_5518_();
                if (engine != null) {
                    for (int i = 0; i < refreshCount; i++) {
                        engine.m_7174_(BlockPos.m_122022_(toRefresh[i]));
                    }
                }
            }
        }
    }

    @Overwrite(remap = false)
    public static void clear() {
        synchronized (STANNUM_LOCK) {
            sparks.clear();
            active.clear();
            expiredBuf.clear();
            stannum$lastLevels.clear();
            stannum$refreshBuf.clear();
            stannum$deferredRefresh.clear();
            currentTick = 0L;
            stannum$snapshot = SuperbWarfareCompat.LightSnapshot.EMPTY;
        }
    }
}
