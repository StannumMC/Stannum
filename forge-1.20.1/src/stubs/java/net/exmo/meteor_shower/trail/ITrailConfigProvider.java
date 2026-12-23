package net.exmo.meteor_shower.trail;

import it.hurts.octostudios.octolib.modules.particles.trail.TrailProvider;
import net.exmo.meteor_shower.config.data.TrailConfigData;

public interface ITrailConfigProvider extends TrailProvider {
    TrailConfigData getTrailConfigData();

    void setTrailConfigData(TrailConfigData data);
}
