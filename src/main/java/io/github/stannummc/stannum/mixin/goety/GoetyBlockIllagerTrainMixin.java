package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.illager.AbstractIllagerServant;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = AbstractIllagerServant.class, remap = false)
public abstract class GoetyBlockIllagerTrainMixin {

    @Redirect(
            method = "trainSpeed(Lnet/minecraft/world/entity/EntityType;)I",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/EntityType;m_20615_(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"
            )
    )
    private Entity stannum$reuseTrainSpeedDummyMob(EntityType<?> entityType, Level level) {
        return GoetyCommonCompat.getOrCreateDummyEntity(entityType, level);
    }
}
