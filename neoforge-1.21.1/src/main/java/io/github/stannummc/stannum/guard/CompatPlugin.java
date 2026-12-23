package io.github.stannummc.stannum.guard;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Inspect optional targets without initializing them or resolving client classes on a server. */
public final class CompatPlugin implements IMixinConfigPlugin {
    private static final System.Logger LOG = System.getLogger("Stannum");
    private final Set<String> vectorTargets = new HashSet<>();
    private final Properties targets = new Properties();

    @Override
    public void onLoad(String pkg) {
        try (var in = CompatPlugin.class.getResourceAsStream("/stannum-targets.properties")) {
            if (in != null) targets.load(in);
        } catch (IOException failure) {
            LOG.log(System.Logger.Level.WARNING, "Cannot read optional target list", failure);
        }
    }

    @Override
    public List<String> getMixins() {
        List<String> active = new ArrayList<>();
        var mods = LoadingModList.get();
        if (mods == null) return active;
        if (enabled("modNamespaces")) active.add("ModNamespacesMixin");
        for (String name : targets.stringPropertyNames().stream().sorted().toList()) {
            String[] rule = targets.getProperty(name).split(" ");
            if (rule.length != 4 || !enabled("mod." + rule[0]) || !enabled(name)) continue;
            if (rule[1].equals("client") && !FMLEnvironment.dist.isClient()) continue;
            var info = mods.getModFileById(rule[0]);
            if (info == null) continue;
            if (rule[3].equals("structural")) {
                active.add(name);
                continue;
            }
            var file = info.getFile();
            var path = file.findResource((rule[2].replace('.', '/') + ".class").split("/"));
            try {
                if (Files.isRegularFile(path) && PortContracts.digest(Files.readAllBytes(path)).equals(rule[3])) {
                    if (name.startsWith("ModelVectorsMixin.")) vectorTargets.add(rule[2]);
                    else active.add(name);
                } else {
                    LOG.log(System.Logger.Level.DEBUG, "Skipping changed target " + rule[2]);
                }
            } catch (IOException failure) {
                LOG.log(System.Logger.Level.WARNING, "Cannot inspect " + rule[2], failure);
            }
        }
        if (!vectorTargets.isEmpty() && enabled("ModelVectorsMixin")) active.add("ModelVectorsMixin");
        if (FMLEnvironment.dist.isClient() && enabled("modelPoseReset") && enabled("mod.minecraft")) {
            active.add("ModelChildrenMixin");
            ModelPartTraversalExtension.install();
        }
        LOG.log(System.Logger.Level.INFO, "Optional integrations: " + active);
        return active;
    }

    private static boolean enabled(String key) {
        return Boolean.parseBoolean(System.getProperty("stannum." + key, "true"));
    }

    public boolean shouldApplyMixin(String target, String name) {
        return !name.endsWith(".ModelVectorsMixin") || vectorTargets.contains(target);
    }

    public String getRefMapperConfig() { return null; }
    public void acceptTargets(Set<String> mine, Set<String> others) {}
    public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}
    public void postApply(String target, ClassNode node, String name, IMixinInfo info) {
        if (name.endsWith("EnumsMixin")) EnumIteration.patch(node);
        if (name.endsWith("PoseMixin")) ModelTraversal.patch(node);
    }
}
