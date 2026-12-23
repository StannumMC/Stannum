package io.github.stannummc.stannum.mixin.cataclysm;

import com.github.L_Ender.cataclysm.client.event.ClientEvent;
import com.github.L_Ender.cataclysm.init.ModEffect;
import io.github.stannummc.stannum.compat.CataclysmCompat;
import com.github.L_Ender.cataclysm.config.CMClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.neoforge.client.event.ViewportEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(value = ClientEvent.class, remap = false)
public abstract class CataclysmScreenShakeCameraMixin {
    @Inject(
            method = "onCameraSetup(Lnet/neoforged/neoforge/client/event/ViewportEvent$ComputeCameraAngles;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void stannum$fastCameraSetup(ViewportEvent.ComputeCameraAngles event, CallbackInfo ci) {
        if (!CataclysmCompat.SCREEN_SHAKE_INDEX_ENABLED) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }

        ci.cancel();

        if (CMClientConfig.ScreenShake && !mc.isPaused()) {
            float delta = (float) event.getPartialTick();
            float ticksExistedDelta = (float) player.tickCount + delta;

            float shakeAmount = CataclysmCompat.computeScreenShakeAmount(player, delta);
            if (shakeAmount != 0.0F) {
                event.setPitch((float) ((double) event.getPitch()
                        + (double) shakeAmount * Math.cos((double) (ticksExistedDelta * 3.0F + 2.0F)) * 25.0D));
                event.setYaw((float) ((double) event.getYaw()
                        + (double) shakeAmount * Math.cos((double) (ticksExistedDelta * 5.0F + 1.0F)) * 25.0D));
                event.setRoll((float) ((double) event.getRoll()
                        + (double) shakeAmount * Math.cos((double) (ticksExistedDelta * 4.0F)) * 25.0D));
            }

            MobEffectInstance stunEffect = player.getEffect(ModEffect.EFFECTSTUN);
            if (stunEffect != null) {
                float stunAmount = (float) ((double) (1 + stunEffect.getAmplifier()) * 0.01D);
                event.setPitch((float) ((double) event.getPitch()
                        + (double) stunAmount * Math.cos((double) (ticksExistedDelta * 3.0F + 2.0F)) * 25.0D));
                event.setYaw((float) ((double) event.getYaw()
                        + (double) stunAmount * Math.cos((double) (ticksExistedDelta * 5.0F + 1.0F)) * 25.0D));
                event.setRoll((float) ((double) event.getRoll()
                        + (double) stunAmount * Math.cos((double) (ticksExistedDelta * 4.0F)) * 25.0D));
            }
        }
    }
}
