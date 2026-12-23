package io.github.stannummc.stannum.engine;

import java.util.List;

/**
 * Non-loading Mod existence & version detector used at pre-launch Mixin configuration time.
 *
 * Combines:
 * 1) NeoForge pre-launch {@code LoadingModList.get()} (including Jar-in-Jar nested mods
 *    like {@code simplebedrockmodel}),
 * 2) Offline {@code META-INF/neoforge.mods.toml} scanning when running under isolated {@code URLClassLoader}s, and
 * 3) Zero-classloading ASM anchor class probing via {@link BytecodeProbe} for shaded libraries.
 */
public final class ModDetector {
    public enum Source {
        CORE_PLATFORM,
        FORGE_MOD_LIST,
        MODS_TOML,
        BYTECODE_ANCHOR,
        ABSENT
    }

    public record ModMetadata(String modId, String version, Source source) {}

    public record Detection(boolean present, String matchedModId, String version, Source source) {
        public static final Detection ABSENT = new Detection(false, null, null, Source.ABSENT);
    }

    private ModDetector() {}

    public static Detection detect(MixinModule module, BytecodeProbe probe) {
        List<String> modIds = module.modIds();
        boolean isCorePlatform = modIds.contains("minecraft") || modIds.contains("neoforge");

        for (String modId : modIds) {
            ModMetadata meta = probe.findMod(modId);
            if (meta != null) {
                Source src = isCorePlatform ? Source.CORE_PLATFORM : meta.source();
                return new Detection(true, meta.modId(), meta.version(), src);
            }
        }

        // Fallback to zero-loading ASM anchor class check (handles shaded/JarJar classes and synthetic tests).
        for (String anchor : module.anchorClasses()) {
            if (probe.hasClass(anchor)) {
                String primaryId = modIds.isEmpty() ? module.id() : modIds.get(0);
                Source src = isCorePlatform ? Source.CORE_PLATFORM : Source.BYTECODE_ANCHOR;
                return new Detection(true, primaryId, isCorePlatform ? "1.21.1" : "bytecode", src);
            }
        }

        return Detection.ABSENT;
    }

    static ModMetadata queryForgeLoadingModList(String modId) {
        var list = net.neoforged.fml.loading.LoadingModList.get();
        var file = list == null ? null : list.getModFileById(modId);
        if (file == null) return null;
        for (var mod : file.getMods()) {
            if (modId.equals(mod.getModId())) {
                return new ModMetadata(modId, mod.getVersion().toString(), Source.FORGE_MOD_LIST);
            }
        }
        return null;
    }
}
