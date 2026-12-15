package com.teamtea.eclipticseasons.api.constant.solar;

public enum SolarTerm {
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

    public Season getSeason() {
        int ord = ordinal();
        if (ord < 6) return Season.SPRING;
        if (ord < 12) return Season.SUMMER;
        if (ord < 18) return Season.AUTUMN;
        if (ord < 24) return Season.WINTER;
        return Season.NONE;
    }

    public boolean isInTerms(SolarTerm start, SolarTerm end) {
        int ord = ordinal();
        int s = start.ordinal();
        int e = end.ordinal();
        return s <= e ? (ord >= s && ord <= e) : (ord >= s || ord <= e);
    }
}
