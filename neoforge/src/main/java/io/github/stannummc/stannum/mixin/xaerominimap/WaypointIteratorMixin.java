package io.github.stannummc.stannum.mixin.xaerominimap;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "xaero.hud.minimap.waypoint.render.AbstractWaypointRenderProvider", remap = false)
abstract class WaypointIteratorMixin {}
