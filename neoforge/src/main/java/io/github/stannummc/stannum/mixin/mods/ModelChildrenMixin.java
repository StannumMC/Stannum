package io.github.stannummc.stannum.mixin.mods;

import io.github.stannummc.stannum.compat.ModelPoseReset;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ModelPart.class)
interface ModelChildrenMixin extends ModelPoseReset {
    @Override
    @Accessor("children")
    Map<String, ModelPart> stannum$getResetChildren();
}
