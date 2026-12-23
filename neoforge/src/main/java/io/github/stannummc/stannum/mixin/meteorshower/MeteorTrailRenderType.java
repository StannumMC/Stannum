package io.github.stannummc.stannum.mixin.meteorshower;

import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "it.hurts.octostudios.octolib.util.TesselatorUtils", remap = false)
public interface MeteorTrailRenderType {
    @Accessor("TRAIL_RENDER_TYPE")
    static RenderType stannum$trail() {
        throw new AssertionError();
    }
}
