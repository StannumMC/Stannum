package io.github.stannummc.stannum.mixin.mods;

import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.illusivesoulworks.polymorph.common.PolymorphCommonEvents", remap = false)
abstract class RecipeListenerMixin {
    // The upstream ticker is static and already visits listeners from every dimension.
    @Inject(method = "levelTick", at = @At("HEAD"), cancellable = true)
    private static void stannum$tickOnce(Level level, CallbackInfo ci) {
        var server = level.getServer();
        if (server != null && server.overworld() != null && level != server.overworld()) ci.cancel();
    }
}
