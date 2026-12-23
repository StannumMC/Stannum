package com.atsuishio.superbwarfare.client.overlay;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
public final class OverlayTraceHandler {
    public static Entity playerReachEntity;
    public static Entity maxRangeEntity;
    public static Entity cameraEntity;
    public static Entity cameraMaxRangeEntity;
    public static BlockHitResult blockMaxRangeResult;
    public static void handlePlayerTrace(Player player) {}
    public static void handleCameraTrace(Player player) {}
    public static void clear() {}
}
