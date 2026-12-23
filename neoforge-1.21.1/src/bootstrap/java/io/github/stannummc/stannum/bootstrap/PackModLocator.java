package io.github.stannummc.stannum.bootstrap;

import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;

import java.io.IOException;
import java.io.UncheckedIOException;

public final class PackModLocator implements IModFileCandidateLocator {
    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        try {
            var game = EmbeddedJar.publish(FMLPaths.GAMEDIR.get(), "game");
            pipeline.addPath(game, ModFileDiscoveryAttributes.DEFAULT.withLocator(this), IncompatibleFileReporting.ERROR);
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot load the Stannum game JAR", failure);
        }
    }
}
