package com.atsuishio.superbwarfare.data.vehicle;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.google.common.cache.LoadingCache;
import net.minecraft.world.entity.EntityType;

public class VehicleData {
    public final String id = "";
    public final VehicleEntity vehicle = null;
    private DefaultVehicleData cache;
    public static final LoadingCache<VehicleEntity, VehicleData> dataCache = null;

    public static DefaultVehicleData compute(VehicleEntity vehicle) {
        return null;
    }

    public DefaultVehicleData compute() {
        return null;
    }

    public void update() {
    }

    public static DefaultVehicleData getDefault(String id) {
        return null;
    }

    public DefaultVehicleData getDefault() {
        return null;
    }

    public static DefaultVehicleData getDefault(VehicleEntity entity) {
        return null;
    }

    public static DefaultVehicleData getDefault(EntityType<?> type) {
        return null;
    }

    public static String getRegistryId(EntityType<?> type) {
        return "";
    }

    public static VehicleData from(VehicleEntity entity) {
        return null;
    }
}
