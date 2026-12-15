package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile;
import io.github.stannummc.stannum.compat.superbwarfare.SbwCannonChunkBudget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.entity.projectile.FastThrowableProjectile", remap = false)
abstract class SuperbWarfareCannonTicketMixin {
    @Redirect(method = "m_8119_()V", at = @At(value = "INVOKE",
            target = "Lcom/atsuishio/superbwarfare/entity/projectile/FastThrowableProjectile;forceLoadChunk()Z"),
            require = 0)
    private boolean stannum$skipNativeCannonLoading(FastThrowableProjectile projectile) {
        if ((Object) projectile instanceof SbwCannonChunkBudget.GuardedShell shell
                && shell.stannum$replacesCannonTickets()) {
            return false;
        }
        return projectile.forceLoadChunk();
    }
}
