package io.github.stannummc.stannum.mixin.citadel;

import com.github.alexthe666.citadel.ClientProxy;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.client.event.ScreenEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(value = ClientProxy.class, remap = false)
abstract class CitadelWorldOpenMixin {
    @Redirect(method = "onOpenGui(Lnet/minecraftforge/client/event/ScreenEvent$Opening;)V",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/booleans/BooleanConsumer;accept(Z)V"))
    private void stannum$deferWorldConfirmation(BooleanConsumer confirmation, boolean accepted,
                                                ScreenEvent.Opening event) {
        Minecraft client = Minecraft.m_91087_();
        Screen confirmationScreen = event.getScreen();
        // Forge releases the first LevelStorageAccess after the opening event returns.
        client.m_6937_(() -> {
            if (client.f_91080_ == confirmationScreen) {
                confirmation.accept(accepted);
            }
        });
    }
}
