package io.github.stannummc.stannum.mixin.goety;

import com.Polarice3.Goety.common.blocks.entities.TrainingBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;

@Pseudo
@Mixin(targets = "com.Polarice3.Goety.common.blocks.entities.OssuaryBlockEntity", remap = false)
public abstract class GoetyBlockOssuarySpawnerMixin {

    @Redirect(
            method = "summonLimit()Z",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;m_8583_()Ljava/lang/Iterable;"
            )
    )
    private Iterable<Entity> stannum$skipUnownedOssuaryAllEntitiesScan(ServerLevel serverLevel) {
        TrainingBlockEntity self = (TrainingBlockEntity) (Object) this;
        if (self.getOwnerUUID() == null || self.getTrueOwner() == null) {
            return Collections.emptyList();
        }
        return serverLevel.m_8583_();
    }
}
