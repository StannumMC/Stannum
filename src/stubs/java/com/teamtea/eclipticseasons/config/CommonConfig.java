package com.teamtea.eclipticseasons.config;

import net.minecraftforge.common.ForgeConfigSpec;

public class CommonConfig {
    public static final ForgeConfigSpec COMMON_CONFIG = null;

    public static class Season {
        public static ForgeConfigSpec.BooleanValue snowyWinter;
        public static ForgeConfigSpec.BooleanValue notSnowyNearGlowingBlock;
        public static ForgeConfigSpec.IntValue notSnowyNearGlowingBlockLevel;
    }

    public static class Debug {
        public static ForgeConfigSpec.BooleanValue logIllegalUse;
        public static ForgeConfigSpec.BooleanValue notLightAbove;
        public static ForgeConfigSpec.BooleanValue snowyFullCollisionShape;
        public static ForgeConfigSpec.BooleanValue snowOverlayGlowingBlock;
    }
}
