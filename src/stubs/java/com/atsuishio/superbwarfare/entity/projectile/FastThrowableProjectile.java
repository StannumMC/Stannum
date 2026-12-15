package com.atsuishio.superbwarfare.entity.projectile;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public abstract class FastThrowableProjectile extends ThrowableItemProjectile {
    protected FastThrowableProjectile(EntityType<? extends ThrowableItemProjectile> type, Level level) {
        super(type, level);
    }

    public boolean forceLoadChunk() { return false; }

    public void setSyncedTick(int tick) {}

    @Override
    protected Item m_7881_() { return null; }
}
