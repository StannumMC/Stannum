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
import net.minecraftforge.common.extensions.IForgePlayer;
import net.minecraftforge.registries.ForgeRegistries;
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
        double reachDistance = ((IForgePlayer) player).getEntityReach();
        Entity reachEntity = TraceTool.findLookingEntity(player, reachDistance);
        playerReachEntity = reachEntity;
        maxRangeEntity = reachEntity;
    }

    @Overwrite(remap = false)
    public static void handleCameraTrace(Player player) {
        Entity ridden = player.m_20202_();
        boolean ridingVehicle = ridden instanceof VehicleEntity;
        boolean fullTrace = ridingVehicle
                || player.m_150108_()
                || stannum$isSbwOrSpyglass(player.m_21205_())
                || stannum$isSbwOrSpyglass(player.m_21206_());
        boolean hasVehicles = !fullTrace && SuperbWarfareEntityIndex.hasObbEntities(player.m_9236_());
        if (!fullTrace && !hasVehicles) {
            cameraEntity = null;
            blockMaxRangeResult = null;
            return;
        }

        Camera camera = Minecraft.m_91087_().f_91063_.m_109153_();
        Vec3 viewPos = camera.m_90583_();
        Vec3 viewVec = new Vec3(camera.m_253058_());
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

        Level level = player.m_9236_();
        if (fullTrace) {
            blockMaxRangeResult = level.m_45547_(new ClipContext(
                    viewPos,
                    viewPos.m_82549_(viewVec.m_82490_(512.0)),
                    ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.ANY,
                    player
            ));
        } else {
            blockMaxRangeResult = null;
        }

        double maxTrace = fullTrace ? Math.max(distance, 512.0) : distance;
        BlockHitResult colliderHit = level.m_45547_(new ClipContext(
                viewPos,
                viewPos.m_82549_(viewVec.m_82490_(maxTrace)),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.ANY,
                player
        ));
        double vecLen = Math.max(1.0e-6, viewVec.m_82553_());
        double colliderDistSqr;
        double colliderRange;
        if (colliderHit.m_6662_() != HitResult.Type.MISS) {
            colliderDistSqr = colliderHit.m_82450_().m_82557_(viewPos);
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
        if (stack == null || stack.m_41619_()) {
            return false;
        }
        if (stack.m_150930_(Items.f_151058_)) {
            return true;
        }
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.m_41720_());
        return key != null && "superbwarfare".equals(key.m_135827_());
    }
}
