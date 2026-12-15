package io.github.stannummc.stannum.mixin.shouldersurfing;

import com.github.exopandora.shouldersurfing.client.CrosshairRenderer;
import com.github.exopandora.shouldersurfing.client.ShoulderSurfingImpl;
import com.github.exopandora.shouldersurfing.config.Config;
import com.github.exopandora.shouldersurfing.math.Vec2f;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = CrosshairRenderer.class, remap = false)
abstract class ShoulderSurfingCrosshairMixin {
    @Shadow(remap = false)
    @Final
    private ShoulderSurfingImpl instance;

    @Shadow(remap = false)
    private Vec2f crosshairOffset;

    @Shadow(remap = false)
    public abstract boolean isCrosshairDynamic(Entity entity);

    @Inject(
            method = "updateDynamicRaytrace(Lnet/minecraft/client/Camera;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;F)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$skipUnusedStaticObstructionRaytrace(
            Camera camera,
            Matrix4f modelViewMatrix,
            Matrix4f projectionMatrix,
            float partialTick,
            CallbackInfo ci
    ) {
        ShoulderSurfingImpl ss = this.instance;
        if (ss == null || !ss.isShoulderSurfing()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        if (mc == null || mc.f_91074_ == null) {
            return;
        }
        Config.ClientConfig clientConfig = Config.CLIENT;
        if (clientConfig == null) {
            return;
        }
        Entity cameraEntity = mc.m_91288_();
        if (cameraEntity == null || this.isCrosshairDynamic(cameraEntity)) {
            return;
        }
        // When crosshair is static, crosshairOffset is only consumed by doRenderObstructionIndicator()
        // and doRenderObstructionCrosshair(), both of which return false whenever showObstructionCrosshair
        // is disabled OR (not aiming AND showObstructionIndicatorWhenAiming is enabled).
        if (!clientConfig.getShowObstructionCrosshair()
                || (!ss.isAiming() && clientConfig.showObstructionIndicatorWhenAiming())) {
            this.crosshairOffset = null;
            ci.cancel();
        }
    }
}
