package com.github.L_Ender.cataclysm.entity.projectile;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

public class Void_Rune_Entity extends Entity {
    public float activateProgress;
    public float prevactivateProgress;

    public Void_Rune_Entity(EntityType<? extends Void_Rune_Entity> type, Level level) {
        super(type, level);
    }

    public Void_Rune_Entity(Level level, double x, double y, double z,
                            float yRot, int warmupDelayTicks, float damage, LivingEntity caster) {
        super(null, level);
    }

    public boolean isActivate() {
        return false;
    }

    public void setActivate(boolean activate) {}

    @Override
    protected void m_8097_() {}

    @Override
    protected void m_7378_(CompoundTag tag) {}

    @Override
    protected void m_7380_(CompoundTag tag) {}
}
