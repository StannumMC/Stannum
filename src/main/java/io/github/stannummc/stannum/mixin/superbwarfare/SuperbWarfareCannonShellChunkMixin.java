package io.github.stannummc.stannum.mixin.superbwarfare;

import com.atsuishio.superbwarfare.entity.projectile.CannonShellEntity;
import io.github.stannummc.stannum.compat.superbwarfare.SbwCannonChunkBudget;
import io.github.stannummc.stannum.compat.superbwarfare.SbwCannonHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.atsuishio.superbwarfare.entity.projectile.CannonShellEntity", remap = false)
abstract class SuperbWarfareCannonShellChunkMixin implements SbwCannonChunkBudget.GuardedShell {
    @Shadow private CannonShellEntity.Type type;

    @Unique private boolean stannum$replaceTickets;
    @Unique private long stannum$waitingSince = Long.MIN_VALUE;

    @Override
    public boolean stannum$replacesCannonTickets() {
        return stannum$replaceTickets;
    }

    @Inject(method = "m_8119_()V", at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$waitForCannonPath(CallbackInfo ci) {
        stannum$replaceTickets = false;
        Entity shell = (Entity) (Object) this;
        if (!SbwCannonHooks.ready() || !(shell.m_9236_() instanceof ServerLevel level)
                || (this.type != CannonShellEntity.Type.AP && this.type != CannonShellEntity.Type.HE)
                || !SbwCannonChunkBudget.upstreamChunkLoadingEnabled()) {
            stannum$waitingSince = Long.MIN_VALUE;
            return;
        }

        SbwCannonChunkBudget.Result result =
                SbwCannonChunkBudget.prepare(level, shell.m_20182_(), shell.m_20184_());
        stannum$replaceTickets = result != SbwCannonChunkBudget.Result.UNSUPPORTED;
        if (result != SbwCannonChunkBudget.Result.WAITING) {
            stannum$waitingSince = Long.MIN_VALUE;
            return;
        }
        long now = level.m_46467_();
        if (stannum$waitingSince == Long.MIN_VALUE) {
            stannum$waitingSince = now;
        } else if (now - stannum$waitingSince >= SbwCannonChunkBudget.MAX_WAIT_TICKS) {
            shell.m_146870_();
        }
        // The server incremented the entity's age before invoking tick. Pause flight age and motion together.
        if (shell.f_19797_ > 0) {
            shell.f_19797_--;
        }
        ci.cancel();
    }
}
