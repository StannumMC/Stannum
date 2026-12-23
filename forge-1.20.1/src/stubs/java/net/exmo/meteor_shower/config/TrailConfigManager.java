package net.exmo.meteor_shower.config;

import net.exmo.meteor_shower.config.data.TrailConfigData;

import java.util.Map;

public class TrailConfigManager {
    private static Map<String, TrailConfigData> entityTrails;
    private static Map<String, TrailConfigData> particleTrails;

    public static void loadConfigs() {
        throw new AssertionError();
    }

    private static void loadDefaultConfigs() {
        throw new AssertionError();
    }

    public static Map<String, TrailConfigData> getEntityTrails() {
        throw new AssertionError();
    }

    public static Map<String, TrailConfigData> getParticleTrails() {
        throw new AssertionError();
    }

    public static TrailConfigData getEntityTrail(String id) {
        throw new AssertionError();
    }

    public static void setEntityTrail(String id, TrailConfigData data) {
        throw new AssertionError();
    }
}
