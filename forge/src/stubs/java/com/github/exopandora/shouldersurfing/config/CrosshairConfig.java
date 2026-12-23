package com.github.exopandora.shouldersurfing.config;

import java.util.List;

public class CrosshairConfig {
    public boolean isObstructionIndicatorEnabled() {
        return false;
    }

    public boolean isObstructionIndicatorOnlyShownWhenAiming() {
        return false;
    }

    public List<? extends String> getAdaptiveCrosshairHoldItems() {
        return List.of();
    }

    public List<? extends String> getAdaptiveCrosshairUseItems() {
        return List.of();
    }

    public List<? extends String> getAdaptiveCrosshairHoldItemProperties() {
        return List.of();
    }

    public List<? extends String> getAdaptiveCrosshairUseItemProperties() {
        return List.of();
    }
}
