package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.tools.OBB;
import io.github.stannummc.stannum.compat.superbwarfare.ObbAccess;
import io.github.stannummc.stannum.compat.superbwarfare.SuperbWarfareCompat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Pseudo
@Mixin(value = OBB.class, remap = false)
public abstract class SuperbWarfareObbMixin implements ObbAccess {
    @Shadow(remap = false)
    @Final
    private Vector3d center;

    @Shadow(remap = false)
    @Final
    private Vector3d extents;

    @Shadow(remap = false)
    @Final
    private Quaterniond rotation;

    @Override
    public Vector3d stannum$center() {
        return this.center;
    }

    @Override
    public Vector3d stannum$extents() {
        return this.extents;
    }

    @Override
    public Quaterniond stannum$rotation() {
        return this.rotation;
    }

    @Overwrite(remap = false)
    public boolean contains(Vec3 vec3) {
        return SuperbWarfareCompat.obbContains(this.center, this.extents, this.rotation, vec3);
    }

    @Overwrite(remap = false)
    public int getEmbeddingFace(Vec3 vec3) {
        return SuperbWarfareCompat.obbEmbeddingFace(this.center, this.extents, this.rotation, vec3);
    }

    @Overwrite(remap = false)
    public double getEmbeddingDepth(Vec3 vec3) {
        return SuperbWarfareCompat.obbEmbeddingDepth(this.center, this.extents, this.rotation, vec3);
    }

    @Overwrite(remap = false)
    public Optional<Vector3d> clip(Vector3d pFrom, Vector3d pTo) {
        return SuperbWarfareCompat.obbClip(this.center, this.extents, this.rotation, pFrom, pTo);
    }

    @Inject(
            method = "isColliding(Lcom/atsuishio/superbwarfare/tools/OBB;Lnet/minecraft/world/phys/AABB;)Z",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private static void stannum$fastIsCollidingAabb(OBB obb, AABB aabb, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(SuperbWarfareCompat.isObbCollidingAabb(obb, aabb));
    }

    @Inject(
            method = "rayIntersect(Lcom/atsuishio/superbwarfare/tools/OBB;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"),
            cancellable = true,
            remap = false,
            require = 0
    )
    private static void stannum$fastRayIntersect(OBB obb, Vec3 start, Vec3 end, CallbackInfoReturnable<Vec3> cir) {
        cir.setReturnValue(SuperbWarfareCompat.obbRayIntersect(obb, start, end));
    }
}
