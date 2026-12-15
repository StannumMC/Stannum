package io.github.stannummc.stannum.mixin.xaero;

import io.github.stannummc.stannum.compat.xaero.XaeroCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ClientLevel.class, remap = false)
abstract class XaeroDisconnectMixin {
    @Shadow @Final private ClientPacketListener f_104561_;

    @Inject(method = "m_7462_()V", at = @At("HEAD"), require = 0)
    private void stannum$finishMapBeforeLocalDisconnect(CallbackInfo callback) {
        Minecraft client = Minecraft.m_91087_();
        var server = client.m_91092_();
        if (!client.m_18695_() || client.f_91073_ != (Object) this
                || server == null || !server.m_130010_()) {
            return;
        }
        var connection = f_104561_.m_104910_();
        if (!connection.m_129531_() || !connection.m_129536_()) {
            return;
        }
        // The integrated server must still service chunk lookups while Xaero finishes its map work.
        XaeroCompat.finishSessionBeforeLocalDisconnect(f_104561_);
    }
}
