package io.github.stannummc.stannum.bootstrap;

import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.loading.moddiscovery.AbstractJarFileModLocator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

public final class PackModLocator extends AbstractJarFileModLocator {
    @Override
    public String name() {
        return "stannum_game_payload";
    }

    @Override
    public void initArguments(Map<String, ?> arguments) {}

    @Override
    public Stream<Path> scanCandidates() {
        try {
            return Stream.of(EmbeddedJar.publish(FMLPaths.GAMEDIR.get(), "game"));
        } catch (IOException failure) {
            throw new UncheckedIOException("Cannot make the Stannum game JAR available to Forge", failure);
        }
    }
}
