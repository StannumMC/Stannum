package io.github.stannummc.stannum.mixin.alexscaves;

import com.github.alexmodguy.alexscaves.server.entity.item.CrushedBlockEntity;
import com.github.alexmodguy.alexscaves.server.entity.util.MovingBlockData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(targets = "com.github.alexmodguy.alexscaves.server.entity.item.AbstractMovingBlockEntity", remap = false)
abstract class AlexsCavesMovingBlockBoundsMixin {
    @Shadow private List<MovingBlockData> data;

    @Inject(method = "m_142242_()Lnet/minecraft/world/phys/AABB;", at = @At("HEAD"), cancellable = true)
    private void stannum$boundFullBlocks(CallbackInfoReturnable<AABB> callback) {
        Entity entity = (Entity) (Object) this;
        if (entity.getClass() != CrushedBlockEntity.class || data == null || data.isEmpty()) {
            return;
        }
        int minX = 0, minY = 0, minZ = 0, maxX = 0, maxY = 0, maxZ = 0;
        for (MovingBlockData piece : data) {
            if (piece.getShape() != Shapes.m_83144_()) {
                return;
            }
            BlockPos offset = piece.getOffset();
            minX = Math.min(minX, offset.m_123341_());
            minY = Math.min(minY, offset.m_123342_());
            minZ = Math.min(minZ, offset.m_123343_());
            maxX = Math.max(maxX, offset.m_123341_());
            maxY = Math.max(maxY, offset.m_123342_());
            maxZ = Math.max(maxZ, offset.m_123343_());
        }
        double x = entity.m_20185_(), y = entity.m_20186_(), z = entity.m_20189_();
        callback.setReturnValue(new AABB(x - 0.5 + minX, y - 0.5 + minY, z - 0.5 + minZ,
                Math.max(x + 0.5, x - 0.5 + maxX + 1),
                Math.max(y + 0.5, y - 0.5 + maxY + 1),
                Math.max(z + 0.5, z - 0.5 + maxZ + 1)));
    }
}
