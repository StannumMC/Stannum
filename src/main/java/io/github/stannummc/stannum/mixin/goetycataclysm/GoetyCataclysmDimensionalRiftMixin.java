package io.github.stannummc.stannum.mixin.goetycataclysm;

import com.Polarice3.goety_cataclysm.common.entities.util.DimensionalRift;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents client-side {@code setLifespan(getLifespan() - 1)} on {@code Goety_Cataclysm 1.9.3+}'s
 * {@link DimensionalRift} from write-locking and dirtying {@code SynchedEntityData} every tick,
 * while preserving local client countdown ({@code updateInterval(Integer.MAX_VALUE)}).
 * Auto-skipped on {@code 1.6.4} via {@code BytecodeProbe}.
 */
@Pseudo
@Mixin(value = DimensionalRift.class, remap = false)
public abstract class GoetyCataclysmDimensionalRiftMixin extends Entity {
    @Shadow(remap = false)
    public abstract int getLifespan();

    @Unique
    private int stannum$clientLifespan = Integer.MIN_VALUE;
    @Unique
    private int stannum$lastSyncedLifespan = Integer.MIN_VALUE;

    protected GoetyCataclysmDimensionalRiftMixin(EntityType<?> type, Level level) {
        super(type, level);
    }

    @Inject(method = "getLifespan()I", at = @At("RETURN"), cancellable = true, require = 0)
    private void stannum$readLocalClientLifespan(CallbackInfoReturnable<Integer> cir) {
        if (this.m_9236_().f_46443_) {
            int synced = cir.getReturnValueI();
            if (this.stannum$clientLifespan == Integer.MIN_VALUE
                    || synced != this.stannum$lastSyncedLifespan) {
                this.stannum$lastSyncedLifespan = synced;
                this.stannum$clientLifespan = synced;
            }
            cir.setReturnValue(this.stannum$clientLifespan);
        }
    }

    @Inject(method = "setLifespan(I)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void stannum$writeLocalClientLifespan(int lifespan, CallbackInfo ci) {
        if (this.m_9236_().f_46443_) {
            if (this.stannum$lastSyncedLifespan == Integer.MIN_VALUE) {
                this.getLifespan();
            }
            this.stannum$clientLifespan = lifespan;
            ci.cancel();
        }
    }
}
