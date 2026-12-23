package io.github.stannummc.stannum.compat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.packs.PackType;
import net.neoforged.fml.loading.LoadingModList;

/** Namespace resolution for the immutable roots of installed mod archives. */
public final class ModNamespaces {
    private static final int LIMIT = 256;
    private static final Set<Path> ROOTS = roots();

    private static Set<Path> roots() {
        var roots = new HashSet<Path>();
        var mods = LoadingModList.get();
        if (mods == null) return Set.of();
        for (String id : new String[] {
                "a_belated_gift", "bosses_of_mass_destruction", "butchery", "cataclysm",
                "cerbons_api", "champions", "chloride", "citadel",
                "eclipticseasons", "embeddium", "entity_model_features", "entity_texture_features",
                "explorerscompass", "flerovium", "flib", "geckolib",
                "goety", "goety_cataclysm", "ironfurnaces", "irons_spellbooks",
                "legendary_monsters", "lionfishapi", "lrtactical", "meteor_shower",
                "modernfix", "mowziesmobs", "mr_mine_treasure", "mru",
                "naturescompass", "noise_boost", "polymorph", "refinedstorage",
                "relics", "shetiphiancore", "shouldersurfing", "simplebedrockmodel",
                "slashblade", "solcarrot", "subtle_effects", "superbwarfare",
                "tacz", "touhou_little_maid", "xaerominimap", "xaeroworldmap",
                "yes_steve_model", "zetter"
        }) {
            if (!Boolean.parseBoolean(System.getProperty("stannum.mod." + id, "true"))) continue;
            var info = mods.getModFileById(id);
            if (info == null) continue;
            var file = info.getFile();
            if (Files.isRegularFile(file.getFilePath())) {
                roots.add(file.getSecureJar().getRootPath());
            }
        }
        System.getLogger("Stannum").log(System.Logger.Level.INFO, "Indexed mod archive roots: " + roots.size());
        return Set.copyOf(roots);
    }

    public static ModNamespaces forRoot(Path root) {
        return ROOTS.contains(root) ? new ModNamespaces(root) : null;
    }

    private final Path root;
    private final Map<String, Directory> assets = new ConcurrentHashMap<>();
    private final Map<String, Directory> data = new ConcurrentHashMap<>();

    private ModNamespaces(Path root) {
        this.root = root;
    }

    public record Directory(Path path, boolean missing) {}

    public Directory directory(PackType type, String namespace) {
        if (type != PackType.CLIENT_RESOURCES && type != PackType.SERVER_DATA) return null;
        var cache = type == PackType.CLIENT_RESOURCES ? assets : data;
        var known = cache.get(namespace);
        if (known != null || cache.size() >= LIMIT) return known;
        var path = root.resolve(type.getDirectory()).resolve(namespace);
        // An indeterminate stat must never poison the negative cache.
        var result = new Directory(path, Files.notExists(path));
        cache.putIfAbsent(namespace, result);
        return result;
    }
}
