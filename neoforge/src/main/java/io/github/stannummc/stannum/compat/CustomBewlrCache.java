package io.github.stannummc.stannum.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Render-thread memoizer for fresh {@link IClientItemExtensions#getCustomRenderer()} allocations.
 * Instance-independent renderers can share one allocation even across different extension classes.
 * Known factories whose renderers hold state retain independent extension entries.
 *
 * <p>Lifecycle guarantees:
 * <ul>
 *   <li>Strictly confined to the Render Thread; off-thread callers invoke {@code getCustomRenderer()} directly.</li>
 *   <li>Weak extension keys and weak resource identities track the render resources used by each entry.
 *       Both caches are discarded when the resource epoch changes.</li>
 *   <li>Explicitly cleared in {@code ItemRenderer#onResourceManagerReload(ResourceManager)} and automatically invalidated
 *       whenever {@link EntityModelSet} or {@link BlockEntityRenderDispatcher} identity changes.</li>
 * </ul>
 */
public final class CustomBewlrCache {
    private static final Logger LOGGER = LogManager.getLogger();
    public static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty("stannum.cacheCustomItemRenderers", "true"));

    private static final String[] STATELESS_ALLOCATOR_PREFIXES = {
            "com.github.L_Ender.cataclysm.",
            "com.github.alexmodguy.alexscaves.",
            "com.github.alexthe666.alexsmobs.",
            "io.redspace.ironsspellbooks.",
            "com.Polarice3.Goety.",
            "com.Polarice3.goety_cataclysm.",
            "com.eeeab.eeeabsmobs.",
            "com.github.dodo.dodosmobs.",
            "com.github.tartaricacid.netmusic.",
            "icyllis.modernui.mc.forge."
    };

    private static final Decision ORIGINAL = new Decision(false, null);
    private static final Decision PER_EXTENSION = new Decision(true, null);
    private static final ClassValue<Decision> FACTORIES = new ClassValue<>() {
        @Override
        protected Decision computeValue(Class<?> type) {
            try {
                return inspectFactory(type);
            } catch (RuntimeException | LinkageError failure) {
                OptimizationWarnings.fallback("cacheCustomItemRenderers", type.getName(), failure);
                return ORIGINAL;
            }
        }
    };

    private static final Map<IClientItemExtensions, BlockEntityWithoutLevelRenderer> CACHE = new WeakHashMap<>(64);
    private static final Map<Class<?>, BlockEntityWithoutLevelRenderer> SHARED_FACTORIES = new IdentityHashMap<>();
    private static final Map<ClassLoader, Map<String, BlockEntityWithoutLevelRenderer>> SHARED_RENDERERS =
            new IdentityHashMap<>();
    private static final AtomicLong RELOAD_EPOCH = new AtomicLong();
    private static long cacheEpoch;
    private static WeakReference<EntityModelSet> lastModelSetRef;
    private static WeakReference<BlockEntityRenderDispatcher> lastDispatcherRef;

    private record Decision(boolean cache, String sharedRenderer) {}

    private CustomBewlrCache() {}

    public static boolean isEligibleClassName(String className) {
        if (className == null || className.isEmpty()) {
            return false;
        }
        for (String prefix : STATELESS_ALLOCATOR_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isEligible(Class<?> extensionsClass) {
        return extensionsClass != null && FACTORIES.get(extensionsClass).cache();
    }

    private static Decision inspectFactory(Class<?> type) {
        ClassLoader loader = type.getClassLoader();
        if (loader == null) {
            return ORIGINAL;
        }
        BytecodeProbe probe = BytecodeProbe.fromClassLoader(loader);
        ItemRendererFactoryProbe.Factory factory = ItemRendererFactoryProbe.find(probe, type.getName());
        if (factory == null) {
            return ORIGINAL;
        }
        if (ItemRendererFactoryProbe.canShare(probe, factory)) {
            LOGGER.debug("Shared item renderer factory {} -> {}", type.getName(), factory.renderer());
            return new Decision(true, factory.renderer().replace('/', '.'));
        }
        if (isEligibleClassName(type.getName()) && hasIdentityEquality(type)) {
            LOGGER.debug("Per-extension item renderer factory {} -> {}", type.getName(), factory.renderer());
            return PER_EXTENSION;
        }
        return ORIGINAL;
    }

    private static boolean hasIdentityEquality(Class<?> type) {
        try {
            return type.getMethod("equals", Object.class).getDeclaringClass() == Object.class
                    && type.getMethod("hashCode").getDeclaringClass() == Object.class;
        } catch (ReflectiveOperationException unavailable) {
            return false;
        }
    }

    public static BlockEntityWithoutLevelRenderer resolve(IClientItemExtensions extensions) {
        if (extensions == null) {
            return null;
        }
        if (!ENABLED || !RenderSystem.isOnRenderThread()) {
            return extensions.getCustomRenderer();
        }
        Class<?> type = extensions.getClass();
        Decision decision = FACTORIES.get(type);
        if (!decision.cache()) {
            return extensions.getCustomRenderer();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return extensions.getCustomRenderer();
        }
        EntityModelSet modelSet = mc.getEntityModels();
        BlockEntityRenderDispatcher dispatcher = mc.getBlockEntityRenderDispatcher();
        if (modelSet == null || dispatcher == null) {
            return extensions.getCustomRenderer();
        }
        long epoch = RELOAD_EPOCH.get();
        if (cacheEpoch != epoch || lastModelSetRef == null || lastModelSetRef.get() != modelSet
                || lastDispatcherRef == null || lastDispatcherRef.get() != dispatcher) {
            clear(epoch);
            lastModelSetRef = new WeakReference<>(modelSet);
            lastDispatcherRef = new WeakReference<>(dispatcher);
        }
        String shared = decision.sharedRenderer();
        if (shared != null) {
            return sharedRenderer(extensions, type, shared);
        }
        BlockEntityWithoutLevelRenderer cached = CACHE.get(extensions);
        if (cached != null) {
            return cached;
        }
        BlockEntityWithoutLevelRenderer created = extensions.getCustomRenderer();
        if (created != null) {
            CACHE.put(extensions, created);
        }
        return created;
    }

    private static BlockEntityWithoutLevelRenderer sharedRenderer(
            IClientItemExtensions extensions, Class<?> type, String rendererName) {
        BlockEntityWithoutLevelRenderer cached = SHARED_FACTORIES.get(type);
        if (cached != null) {
            return cached;
        }
        BlockEntityWithoutLevelRenderer created = extensions.getCustomRenderer();
        if (created == null || !rendererName.equals(created.getClass().getName())) {
            return created;
        }
        var renderers = SHARED_RENDERERS.computeIfAbsent(created.getClass().getClassLoader(), key -> new HashMap<>());
        BlockEntityWithoutLevelRenderer shared = renderers.putIfAbsent(rendererName, created);
        if (shared == null) {
            shared = created;
        }
        SHARED_FACTORIES.put(type, shared);
        return shared;
    }

    public static void invalidate() {
        long epoch = RELOAD_EPOCH.incrementAndGet();
        if (RenderSystem.isOnRenderThread()) {
            clear(epoch);
        }
    }

    private static void clear(long epoch) {
        CACHE.clear();
        SHARED_FACTORIES.clear();
        SHARED_RENDERERS.clear();
        lastModelSetRef = null;
        lastDispatcherRef = null;
        cacheEpoch = epoch;
    }
}
