package com.mega.revelationfix.mixin;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;

import java.util.concurrent.locks.ReadWriteLock;

public interface SyncEntityDataAccessor {
    Entity caller();

    Int2ObjectMap<SynchedEntityData.DataItem<?>> itemsById();

    ReadWriteLock lock();

    boolean isDirty();

    void setIsDirty(boolean dirty);
}
