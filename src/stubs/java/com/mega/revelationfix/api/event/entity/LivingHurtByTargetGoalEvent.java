package com.mega.revelationfix.api.event.entity;

import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingEvent;

public abstract class LivingHurtByTargetGoalEvent extends LivingEvent {
    public LivingHurtByTargetGoalEvent(LivingEntity entity) {
        super(entity);
    }

    public static class CanUse extends LivingHurtByTargetGoalEvent {
        public CanUse(LivingEntity entity) {
            super(entity);
        }
    }
}
