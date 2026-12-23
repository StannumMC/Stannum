package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.client.overlay.OverlayTraceHandler;
import com.atsuishio.superbwarfare.config.server.VehicleConfig;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.TraceTool;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareEntityIndex;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Pseudo
@Mixin(value = OverlayTraceHandler.class, remap = false)
public abstract class SuperbWarfareOverlayTraceMixin {
    @Shadow(remap = false)
    public static Entity playerReachEntity;

    @Shadow(remap = false)
    public static Entity maxRangeEntity;

    @Shadow(remap = false)
    public static Entity cameraEntity;

    @Shadow(remap = false)
    public static BlockHitResult blockMaxRangeResult;

    @Overwrite(remap = false)
    public static void handlePlayerTrace(Player player) {
        double reachDistance = com.atsuishio.superbwarfare.tools.MinecraftUtil.getEntityReach(player);
        Entity reachEntity = TraceTool.findLookingEntity(player, reachDistance);
        playerReachEntity = reachEntity;
        maxRangeEntity = reachEntity;
    }

    @Overwrite(remap = false)
    public static void handleCameraTrace(Player player) {
        Entity ridden = player.getVehicle();
        boolean ridingVehicle = ridden instanceof VehicleEntity;
        boolean fullTrace = ridingVehicle
                || player.isScoping()
                || stannum$isSbwOrSpyglass(player.getMainHandItem())
                || stannum$isSbwOrSpyglass(player.getOffhandItem());
        boolean hasVehicles = !fullTrace && SuperbWarfareEntityIndex.hasObbEntities(player.level());
        if (!fullTrace && !hasVehicles) {
            cameraEntity = null;
            blockMaxRangeResult = null;
            return;
        }

        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        Vec3 viewPos = camera.getPosition();
        Vec3 viewVec = new Vec3(camera.getLookVector());
        double distance;
        try {
            distance = VehicleConfig.VEHICLE_INFO_DISPLAY_DISTANCE.get().doubleValue();
        } catch (Exception ignored) {
            distance = 196.0;
        }

        if (ridden instanceof VehicleEntity vehicle
                && vehicle.hasWeapon(vehicle.getSeatIndex(player))
                && !SuperbWarfareCompat.isNacelleCam(player)) {
            viewVec = vehicle.getShootDirectionForHud(player, 1.0f);
            viewPos = vehicle.getShootPosForHud(player, 1.0f);
        }

        Level level = player.level();
        if (fullTrace) {
            blockMaxRangeResult = level.clip(new ClipContext(
                    viewPos,
                    viewPos.add(viewVec.scale(512.0)),
                    ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.ANY,
                    player
            ));
        } else {
            blockMaxRangeResult = null;
        }

        double maxTrace = fullTrace ? Math.max(distance, 512.0) : distance;
        BlockHitResult colliderHit = level.clip(new ClipContext(
                viewPos,
                viewPos.add(viewVec.scale(maxTrace)),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY,
                player
        ));
        double vecLen = Math.max(1.0e-6, viewVec.length());
        double colliderDistSqr;
        double colliderRange;
        if (colliderHit.getType() != HitResult.Type.MISS) {
            colliderDistSqr = colliderHit.getLocation().distanceToSqr(viewPos);
            colliderRange = Math.min(maxTrace, Math.sqrt(colliderDistSqr) / vecLen + 1.0);
        } else {
            double maxScaled = maxTrace * vecLen;
            colliderDistSqr = maxScaled * maxScaled;
            colliderRange = maxTrace;
        }

        double nearCap = Math.min(distance, colliderRange);
        Entity cameraRes = SuperbWarfareCompat.cameraFindLookingEntitySegment(
                player, viewPos, viewVec, 0.0, nearCap, colliderDistSqr);
        if (cameraRes instanceof VehicleEntity) {
            Entity decoy = TraceTool.findLookDecoy(player, viewPos, viewVec, nearCap);
            if (decoy != null) {
                cameraEntity = null;
                maxRangeEntity = null;
                return;
            }
        }
        cameraEntity = cameraRes;
        if (cameraRes != null) {
            maxRangeEntity = cameraRes;
            return;
        }

        if (fullTrace) {
            double farCap = Math.min(512.0, colliderRange);
            maxRangeEntity = farCap > nearCap
                    ? SuperbWarfareCompat.cameraFindLookingEntitySegment(
                            player, viewPos, viewVec, nearCap, farCap, colliderDistSqr)
                    : null;
        }
    }

    @Unique
    private static boolean stannum$isSbwOrSpyglass(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(Items.BUNDLE)) {
            return true;
        }
        ResourceLocation key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return key != null && "superbwarfare".equals(key.getNamespace());
    }
}
