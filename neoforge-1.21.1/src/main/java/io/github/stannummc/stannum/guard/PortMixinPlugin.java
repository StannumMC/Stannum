package io.github.stannummc.stannum.guard;

import java.io.IOException;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

public final class PortMixinPlugin implements IMixinConfigPlugin {
    private final Properties digests = PortContracts.expected();

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        String key = mixin.substring(mixin.lastIndexOf('.') + 1);
        var contract = PortContracts.TABLE.get(key);
        if (contract == null || !contract.type().equals(target) || !PortContracts.enabled(contract)) return false;
        try {
            var node = MixinService.getService().getBytecodeProvider().getClassNode(target, true);
            var digest = PortContracts.fingerprint(contract, node);
            if (!digest.isEmpty() && List.of(digests.getProperty(key, "").split(",")).contains(digest)) {
                return true;
            }
        } catch (IOException | ClassNotFoundException | RuntimeException | LinkageError ex) {
            LogManager.getLogger("Stannum").warn("Cannot inspect {} for {}: {}", target, key, ex.toString());
            return false;
        }
        LogManager.getLogger("Stannum").debug("Skipping {} on unrecognized {}", key, target);
        return false;
    }

    public void onLoad(String pkg) {}
    public String getRefMapperConfig() { return null; }
    public void acceptTargets(Set<String> mine, Set<String> others) {}
    public List<String> getMixins() { return null; }
    public void preApply(String target, ClassNode node, String name, IMixinInfo info) {}
    public void postApply(String target, ClassNode node, String name, IMixinInfo info) {}
}
