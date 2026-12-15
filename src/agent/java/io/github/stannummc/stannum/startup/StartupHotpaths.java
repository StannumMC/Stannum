package io.github.stannummc.stannum.startup;

import io.github.stannummc.stannum.startup.shared.StartupWork;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;

import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.instrument.UnmodifiableClassException;
import java.security.ProtectionDomain;

/** Affects only the two class names owned by the Forge and Mixin loader layers. */
final class StartupHotpaths implements ClassFileTransformer {
    private final boolean mixinOpcodes;
    private final boolean forgeScan;

    private StartupHotpaths(boolean mixinOpcodes, boolean forgeScan) {
        this.mixinOpcodes = mixinOpcodes;
        this.forgeScan = forgeScan;
    }

    static void install(Instrumentation instrumentation) {
        boolean mixinOpcodes = enabled("mixinOpcodes");
        boolean forgeScan = enabled("forgeScan");
        if (!mixinOpcodes && !forgeScan) return;
        var transformer = new StartupHotpaths(mixinOpcodes, forgeScan);
        boolean retransform = instrumentation.isRetransformClassesSupported();
        instrumentation.addTransformer(transformer, retransform);
        if (!retransform) return;
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            String name = type.getName();
            if (!(mixinOpcodes && MixinOpcodePatch.CLASS_NAME.equals(name)
                    || forgeScan && ForgeScanPatch.CLASS_NAME.equals(name)) || !instrumentation.isModifiableClass(type)) {
                continue;
            }
            try {
                instrumentation.retransformClasses(type);
            } catch (UnmodifiableClassException | RuntimeException | LinkageError failure) {
                System.out.println("[Stannum Startup] Could not retransform " + name + ": " + failure);
            }
        }
    }

    private static boolean enabled(String feature) {
        return Boolean.parseBoolean(System.getProperty("stannum.startup." + feature, "true"));
    }

    @Override
    public byte[] transform(Module module, ClassLoader loader, String name, Class<?> redefining,
                            ProtectionDomain domain, byte[] bytes) {
        boolean mixin = mixinOpcodes && MixinOpcodePatch.INTERNAL_NAME.equals(name);
        boolean forge = forgeScan && ForgeScanPatch.INTERNAL_NAME.equals(name);
        if (!mixin && !forge) return null;
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassNode target = new ClassNode();
            reader.accept(target, ClassReader.EXPAND_FRAMES);
            if (!(mixin ? MixinOpcodePatch.apply(target, module, loader) : ForgeScanPatch.apply(target, module))) {
                System.out.println("[Stannum Startup] Skipped " + name + " (different bytecode)");
                return null;
            }
            ClassWriter writer = new ClassWriter(reader, 0);
            target.accept(writer);
            byte[] result = writer.toByteArray();
            String feature = mixin ? "mixin-opcodes" : "forge-scan";
            StartupWork.milestone(feature);
            System.out.println("[Stannum Startup] Prepared " + feature + (redefining == null ? " at class load" : " by retransformation"));
            return result;
        } catch (Exception | LinkageError failure) {
            System.out.println("[Stannum Startup] Could not transform " + name + ": " + failure);
            return null;
        }
    }
}
