package io.github.stannummc.stannum.mixin.fallingleaves;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "de.cheaterpaul.fallingleaves.util.FallingLeafParticle", remap = false)
abstract class GroundedLeafMixin {
    @Unique private Quaternionf stannum$groundRotation;
    @Unique private int stannum$groundAngle;

    @Redirect(method = "render(Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/client/Camera;F)V",
            at = @At(value = "INVOKE", target = "Lorg/joml/Quaternionf;rotateZ(F)Lorg/joml/Quaternionf;", ordinal = 0),
            require = 0)
    private Quaternionf stannum$rotateGrounded(Quaternionf current, float angle) {
        if (!RenderSystem.isOnRenderThread() || current.getClass() != Quaternionf.class
                || !getClass().getName().equals("de.cheaterpaul.fallingleaves.util.FallingLeafParticle")) {
            return current.rotateZ(angle);
        }
        int key = Float.floatToRawIntBits(angle);
        if (stannum$groundRotation != null && stannum$groundAngle == key) return current.set(stannum$groundRotation);
        current.rotateZ(angle);
        if (stannum$groundRotation == null) stannum$groundRotation = new Quaternionf(current);
        else stannum$groundRotation.set(current);
        stannum$groundAngle = key;
        return current;
    }
}
