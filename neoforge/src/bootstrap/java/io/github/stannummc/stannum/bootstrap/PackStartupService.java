package io.github.stannummc.stannum.bootstrap;

import cpw.mods.modlauncher.api.IEnvironment;
import cpw.mods.modlauncher.api.ITransformationService;
import cpw.mods.modlauncher.api.ITransformer;
import io.github.stannummc.stannum.startup.shared.StartupWork;
import net.neoforged.fml.loading.FMLPaths;

import java.util.List;
import java.util.Set;

public final class PackStartupService implements ITransformationService {
    @Override
    public String name() {
        return "stannum_startup";
    }

    @Override
    public void onLoad(IEnvironment environment, Set<String> services) {
        StartupWork.milestone("neoforge-service-onload");
        var instance = FMLPaths.GAMEDIR.get();
        if (instance != null) StartupWork.startReadAhead(instance);
    }

    @Override
    public void initialize(IEnvironment environment) {
        StartupWork.milestone("neoforge-service");
        environment.getProperty(IEnvironment.Keys.GAMEDIR.get()).ifPresent(instance -> {
            StartupWork.startReadAhead(instance);
            if ("forgeclient".equals(environment.getProperty(IEnvironment.Keys.LAUNCHTARGET.get()).orElse(""))) {
                AutoAttach.request(instance.toAbsolutePath().normalize());
            }
        });
    }

    @Override
    public List<? extends ITransformer<?>> transformers() {
        return List.of();
    }
}
