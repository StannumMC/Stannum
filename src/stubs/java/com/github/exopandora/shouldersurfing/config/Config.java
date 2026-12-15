package com.github.exopandora.shouldersurfing.config;

public class Config {
    public static final ClientConfig CLIENT = new ClientConfig();

    public static class ClientConfig {
        public boolean getShowObstructionCrosshair() {
            return false;
        }

        public boolean showObstructionIndicatorWhenAiming() {
            return false;
        }

        public CameraConfig getCameraConfig() {
            return null;
        }

        public CrosshairConfig getCrosshairConfig() {
            return null;
        }
    }
}
