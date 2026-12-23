package com.github.L_Ender.cataclysm.entity.effect;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class ScreenShake_Entity extends Entity {
    public ScreenShake_Entity(EntityType<?> type, Level level) {
        super(type, level);
    }

    public float getRadius() {
        return 10.0F;
    }

    public float getShakeAmount(Player player, float delta) {
        return 0.0F;
    }

    public static void ScreenShake(Level world, Vec3 position, float radius, float magnitude,
                                   int duration, int fadeDuration) {}

    @Override
    protected void m_8097_() {}

    @Override
    protected void m_7378_(CompoundTag tag) {}

    @Override
    protected void m_7380_(CompoundTag tag) {}
}
