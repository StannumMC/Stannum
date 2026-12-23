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
    @Shadow @Final private ClientPacketListener connection;

    @Inject(method = "disconnect()V", at = @At("HEAD"), require = 0)
    private void stannum$finishMapBeforeLocalDisconnect(CallbackInfo callback) {
        Minecraft client = Minecraft.getInstance();
        var server = client.getSingleplayerServer();
        if (!client.isSameThread() || client.level != (Object) this
                || server == null || !server.isRunning()) {
            return;
        }
        var connection = this.connection.getConnection();
        if (!connection.isMemoryConnection() || !connection.isConnected()) {
            return;
        }
        // The integrated server must still service chunk lookups while Xaero finishes its map work.
        XaeroCompat.finishSessionBeforeLocalDisconnect(this.connection);
    }
}
