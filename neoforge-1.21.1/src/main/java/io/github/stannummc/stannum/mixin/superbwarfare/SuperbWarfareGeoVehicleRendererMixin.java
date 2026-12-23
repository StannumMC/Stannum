package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.client.model.entity.VehicleModelInstance;
import com.atsuishio.superbwarfare.client.renderer.entity.GeoVehicleRenderer;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.gun.GunProp;
import com.atsuishio.superbwarfare.data.gun.ProjectileDummyInfo;
import com.atsuishio.superbwarfare.data.gun.ProjectileInfo;
import com.atsuishio.superbwarfare.data.gun.ShootPos;
import com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo;
import com.atsuishio.superbwarfare.entity.vehicle.BasicGeoVehicleEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.event.ClientEventHandler;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneDefinition;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.runtime.BoneState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayList;
import java.util.List;

@Pseudo
@Mixin(value = GeoVehicleRenderer.class, remap = false)
public abstract class SuperbWarfareGeoVehicleRendererMixin<T extends VehicleEntity & BasicGeoVehicleEntity>
        extends EntityRenderer<T> {
    @Shadow(remap = false)
    private List<SeatInfo> seatsCache;

    @Unique
    private final Quaternionf stannum$dummyRot = new Quaternionf();

    protected SuperbWarfareGeoVehicleRendererMixin(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Overwrite(remap = false)
    public void renderCustomPart(T entity, VehicleModelInstance instance, PoseStack poseStack,
                                 float entityYaw, float partialTicks, MultiBufferSource buffer, int packedLight) {
        if (entity.getHealth() < 0.0f) {
            return;
        }
        List<SeatInfo> seats = this.seatsCache;
        if (seats == null) {
            seats = entity.computed().seats();
            this.seatsCache = seats;
        }
        int seatCount = seats.size();
        for (int index = 0; index < seatCount; index++) {
            SeatInfo seat = seats.get(index);
            int weaponCount = seat.weapons().size();
            for (int k = 0; k < weaponCount; k++) {
                GunData data = entity.getGunData(index, k);
                if (data == null) {
                    continue;
                }
                ProjectileDummyInfo dummyInfo = data.get(GunProp.PROJECTILE_DUMMY_INFO);
                if (dummyInfo == null) {
                    continue;
                }
                int ammo = data.ammo.get();
                if (ammo <= 0) {
                    continue;
                }
                if (dummyInfo.getHideDummyWhileZooming() && ClientEventHandler.zoomVehicle) {
                    continue;
                }
                ShootPos shootPos = data.get(GunProp.SHOOT_POS);
                ArrayList<Vec3> positions = shootPos == null ? null : shootPos.getPositions();
                int size = positions == null ? 0 : positions.size();
                if (size <= 0) {
                    continue;
                }
                ProjectileInfo projectileInfo = data.get(GunProp.PROJECTILE);
                if (projectileInfo == null) {
                    continue;
                }
                Entity projectile = SuperbWarfareCompat.getOrCreateDummyProjectile(
                        entity.level(), projectileInfo.getItemId());
                if (projectile == null) {
                    continue;
                }

                Vec3 scale = dummyInfo.getScale();
                Vec3 rotate = dummyInfo.getRotate();
                Vec3 offset = dummyInfo.getOffset();
                Quaternionf rot = this.stannum$dummyRot.identity()
                        .rotateZ((float) rotate.z * 0.017453292F)
                        .rotateX((float) rotate.x * 0.017453292F)
                        .rotateY((float) rotate.y * 0.017453292F);

                int renderSlots = Math.min(size, ammo);
                for (int j = 0; j < renderSlots; j++) {
                    BoneState bone = instance.getBone(SuperbWarfareCompat.dummyBoneName(index, k, j));
                    if (bone == null) {
                        continue;
                    }
                    poseStack.pushPose();
                    poseStack.mulPose(bone.getGlobalTransform(instance));
                    BoneDefinition boneDef = bone.definition();
                    poseStack.translate(boneDef.pivotX(), boneDef.pivotY(), boneDef.pivotZ());
                    poseStack.scale((float) scale.x, (float) scale.y, (float) scale.z);
                    poseStack.mulPose(Axis.YP.rotationDegrees(180.0f));
                    poseStack.mulPose(rot);

                    this.entityRenderDispatcher.render(
                            projectile,
                            offset.x,
                            offset.y,
                            offset.z,
                            entityYaw,
                            partialTicks,
                            poseStack,
                            buffer,
                            packedLight
                    );
                    poseStack.popPose();
                }
            }
        }
    }
}
