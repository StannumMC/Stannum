package com.mega.revelationfix.api.event.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraftforge.event.entity.living.LivingEvent;

public class StandOnFluidEvent extends LivingEvent {
    public StandOnFluidEvent(LivingEntity entity, FluidState fluid) {
        super(entity);
    }

    public FluidState getFluidState() {
        return null;
    }
}
