package com.teamtea.eclipticseasons.api;

import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import net.minecraft.world.level.Level;

public interface EclipticSeasonsApi {
    static EclipticSeasonsApi getInstance() {
        throw new AssertionError();
    }

    SolarTerm getSolarTerm(Level level);
}
