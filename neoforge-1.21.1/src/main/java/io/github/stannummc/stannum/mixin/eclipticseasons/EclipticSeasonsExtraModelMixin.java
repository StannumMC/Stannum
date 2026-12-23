package io.github.stannummc.stannum.mixin.eclipticseasons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.client.core.ExtraModelManager", remap = false)
abstract class EclipticSeasonsExtraModelMixin {
    @Unique private static volatile BlockState[] stannum$layers;

    // The block states are permanent. Fetch the baked model from the current resource generation.
    @Inject(method = "getSnowLayerModel", at = @At("HEAD"), cancellable = true)
    private static void stannum$snowLayer(int layers, CallbackInfoReturnable<BakedModel> result) {
        BlockState[] states = stannum$layers;
        if (states == null) {
            states = new BlockState[8];
            var snow = Blocks.SNOW.defaultBlockState();
            for (int i = 0; i < states.length; i++) states[i] = snow.setValue(SnowLayerBlock.LAYERS, i + 1);
            stannum$layers = states;
        }
        var model = Minecraft.getInstance().getModelManager().getBlockModelShaper();
        result.setReturnValue(model.getBlockModel(states[Math.clamp(layers, 1, states.length) - 1]));
    }
}
