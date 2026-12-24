package io.github.stannummc.stannum.bootstrap;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import io.github.stannummc.stannum.startup.shared.StartupWork;
import net.minecraftforge.fml.loading.FMLPaths;

import java.util.List;
import java.util.Set;

/**
 * QuickBoot demonstrates parameter-free startup through Forge discovery. This implementation uses
 * the published ModLauncher, Forge and JDK Attach entry points.
 */
public final class PackStartupService implements ITransformationService {
    private IEnvironment startupEnvironment;
    private boolean attachRequested;

    @Override
    public String name() {
        return "stannum_startup";
    }

    @Override
    public void onLoad(IEnvironment environment, Set<String> services) {
        startupEnvironment = environment;
        StartupWork.milestone("forge-service-onload");
        // Forge's discovery pass already supplies this path before ModLauncher publishes its options.
        var instance = FMLPaths.GAMEDIR.get();
        if (instance != null) StartupWork.startReadAhead(instance);
    }

    @Override
    public void argumentValues(OptionResult options) {
        requestClientAttach(startupEnvironment);
    }

    @Override
    public void initialize(IEnvironment environment) {
        environment.getProperty(IEnvironment.Keys.GAMEDIR.get()).ifPresent(instance -> {
            StartupWork.milestone("forge-service");
            StartupWork.startReadAhead(instance);
            System.out.println("[Stannum Startup] Forge service initialized for " + instance.getFileName());
        });
        requestClientAttach(environment);
        startupEnvironment = null;
    }

    private void requestClientAttach(IEnvironment environment) {
        if (attachRequested || environment == null
                || !"forgeclient".equals(environment.getProperty(IEnvironment.Keys.LAUNCHTARGET.get()).orElse(""))) return;
        environment.getProperty(IEnvironment.Keys.GAMEDIR.get()).ifPresent(instance -> {
            attachRequested = true;
            AutoAttach.request(instance);
        });
    }

    @Override
    public List<ITransformer> transformers() {
        // ModLauncher 10 gathers transformers after discovery, before the game loader starts.
        MixinClassProtection.install();
        return Boolean.parseBoolean(System.getProperty("stannum.startup.concurrentLaunchPlugins", "true"))
                ? List.of(new LaunchPluginRegistryPatch()) : List.of();
    }
}
