package io.github.stannummc.stannum.compat.alexscaves;

import com.google.common.collect.ImmutableList;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

public final class AlexsCavesCollisionLists {
    private AlexsCavesCollisionLists() {}

    public static List<VoxelShape> combine(List<VoxelShape> entityShapes, List<VoxelShape> movingShapes) {
        if (movingShapes.isEmpty()) return entityShapes;
        if (entityShapes.isEmpty()) return movingShapes;
        return ImmutableList.<VoxelShape>builder().addAll(entityShapes).addAll(movingShapes).build();
    }
}
