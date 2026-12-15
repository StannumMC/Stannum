package com.atsuishio.superbwarfare.entity.vehicle.base;
import com.atsuishio.superbwarfare.data.gun.GunData;
import com.atsuishio.superbwarfare.data.vehicle.DefaultVehicleData;
import com.atsuishio.superbwarfare.entity.OBBEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
public abstract class VehicleEntity extends Entity implements OBBEntity {
    protected VehicleEntity(EntityType<?> type, Level level) { super(type, level); }
    public float getHealth() { return 0f; }
    public DefaultVehicleData computed() { return null; }
    public GunData getGunData(int seatIndex, int weaponIndex) { return null; }
    public int getSeatIndex(Entity entity) { return -1; }
    public boolean hasWeapon(int seatIndex) { return false; }
    public Vec3 getShootDirectionForHud(Entity entity, float partialTick) { return Vec3.f_82478_; }
    public Vec3 getShootPosForHud(Entity entity, float partialTick) { return Vec3.f_82478_; }
}
