package io.github.stannummc.stannum.mixin.vanilla;

import net.minecraft.world.level.levelgen.feature.treedecorators.BeehiveDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BeehiveDecorator.class, remap = false)
abstract class BeehiveEmptyTrunkMixin {
    @Inject(method = "m_214187_(Lnet/minecraft/world/level/levelgen/feature/treedecorators/TreeDecorator$Context;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/levelgen/feature/treedecorators/TreeDecorator$Context;"
                    + "m_226069_()Lit/unimi/dsi/fastutil/objects/ObjectArrayList;"),
            cancellable = true)
    private void stannum$skipBeehiveWithoutTrunk(TreeDecorator.Context context, CallbackInfo callback) {
        // This site runs after vanilla consumes its probability roll.
        if (context.m_226068_().isEmpty()) {
            callback.cancel();
        }
    }
}
