package io.github.stannummc.stannum.mixin.vanilla;

import io.github.stannummc.stannum.worldgen.SurfaceRuleLookup;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(targets = "net.minecraft.world.level.levelgen.SurfaceRules$SequenceRule", remap = false)
abstract class SurfaceRuleSequenceMixin {
    @Shadow @Final private List<?> f_189685_;

    @Inject(method = "m_183550_(III)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("HEAD"), cancellable = true)
    private void stannum$firstMatchingRule(int x, int y, int z, CallbackInfoReturnable<BlockState> cir) {
        cir.setReturnValue(SurfaceRuleLookup.firstMatch(f_189685_, x, y, z));
    }
}
