package io.github.stannummc.stannum.mixin.oculus;

import org.spongepowered.asm.mixin.Mixin;

@Mixin(targets = "net.irisshaders.iris.gl.program.ProgramUniforms", remap = false)
abstract class UniformListMixin {}
