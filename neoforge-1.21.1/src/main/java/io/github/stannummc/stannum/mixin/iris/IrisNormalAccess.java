package io.github.stannummc.stannum.mixin.iris;

import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(targets = "net.irisshaders.iris.vertices.NormalHelper", remap = false)
public interface IrisNormalAccess {
    @Invoker("encodeNormalTangent")
    static int stannum$encode(Vector3f normal, Vector3f tangent, Vector3f a, Vector3f b, Vector3f out) {
        throw new AssertionError();
    }
}
