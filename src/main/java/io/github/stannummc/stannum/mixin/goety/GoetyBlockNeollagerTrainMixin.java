package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.entities.ally.illager.Neollager;
import io.github.stannummc.stannum.compat.goety.common.GoetyCommonCompat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Neollager.class, remap = false)
public abstract class GoetyBlockNeollagerTrainMixin {

    @Redirect(
            method = "canTrain(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/EntityType;)Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/EntityType;m_20615_(Lnet/minecraft/world/level/Level;)Lnet/minecraft/world/entity/Entity;"
            )
    )
    private Entity stannum$reuseNeollagerCanTrainDummyMob(EntityType<?> entityType, Level level) {
        return GoetyCommonCompat.getOrCreateDummyEntity(entityType, level);
    }
}
