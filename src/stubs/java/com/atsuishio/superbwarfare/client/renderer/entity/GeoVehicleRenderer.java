package com.atsuishio.superbwarfare.client.renderer.entity;
import com.atsuishio.superbwarfare.client.model.entity.VehicleModelInstance;
import com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo;
import com.atsuishio.superbwarfare.entity.vehicle.BasicGeoVehicleEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
public class GeoVehicleRenderer<T extends VehicleEntity & BasicGeoVehicleEntity> extends EntityRenderer<T> {
    private List<SeatInfo> seatsCache;
    public GeoVehicleRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
    @Override public ResourceLocation m_5478_(T entity) { return null; }
    public void renderCustomPart(T entity, VehicleModelInstance instance, PoseStack poseStack,
                                 float entityYaw, float partialTicks, MultiBufferSource buffer, int packedLight) {}
}
