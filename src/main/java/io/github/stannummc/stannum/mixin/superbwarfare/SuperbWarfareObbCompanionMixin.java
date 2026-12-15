package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.tools.OBB;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(value = OBB.Companion.class, remap = false)
public abstract class SuperbWarfareObbCompanionMixin {
    @Overwrite(remap = false)
    public boolean isColliding(OBB obb, AABB aabb) {
        return SuperbWarfareCompat.isObbCollidingAabb(obb, aabb);
    }

    @Overwrite(remap = false)
    public Vec3 rayIntersect(OBB obb, Vec3 start, Vec3 end) {
        return SuperbWarfareCompat.obbRayIntersect(obb, start, end);
    }
}
