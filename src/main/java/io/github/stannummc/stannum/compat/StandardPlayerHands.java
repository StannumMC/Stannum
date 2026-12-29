package io.github.stannummc.stannum.compat;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Added only if Player's final hand slots implementation still snapshots the standard pair. */
public interface StandardPlayerHands {
    static boolean eligible(Entity entity) {
        if (!(entity instanceof StandardPlayerHands)) return false;
        Class<?> type = entity.getClass();
        return type == LocalPlayer.class ? Local.STANDARD : type == RemotePlayer.class && Remote.STANDARD;
    }

    private static boolean inherited(Class<?> type) {
        try {
            return type.getMethod("m_6167_").getDeclaringClass() == Player.class;
        } catch (NoSuchMethodException | SecurityException | LinkageError ignored) {
            return false;
        }
    }

    final class Local {
        private static final boolean STANDARD = inherited(LocalPlayer.class);
        private Local() {}
    }

    final class Remote {
        private static final boolean STANDARD = inherited(RemotePlayer.class);
        private Remote() {}
    }
}
