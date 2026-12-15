package com.mega.revelationfix.common.entity.projectile;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.WitherSkull;
import net.minecraft.world.level.Level;

public class StarArrow extends WitherSkull {
    public StarArrow(EntityType<? extends WitherSkull> type, Level level) {
        super(type, level);
    }
}
