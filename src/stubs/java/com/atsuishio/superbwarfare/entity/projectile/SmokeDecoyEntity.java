package com.atsuishio.superbwarfare.entity.projectile;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public class SmokeDecoyEntity extends Entity {
    public SmokeDecoyEntity(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Override
    protected void m_8097_() {}

    @Override
    protected void m_7378_(net.minecraft.nbt.CompoundTag tag) {}

    @Override
    protected void m_7380_(net.minecraft.nbt.CompoundTag tag) {}
}
