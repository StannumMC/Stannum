package io.github.stannummc.stannum.startup;

import io.github.stannummc.stannum.startup.shared.StartupWork;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;

/** Startup optimization and observation through the standard Java instrumentation entry points. */
public final class StartupAgent {
    private static Instrumentation activeInstrumentation;
    private static final Map<String, String> PHASES = Map.of(
            "cpw/mods/modlauncher/Launcher", "modlauncher",
            "net/minecraftforge/fml/loading/moddiscovery/ModDiscoverer", "forge-discovery",
            "net/neoforged/fml/loading/moddiscovery/ModDiscoverer", "neoforge-discovery",
            "net/minecraft/client/main/Main", "minecraft-main");

    private StartupAgent() {}

    public static void premain(String instance, Instrumentation instrumentation) {
        install(instance, instrumentation, "premain");
    }

    public static void agentmain(String arguments, Instrumentation instrumentation) {
        int separator = arguments == null ? -1 : arguments.indexOf('\n');
        if (separator <= 0 || !arguments.substring(0, separator).equals(System.getProperty(StartupWork.ATTACH_REQUEST))) {
            throw new IllegalStateException("No matching Stannum startup attach request");
        }
        install(arguments.substring(separator + 1), instrumentation, "agent-attach");
    }

    private static synchronized void install(String instance, Instrumentation instrumentation, String phase) {
        if (Boolean.getBoolean(StartupWork.AGENT_ACTIVE)) return;
        var pending = new ConcurrentHashMap<>(PHASES);
        if ("agent-attach".equals(phase)) pending.remove("cpw/mods/modlauncher/Launcher");
        instrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(ClassLoader loader, String name, Class<?> redefining,
                                    ProtectionDomain domain, byte[] bytes) {
                if (redefining == null && name != null) {
                    String classPhase = pending.get(name);
                    if (classPhase != null && pending.remove(name, classPhase)) {
                        StartupWork.milestone(classPhase);
                        if ("minecraft-main".equals(classPhase)) instrumentation.removeTransformer(this);
                    }
                }
                return null;
            }
        });
        StartupWork.milestone(phase);
        installHotpaths(instrumentation);
        if (instance != null && !instance.isBlank()) StartupWork.startReadAhead(Path.of(instance));
        activeInstrumentation = instrumentation;
        System.setProperty(StartupWork.AGENT_ACTIVE, "true");
        System.out.println("[Stannum Startup] Java agent ready (" + phase + ")");
    }

    /** Extends the existing client attach to bytecode rules owned by the game mod. */
    public static synchronized boolean registerGameTransformer(ClassLoader gameLoader,
                                                               BiFunction<Module, byte[], byte[]> rule) {
        if (activeInstrumentation == null) return false;
        activeInstrumentation.addTransformer(new ClassFileTransformer() {
            @Override
            public byte[] transform(Module module, ClassLoader loader, String name, Class<?> redefining,
                                    ProtectionDomain domain, byte[] bytes) {
                if (loader != gameLoader || redefining != null || name == null || name.startsWith("io/github/stannummc/stannum/")) {
                    return null;
                }
                return rule.apply(module, bytes);
            }
        });
        return true;
    }

    private static void installHotpaths(Instrumentation instrumentation) {
        // Check from the JDK-only entry point. Verifying the transformer class itself resolves ASM types.
        try {
            ClassLoader loader = StartupAgent.class.getClassLoader();
            Class.forName("org.objectweb.asm.ClassVisitor", false, loader);
            Class.forName("org.objectweb.asm.tree.ClassNode", false, loader);
            StartupHotpaths.install(instrumentation);
        } catch (ClassNotFoundException missing) {
            // The diagnostic agent also supports plain JVMs without Forge's ASM modules.
        } catch (LinkageError incompatible) {
            System.out.println("[Stannum Startup] Loader optimizations unavailable: " + incompatible);
        }
    }
}
