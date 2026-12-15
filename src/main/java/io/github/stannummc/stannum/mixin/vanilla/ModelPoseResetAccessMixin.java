package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.WardenModel;
import net.minecraft.client.renderer.entity.layers.WardenEmissiveLayer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = {ModelPart.class, WardenModel.class, WardenEmissiveLayer.class}, remap = false)
abstract class ModelPoseResetAccessMixin {}
