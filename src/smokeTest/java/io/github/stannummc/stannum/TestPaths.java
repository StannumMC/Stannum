package io.github.stannummc.stannum;

import java.nio.file.Path;

/** Paths used by tests that read a Forge installation or optional compatibility fixtures. */
public final class TestPaths {
    private TestPaths() {}

    public static Path minecraft() {
        return Path.of(System.getProperty("stannum.test.minecraftDir",
                Path.of(System.getProperty("user.home"), ".minecraft").toString()));
    }

    public static Path mods() {
        return mods(minecraft());
    }

    public static Path mods(Path root) {
        String configured = System.getProperty("stannum.test.modsDir");
        if (configured != null) return Path.of(configured);
        return root.resolve("mods");
    }

    public static Path fixtures() {
        return Path.of(System.getProperty("stannum.test.fixtures", "fixtures"));
    }
}
