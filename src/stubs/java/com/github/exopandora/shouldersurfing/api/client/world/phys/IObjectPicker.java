package com.github.exopandora.shouldersurfing.api.client.world.phys;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;

public interface IObjectPicker {
    BlockHitResult clip(BlockGetter level, ClipContext context, BlockCollisionPredicate predicate);
}
