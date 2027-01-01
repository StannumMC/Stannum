package io.github.stannummc.stannum.mixin.citadel;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "com.github.alexthe666.citadel.server.world.CitadelServerData", remap = false)
abstract class CitadelServerCacheMixin {}
