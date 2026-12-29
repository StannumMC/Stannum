package io.github.stannummc.stannum.mixin.ftbchunks;

import io.github.stannummc.stannum.compat.EntityIconSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "dev.ftb.mods.ftbchunks.client.mapicon.EntityMapIcon", remap = false)
abstract class EntityIconSourceMixin implements EntityIconSource {
    @Shadow @Final private Entity entity;

    @Override
    public boolean stannum$hasIconEntity() {
        return entity != null;
    }
}
