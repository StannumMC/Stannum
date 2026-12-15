package com.Polarice3.goety_cataclysm.common.entities.util;

import com.Polarice3.Goety.common.entities.projectiles.SpellEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

public class DimensionalRift extends SpellEntity {
    public DimensionalRift(EntityType<?> entityTypeIn, Level worldIn) {
        super(entityTypeIn, worldIn);
    }

    public int getLifespan() {
        return 0;
    }

    public void setLifespan(int lifespan) {
    }
}
