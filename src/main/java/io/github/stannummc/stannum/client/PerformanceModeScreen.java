package io.github.stannummc.stannum.client;

import io.github.stannummc.stannum.config.PerformanceSettings;
import io.github.stannummc.stannum.config.PerformanceSettings.Profile;
import io.github.stannummc.stannum.engine.StannumMixinEngine;
import io.github.stannummc.stannum.engine.StannumMixinEngine.Evaluation;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class PerformanceModeScreen extends Screen {
    private static final String KEY = "stannum.status.";
    private final Screen parent;
    private int top;

    public PerformanceModeScreen(Screen parent) {
        super(Component.m_237110_(KEY + "title"));
        this.parent = parent;
    }

    @Override
    protected void m_7856_() {
        top = Math.max(16, (f_96544_ - 136) / 2);
        m_142416_(Button.m_253074_(Component.m_237110_("gui.done"), button -> m_7379_())
                .m_252987_(f_96543_ / 2 - 52, top + 110, 104, 20)
                .m_253136_());
    }

    @Override
    public void m_88315_(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        m_280273_(graphics);
        int middle = f_96543_ / 2;
        Profile profile = PerformanceSettings.active();
        Evaluation engine = StannumMixinEngine.summary();

        String sourceKey = profile.autoDetected() ? "source_auto" : "source_override";

        center(graphics, f_96539_, middle, top, 0xFFFFFF);
        center(graphics, Component.m_237110_(KEY + "strategy",
                Component.m_237110_(KEY + sourceKey)), middle, top + 28, 0x55FF55);
        center(graphics, Component.m_237110_(KEY + "hardware",
                profile.detectedMaxHeapMiB(), profile.detectedProcessors()), middle, top + 46, 0xE0E0E0);
        center(graphics, Component.m_237110_(KEY + "budgets",
                profile.regionReservePercent(), profile.audioCacheMiB()),
                middle, top + 64, 0xC0C0C0);
        center(graphics, Component.m_237110_(KEY + "engine",
                engine.detectedModsCount(), engine.totalModsCount(),
                engine.activeMixinsCount(), engine.activeModulesCount()), middle, top + 82, 0xC0C0C0);

        super.m_88315_(graphics, mouseX, mouseY, partialTick);
    }

    private void center(GuiGraphics graphics, Component component, int x, int y, int color) {
        graphics.m_280653_(f_96547_, component, x, y, color);
    }

    @Override
    public void m_7379_() {
        f_96541_.m_91152_(parent);
    }
}
