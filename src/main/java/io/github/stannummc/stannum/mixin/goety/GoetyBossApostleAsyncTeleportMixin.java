package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.boss.Apostle;
import io.github.stannummc.stannum.compat.goety.entity.GoetyServantHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

@Mixin(value = Apostle.class, remap = false)
public abstract class GoetyBossApostleAsyncTeleportMixin {

    @Redirect(
            method = "teleport",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Vec3> stannum$syncTeleportOffset(Supplier<Vec3> supplier) {
        return GoetyServantHelper.completeApostleTeleportSync((Apostle) (Object) this, supplier, null);
    }

    @Redirect(
            method = "teleportTowards",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/concurrent/CompletableFuture;supplyAsync(Ljava/util/function/Supplier;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Vec3> stannum$syncTeleportTowardsOffset(
            Supplier<Vec3> supplier,
            Entity towardsTarget) {
        return GoetyServantHelper.completeApostleTeleportSync((Apostle) (Object) this, supplier, towardsTarget);
    }
}
