package io.github.stannummc.stannum.engine;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Non-loading Mod existence & version detector used at pre-launch Mixin configuration time.
 *
 * Combines:
 * 1) Forge's pre-launch {@code FMLLoader.getLoadingModList()} (including Jar-in-Jar nested mods
 *    like {@code simplebedrockmodel}),
 * 2) Offline {@code META-INF/mods.toml} scanning when running under isolated {@code URLClassLoader}s, and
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

    private static volatile boolean fmlResolved;
    private static Method getLoadingModListMethod;
    private static Method getModFileByIdMethod;
    private static Method getModsMethod;
    private static Method getModIdMethod;
    private static Method getVersionMethod;

    private ModDetector() {}

    public static Detection detect(MixinModule module, BytecodeProbe probe) {
        List<String> modIds = module.modIds();
        boolean isCorePlatform = modIds.contains("minecraft") || modIds.contains("forge");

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
                return new Detection(true, primaryId, isCorePlatform ? "1.20.1" : "bytecode", src);
            }
        }

        return Detection.ABSENT;
    }

    static ModMetadata queryForgeLoadingModList(String modId) {
        try {
            ensureFmlHandles();
            if (getLoadingModListMethod == null) {
                return null;
            }
            Object loadingModList = getLoadingModListMethod.invoke(null);
            if (loadingModList == null) {
                return null;
            }
            Object modFileInfo = getModFileByIdMethod.invoke(loadingModList, modId);
            if (modFileInfo == null) {
                return null;
            }
            String version = "unknown";
            if (getModsMethod != null) {
                Object modsObj = getModsMethod.invoke(modFileInfo);
                if (modsObj instanceof Iterable<?> mods) {
                    for (Object modInfo : mods) {
                        Object idObj = getModIdMethod.invoke(modInfo);
                        if (modId.equals(idObj)) {
                            Object verObj = getVersionMethod.invoke(modInfo);
                            if (verObj != null) {
                                version = verObj.toString();
                            }
                            break;
                        }
                    }
                }
            }
            return new ModMetadata(modId, version, Source.FORGE_MOD_LIST);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureFmlHandles() {
        if (fmlResolved) {
            return;
        }
        synchronized (ModDetector.class) {
            if (fmlResolved) {
                return;
            }
            try {
                ClassLoader cl = ModDetector.class.getClassLoader();
                Class<?> fmlLoader = Class.forName("net.minecraftforge.fml.loading.FMLLoader", false, cl);
                Class<?> loadingModList = Class.forName("net.minecraftforge.fml.loading.LoadingModList", false, cl);
                Class<?> iModFileInfo = Class.forName("net.minecraftforge.forgespi.language.IModFileInfo", false, cl);
                Class<?> iModInfo = Class.forName("net.minecraftforge.forgespi.language.IModInfo", false, cl);
                getLoadingModListMethod = fmlLoader.getMethod("getLoadingModList");
                getModFileByIdMethod = loadingModList.getMethod("getModFileById", String.class);
                getModsMethod = iModFileInfo.getMethod("getMods");
                getModIdMethod = iModInfo.getMethod("getModId");
                getVersionMethod = iModInfo.getMethod("getVersion");
            } catch (Throwable ignored) {
                getLoadingModListMethod = null;
            } finally {
                fmlResolved = true;
            }
        }
    }
}
