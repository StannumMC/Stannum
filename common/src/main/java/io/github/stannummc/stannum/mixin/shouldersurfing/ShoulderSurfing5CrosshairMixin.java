package io.github.stannummc.stannum.mixin.shouldersurfing;

import com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing;
import com.github.exopandora.shouldersurfing.api.math.Vec2f;
import com.github.exopandora.shouldersurfing.client.renderer.CrosshairRenderer;
import com.github.exopandora.shouldersurfing.config.Config;
import com.github.exopandora.shouldersurfing.config.CrosshairConfig;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(value = CrosshairRenderer.class, remap = false)
abstract class ShoulderSurfing5CrosshairMixin {
    @Inject(
            method = "computeCrosshairOffset("
                    + "Lcom/github/exopandora/shouldersurfing/api/client/IShoulderSurfing;"
                    + "Lnet/minecraft/client/Camera;"
                    + "Lorg/joml/Matrix4f;"
                    + "Lorg/joml/Matrix4f;"
                    + "ZF)"
                    + "Lcom/github/exopandora/shouldersurfing/api/math/Vec2f;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$skipUnusedStaticObstructionPick(
            IShoulderSurfing instance,
            Camera camera,
            Matrix4f modelViewMatrix,
            Matrix4f projectionMatrix,
            boolean isDynamic,
            float partialTick,
            CallbackInfoReturnable<Vec2f> cir
    ) {
        if (isDynamic || instance == null) {
            return;
        }
        Config.ClientConfig clientConfig = Config.CLIENT;
        if (clientConfig == null) {
            return;
        }
        CrosshairConfig crosshairConfig = clientConfig.getCrosshairConfig();
        if (crosshairConfig == null) {
            return;
        }
        if (!crosshairConfig.isObstructionIndicatorEnabled()
                || (!instance.isAiming() && crosshairConfig.isObstructionIndicatorOnlyShownWhenAiming())) {
            cir.setReturnValue(null);
        }
    }
}
