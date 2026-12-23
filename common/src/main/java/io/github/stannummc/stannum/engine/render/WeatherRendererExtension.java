package io.github.stannummc.stannum.engine.render;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

/** Runs after MixinExtras has materialized its deferred weather operations and local captures. */
public final class WeatherRendererExtension implements IExtension {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/MixinEngine");
    private static final String TARGET = WeatherRendererPatcher.TARGET.replace('.', '/');

    public static void install() {
        MixinEnvironment environment = MixinEnvironment.getCurrentEnvironment();
        if (environment.getActiveTransformer() instanceof IMixinTransformer transformer
                && transformer.getExtensions() instanceof Extensions extensions
                && extensions.getExtensions().stream().noneMatch(WeatherRendererExtension.class::isInstance)) {
            extensions.add(new WeatherRendererExtension());
            extensions.select(environment);
        }
    }

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {}

    @Override
    public void postApply(ITargetClassContext context) {
        ClassNode node = context.getClassNode();
        if (!TARGET.equals(node.name)) return;
        var result = WeatherRendererPatcher.patch(node);
        LOGGER.debug("Weather renderer: per-draw random={}, direct color sites={}, unboxed color fallback={}, native columns={}",
                result.randomReused(), result.directColorSites(), result.unboxedFallback(), result.nativeColumns());
    }

    @Override
    public void export(MixinEnvironment environment, String name, boolean force, ClassNode classNode) {}
}
