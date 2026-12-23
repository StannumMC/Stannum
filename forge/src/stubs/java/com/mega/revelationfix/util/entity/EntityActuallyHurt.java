package com.mega.revelationfix.util.entity;

import com.mega.revelationfix.mixin.SyncEntityDataAccessor;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.LivingEntity;

public class EntityActuallyHurt {
    public static final Object2ObjectOpenHashMap<String, IndexAndType> entityHealthData = new Object2ObjectOpenHashMap<>();
    public static final IndexAndType NULL_DATA = new IndexAndType(-1, false);

    public static IndexAndType checkAndSave(LivingEntity living) {
        return NULL_DATA;
    }

    public static <T> SynchedEntityData.DataItem<T> getItem(SyncEntityDataAccessor accessor, EntityDataAccessor<T> key) {
        return null;
    }

    public record IndexAndType(int index, boolean isFloat) {
    }
}
