package io.github.stannummc.stannum.bootstrap;

import cpw.mods.modlauncher.LaunchPluginHandler;
import cpw.mods.modlauncher.Launcher;
import cpw.mods.modlauncher.TransformStore;
import cpw.mods.modlauncher.serviceapi.ILaunchPluginService;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;

import java.lang.reflect.Field;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** ModLauncher 10 dispatches named transformers and launch plugins separately. */
final class MixinClassProtection {
    private static final String PACKAGE = "io/github/stannummc/stannum/mixin/";

    private MixinClassProtection() {}

    @SuppressWarnings("unchecked")
    static void install() {
        try {
            boolean protect = Boolean.parseBoolean(System.getProperty("stannum.protectMixinClasses", "true"));
            MethodProtection methods = MethodProtection.configured();
            if (!protect && methods == null) return;

            Launcher launcher = Launcher.INSTANCE;
            if (launcher == null) return;
            var mixin = launcher.environment().findLaunchPlugin("mixin").orElse(null);
            if (mixin == null) {
                System.out.println("[Stannum Startup] Mixin protection unavailable, keeping normal class loading");
                return;
            }
            Object handler = field(Launcher.class, "launchPlugins").get(launcher);
            Field plugins = field(LaunchPluginHandler.class, "plugins");
            var registered = (Map<String, ILaunchPluginService>) plugins.get(handler);
            if (registered instanceof PluginRegistry) return;
            if (registered.getClass() != HashMap.class
                    || registered.get("mixin") != mixin || registered.containsKey(MethodProtection.NAME)) {
                System.out.println("[Stannum Startup] Skipping protection on a custom launch-plugin registry");
                return;
            }
            var registry = new PluginRegistry(registered, protect ? mixin : null, methods);
            if (protect) {
                Object store = field(Launcher.class, "transformStore").get(launcher);
                Field names = field(TransformStore.class, "classNeedsTransforming");
                var previous = (Set<String>) names.get(store);
                if (previous.getClass() != HashSet.class) {
                    System.out.println("[Stannum Startup] Skipping protection on a custom transformer registry");
                    return;
                }
                names.set(store, new TransformerNames(previous));
                try {
                    plugins.set(handler, registry);
                } catch (IllegalAccessException | RuntimeException failure) {
                    names.set(store, previous);
                    throw failure;
                }
            } else {
                plugins.set(handler, registry);
            }
            System.out.println("[Stannum Startup] Protection installed: mixin classes=" + protect
                    + ", selected methods=" + (methods != null));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            System.out.println("[Stannum Startup] Cannot install Mixin protection: " + failure);
        }
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException, IllegalAccessException {
        Field field = owner.getDeclaredField(name);
        if (!field.trySetAccessible()) throw new IllegalAccessException(field.toString());
        return field;
    }

    // Filter both existing and subsequent registrations, leaving class lookup at HashSet cost.
    private static final class TransformerNames extends HashSet<String> {
        TransformerNames(Set<String> registered) {
            addAll(registered);
        }

        @Override
        public boolean add(String name) {
            return !name.startsWith(PACKAGE) && super.add(name);
        }
    }

    // ModLauncher uses values() for dispatch, get() for service lookup and forEach() for lifecycle.
    // Publish consistent snapshots when Ending Library or RevelationFix adds a plugin during loading.
    private static final class PluginRegistry extends AbstractMap<String, ILaunchPluginService> {
        private final ILaunchPluginService mixin;
        private final MethodProtection methods;
        private volatile Views views;

        private record Views(Map<String, ILaunchPluginService> plugins, List<ILaunchPluginService> dispatch) {}

        PluginRegistry(Map<String, ILaunchPluginService> plugins, ILaunchPluginService mixin, MethodProtection methods) {
            this.mixin = mixin;
            this.methods = methods;
            var initial = new LinkedHashMap<>(plugins);
            if (methods != null) initial.put(methods.name(), methods);
            publish(initial);
        }

        private void publish(Map<String, ILaunchPluginService> plugins) {
            var dispatch = new ArrayList<ILaunchPluginService>(plugins.size());
            for (var plugin : plugins.values()) {
                // Sponge still has to validate Mixins and post-process loadable accessors.
                if (plugin != methods) {
                    dispatch.add(mixin == null || plugin == mixin ? plugin : new ScopedPlugin(plugin));
                }
            }
            // Keep the final pass last even when a plugin registers after us.
            if (methods != null && plugins.get(methods.name()) == methods) dispatch.add(methods);
            views = new Views(Collections.unmodifiableMap(plugins), List.copyOf(dispatch));
        }

        @Override
        public synchronized ILaunchPluginService put(String name, ILaunchPluginService plugin) {
            var updated = new LinkedHashMap<>(views.plugins());
            var previous = updated.put(name, plugin);
            publish(updated);
            return previous;
        }

        @Override
        public synchronized ILaunchPluginService remove(Object name) {
            var updated = new LinkedHashMap<>(views.plugins());
            var previous = updated.remove(name);
            if (previous != null) publish(updated);
            return previous;
        }

        @Override
        public synchronized void clear() {
            publish(new LinkedHashMap<>());
        }

        @Override
        public ILaunchPluginService get(Object name) {
            return views.plugins().get(name);
        }

        @Override
        public Set<Entry<String, ILaunchPluginService>> entrySet() {
            return views.plugins().entrySet();
        }

        @Override
        public Collection<ILaunchPluginService> values() {
            return views.dispatch();
        }
    }

    private record ScopedPlugin(ILaunchPluginService delegate) implements ILaunchPluginService {
        @Override
        public String name() {
            return delegate.name();
        }

        @Override
        public EnumSet<Phase> handlesClass(Type type, boolean empty) {
            return type.getInternalName().startsWith(PACKAGE) ? EnumSet.noneOf(Phase.class)
                    : delegate.handlesClass(type, empty);
        }

        @Override
        public EnumSet<Phase> handlesClass(Type type, boolean empty, String reason) {
            return type.getInternalName().startsWith(PACKAGE) ? EnumSet.noneOf(Phase.class)
                    : delegate.handlesClass(type, empty, reason);
        }

        @Override
        public int processClassWithFlags(Phase phase, ClassNode node, Type type, String reason) {
            return delegate.processClassWithFlags(phase, node, type, reason);
        }

        @Override
        public void customAuditConsumer(String name, Consumer<String[]> sink) {
            delegate.customAuditConsumer(name, sink);
        }
    }
}
