package com.mega.revelationfix.safe.entity;

import com.mega.revelationfix.util.entity.EntityActuallyHurt;
import net.minecraft.world.entity.LivingEntity;

public class EntityExpandedContext {
    public final LivingEntity entity;
    public String className;
    public EntityActuallyHurt.IndexAndType indexAndType;

    public EntityExpandedContext(LivingEntity entity) {
        this.entity = entity;
    }
}
