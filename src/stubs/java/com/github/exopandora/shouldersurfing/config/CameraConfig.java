package com.github.exopandora.shouldersurfing.config;

import java.util.List;

public class CameraConfig {
    public List<? extends String> getNonCollidableBlocks() {
        return List.of();
    }

    public boolean isIgnoringBlockPillars() {
        return false;
    }
}
