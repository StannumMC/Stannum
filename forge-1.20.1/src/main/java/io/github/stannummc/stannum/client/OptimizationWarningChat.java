package io.github.stannummc.stannum.client;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class OptimizationWarningChat {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/Compatibility");
    private static boolean connected;
    private static boolean worldReady;
    private static int displayed;

    private OptimizationWarningChat() {}

    public static void register() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(OptimizationWarningChat::onLogin);
        bus.addListener(OptimizationWarningChat::onLogout);
        bus.addListener(OptimizationWarningChat::onTick);
    }

    private static void onLogin(ClientPlayerNetworkEvent.LoggingIn event) {
        displayed = 0;
        worldReady = false;
        connected = true;
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        connected = false;
    }

    private static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !connected) {
            return;
        }
        var notices = OptimizationWarnings.snapshot();
        if (worldReady && displayed == notices.size()) {
            return;
        }
        Minecraft minecraft = Minecraft.m_91087_();
        if (minecraft.f_91074_ == null || minecraft.f_91073_ == null) {
            return;
        }
        if (!worldReady) {
            if (minecraft.f_91080_ != null) {
                return;
            }
            worldReady = true;
        }
        if (displayed == notices.size()) {
            return;
        }
        try {
            var chat = minecraft.f_91065_.m_93076_();
            int genericCount = 0;
            for (int i = displayed; i < notices.size(); i++) {
                if (notices.get(i).hintKey() == null) {
                    genericCount++;
                }
            }
            if (genericCount > 0) {
                chat.m_93785_(Component.m_237110_("stannum.warning.header", genericCount)
                        .m_130940_(ChatFormatting.GOLD));
                for (int i = displayed; i < notices.size(); i++) {
                    var notice = notices.get(i);
                    if (notice.hintKey() == null) {
                        chat.m_93785_(Component.m_237110_("stannum.warning.entry",
                                notice.optimization(), notice.errorType()).m_130940_(ChatFormatting.GRAY));
                    }
                }
            }
            for (int i = displayed; i < notices.size(); i++) {
                String hintKey = notices.get(i).hintKey();
                if (hintKey != null) {
                    chat.m_93785_(Component.m_237110_(hintKey + ".title").m_130940_(ChatFormatting.GOLD));
                    chat.m_93785_(Component.m_237110_(hintKey + ".tip").m_130940_(ChatFormatting.GRAY));
                }
            }
            displayed = notices.size();
        } catch (RuntimeException | LinkageError failure) {
            connected = false;
            LOGGER.warn("Could not display optimization warnings in the current connection", failure);
        }
    }
}
