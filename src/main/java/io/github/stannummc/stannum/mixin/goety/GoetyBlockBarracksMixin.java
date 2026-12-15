package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.BarracksBlockEntity;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BarracksBlockEntity.class, remap = false)
public abstract class GoetyBlockBarracksMixin {

    @Shadow
    public abstract CompoundTag getEntityTrainTo();

    @Unique
    private boolean stannum$trainIdInitialized;

    @Unique
    private String stannum$lastTrainId = "";

    @Unique
    private EntityType<? extends Mob> stannum$cachedTrainMob;

    @SuppressWarnings("unchecked")
    @Inject(
            method = "getTrainedMob(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/entity/EntityType;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void stannum$cachedGetTrainedMob(
            Level level,
            BlockPos pos,
            CallbackInfoReturnable<EntityType<? extends Mob>> cir
    ) {
        CompoundTag tag = this.getEntityTrainTo();
        if (tag == null || !tag.m_128425_("id", 8)) {
            this.stannum$lastTrainId = "";
            this.stannum$cachedTrainMob = null;
            this.stannum$trainIdInitialized = true;
            cir.setReturnValue(null);
            return;
        }
        String id = tag.m_128461_("id");
        if (this.stannum$trainIdInitialized && id.equals(this.stannum$lastTrainId)) {
            cir.setReturnValue(this.stannum$cachedTrainMob);
            return;
        }
        EntityType<?> type = EntityType.m_20637_(tag).orElse(null);
        EntityType<? extends Mob> resolved = (type != null && GoetyCommonCompat.isMobEntityType(type, level))
                ? (EntityType<? extends Mob>) type
                : null;
        if (level != null || type == null) {
            this.stannum$lastTrainId = id;
            this.stannum$cachedTrainMob = resolved;
            this.stannum$trainIdInitialized = true;
        }
        cir.setReturnValue(resolved);
    }

    @Redirect(
            method = "serverTick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lcom/Polarice3/Goety/common/blocks/entities/BarracksBlockEntity;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;m_7731_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"
            )
    )
    private static boolean stannum$skipUnchangedBarracksPoweredSetBlock(
            Level level,
            BlockPos pos,
            BlockState newState,
            int flags
    ) {
        if (level.f_46443_ || level.m_8055_(pos) == newState) {
            return false;
        }
        return level.m_7731_(pos, newState, flags);
    }
}
