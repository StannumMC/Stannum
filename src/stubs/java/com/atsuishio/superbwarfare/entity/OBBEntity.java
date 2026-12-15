package com.atsuishio.superbwarfare.entity;

import com.atsuishio.superbwarfare.tools.OBB;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public interface OBBEntity {
    List<OBB> getOBBs();
    boolean enableAABB();
    boolean isInObb(BlockPos pos, Vec3 vec);
    boolean isInObb(Entity entity, Vec3 vec);
}
