package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.client.event.ClientEvent;
import com.github.L_Ender.cataclysm.init.ModEffect;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.client.event.ViewportEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = ClientEvent.class, remap = false)
public abstract class CataclysmScreenShakeCameraMixin {
    @Inject(
            method = "onCameraSetup(Lnet/minecraftforge/client/event/ViewportEvent$ComputeCameraAngles;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void stannum$fastCameraSetup(ViewportEvent.ComputeCameraAngles event, CallbackInfo ci) {
        if (!CataclysmCompat.SCREEN_SHAKE_INDEX_ENABLED || !CataclysmCompat.canUseFastCameraSetup()) {
            return;
        }
        Minecraft mc = Minecraft.m_91087_();
        LocalPlayer player = mc.f_91074_;
        if (player == null) {
            return;
        }

        Entity cameraEntity = mc.m_91288_();
        Entity vehicle = (cameraEntity != null && cameraEntity.m_20159_()) ? cameraEntity.m_20202_() : null;
        double mountZoom = CataclysmCompat.resolveMountZoom(vehicle);
        if (mountZoom < 0.0D || (mountZoom > 0.0D && !CataclysmCompat.canZoomMountCamera())) {
            return;
        }

        ci.cancel();

        if (CataclysmCompat.isScreenShakeEnabled() && !mc.m_91104_()) {
            float delta = mc.m_91296_();
            float ticksExistedDelta = (float) player.f_19797_ + delta;

            float shakeAmount = CataclysmCompat.computeScreenShakeAmount(player, delta);
            if (shakeAmount != 0.0F) {
                event.setPitch((float) ((double) event.getPitch()
                        + (double) shakeAmount * Math.cos((double) (ticksExistedDelta * 3.0F + 2.0F)) * 25.0D));
                event.setYaw((float) ((double) event.getYaw()
                        + (double) shakeAmount * Math.cos((double) (ticksExistedDelta * 5.0F + 1.0F)) * 25.0D));
                event.setRoll((float) ((double) event.getRoll()
                        + (double) shakeAmount * Math.cos((double) (ticksExistedDelta * 4.0F)) * 25.0D));
            }

            MobEffect stun = ModEffect.EFFECTSTUN.get();
            MobEffectInstance stunEffect = stun != null ? player.m_21124_(stun) : null;
            if (stunEffect != null) {
                float stunAmount = (float) ((double) (1 + stunEffect.m_19564_()) * 0.01D);
                event.setPitch((float) ((double) event.getPitch()
                        + (double) stunAmount * Math.cos((double) (ticksExistedDelta * 3.0F + 2.0F)) * 25.0D));
                event.setYaw((float) ((double) event.getYaw()
                        + (double) stunAmount * Math.cos((double) (ticksExistedDelta * 5.0F + 1.0F)) * 25.0D));
                event.setRoll((float) ((double) event.getRoll()
                        + (double) stunAmount * Math.cos((double) (ticksExistedDelta * 4.0F)) * 25.0D));
            }
        }

        if (mountZoom > 0.0D) {
            Camera camera = event.getCamera();
            if (camera.m_90594_()) {
                CataclysmCompat.zoomOutMountCamera(camera, mountZoom);
            }
        }
    }
}
