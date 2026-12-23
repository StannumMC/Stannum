package io.github.stannummc.stannum.mixin.meteorshower;

import it.hurts.octostudios.octolib.modules.particles.trail.DefaultTrailBuffer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Deque;

@Pseudo
@Mixin(value = DefaultTrailBuffer.class, remap = false)
public interface DefaultTrailBufferAccess {
    @Accessor("points")
    Deque<Vec3> stannum$points();
}
