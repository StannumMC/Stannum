package io.github.stannummc.stannum.guard;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.Extensions;
import org.spongepowered.asm.mixin.transformer.ext.IExtension;
import org.spongepowered.asm.mixin.transformer.ext.ITargetClassContext;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.function.BiFunction;

/** Matches model traversals on the class that will actually be defined by the game loader. */
public final class ModelPartTraversalExtension implements IExtension {
    private static final Logger LOGGER = LogManager.getLogger("Stannum/MixinEngine");
    private static final byte[] GET_PARTS_NAME = "getAllParts".getBytes(StandardCharsets.US_ASCII);
    private static final Module GAME_MOD = ModelPartTraversalExtension.class.getModule();
    private static volatile boolean pendingRegistration = true;

    public static void install() {
        MixinEnvironment environment = MixinEnvironment.getCurrentEnvironment();
        if (environment.getActiveTransformer() instanceof IMixinTransformer transformer
                && transformer.getExtensions() instanceof Extensions extensions
                && extensions.getExtensions().stream().noneMatch(ModelPartTraversalExtension.class::isInstance)) {
            extensions.add(new ModelPartTraversalExtension());
            extensions.select(environment);
            installClassLoadRule();
        }
    }

    private static synchronized void installClassLoadRule() {
        if (!pendingRegistration || !Boolean.getBoolean("stannum.startup.agentActive")) return;
        pendingRegistration = false;
        try {
            Class<?> agent = Class.forName("io.github.stannummc.stannum.startup.StartupAgent", false,
                    ClassLoader.getSystemClassLoader());
            var register = agent.getMethod("registerGameTransformer", ClassLoader.class, BiFunction.class);
            boolean registered = (boolean) register.invoke(null, ModelPartTraversalExtension.class.getClassLoader(),
                    (BiFunction<Module, byte[], byte[]>) ModelPartTraversalExtension::transform);
            LOGGER.debug("Model part class-load traversal rule installed: {}", registered);
        } catch (ClassNotFoundException | NoSuchMethodException missingAgent) {
            LOGGER.debug("Model part traversal rule active on Mixin targets");
        } catch (ReflectiveOperationException | LinkageError incompatibleAgent) {
            LOGGER.debug("Model part traversal rule using Mixin targets", incompatibleAgent);
        }
    }

    static byte[] transform(Module source, byte[] bytes) {
        if (!source.canRead(GAME_MOD) || !GAME_MOD.isExported("io.github.stannummc.stannum.compat", source)
                || !mentionsTraversal(bytes)) {
            return null;
        }
        ClassReader reader = new ClassReader(bytes);
        ClassNode target = new ClassNode();
        reader.accept(target, 0);
        if (patch(target) == 0) {
            return null;
        }
        // The rewrite leaves the stack unchanged at every control-flow boundary.
        ClassWriter writer = new ClassWriter(reader, 0);
        target.accept(writer);
        return writer.toByteArray();
    }

    private static boolean mentionsTraversal(byte[] bytes) {
        for (int i = 0; i <= bytes.length - GET_PARTS_NAME.length; i++) {
            if (bytes[i] == GET_PARTS_NAME[0] && bytes[i + 1] == GET_PARTS_NAME[1]
                    && Arrays.equals(bytes, i, i + GET_PARTS_NAME.length, GET_PARTS_NAME, 0, GET_PARTS_NAME.length)) {
                return true;
            }
        }
        return false;
    }

    private static int patch(ClassNode node) {
        if (node.name.startsWith("io/github/stannummc/stannum/")) {
            return 0;
        }
        int sites = ModelTraversal.patch(node);
        if (sites != 0) {
            LOGGER.debug("Direct model traversal on {}: {} call sites", node.name, sites);
        }
        return sites;
    }

    @Override
    public boolean checkActive(MixinEnvironment environment) {
        return true;
    }

    @Override
    public void preApply(ITargetClassContext context) {}

    @Override
    public void postApply(ITargetClassContext context) {
        if (pendingRegistration && Boolean.getBoolean("stannum.startup.agentActive")) installClassLoadRule();
        ClassNode node = context.getClassNode();
        patch(node);
    }

    @Override
    public void export(MixinEnvironment environment, String name, boolean force, ClassNode classNode) {}
}
