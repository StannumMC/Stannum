package com.teamtea.eclipticseasons.api.constant.solar.color.leaves;

public enum BirchLeavesColor implements LeaveColor {
    BEGINNING_OF_SPRING,
    RAIN_WATER,
    INSECTS_AWAKENING,
    SPRING_EQUINOX,
    FRESH_GREEN,
    GRAIN_RAIN,
    BEGINNING_OF_SUMMER,
    LESSER_FULLNESS,
    GRAIN_IN_EAR,
    SUMMER_SOLSTICE,
    LESSER_HEAT,
    GREATER_HEAT,
    BEGINNING_OF_AUTUMN,
    END_OF_HEAT,
    WHITE_DEW,
    AUTUMNAL_EQUINOX,
    COLD_DEW,
    FIRST_FROST,
    BEGINNING_OF_WINTER,
    LIGHT_SNOW,
    HEAVY_SNOW,
    WINTER_SOLSTICE,
    LESSER_COLD,
    GREATER_COLD,
    NONE;

    @Override
    public int getColor() {
        return 0;
    }

    @Override
    public float getMix() {
        return 0.0F;
    }

    public static BirchLeavesColor[] collectValues() {
        return values();
    }
}
