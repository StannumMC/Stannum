package com.github.exopandora.shouldersurfing.client.event.handler;

import com.github.exopandora.shouldersurfing.api.client.world.phys.BlockCollisionPredicate;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

public class ComputeTargetCameraOffsetEventHandlerImpl {
    public enum DynamicOffsets {
        INSTANCE;

        private static Vec3 calcDynamicOffsets(Camera camera, Entity cameraEntity, BlockGetter level, Vec3 offset) {
            return offset;
        }

        private static BlockCollisionPredicate getBlockCollisionPredicate() {
            return (state, level, pos) -> false;
        }
    }
}
