package io.github.stannummc.stannum.startup;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import static org.objectweb.asm.Opcodes.ICONST_0;
import static org.objectweb.asm.Opcodes.ICONST_1;

public final class StartupHotpathsSmokeTest {
    public static void main(String[] args) throws Exception {
        verifyOpcodeNames();
        verifyScannerFlags();
        verifyPremainWithoutAsm();
        System.out.println("PASS: Mixin opcode names unchanged and Forge scan flag rewritten only at the verified site");
    }

    private static void verifyPremainWithoutAsm() throws Exception {
        Path agent = Path.of(StartupAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        String java = ProcessHandle.current().info().command().orElseThrow();
        Process process = new ProcessBuilder(java, "-javaagent:" + agent, "-version").redirectErrorStream(true).start();
        String output;
        try (var stream = process.getInputStream()) {
            output = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        check(process.waitFor() == 0 && output.contains("Java agent ready (premain)"),
                "Standalone premain needs to work without ASM: " + output);
    }

    private static void verifyOpcodeNames() throws Exception {
        Class<?> original = Class.forName(MixinOpcodePatch.CLASS_NAME);
        ClassNode node = read(original);
        check(MixinOpcodePatch.apply(node, original.getModule(), original.getClassLoader()), "Mixin fast path did not match");
        check(!MixinOpcodePatch.apply(node, original.getModule(), original.getClassLoader()), "A patched method matched twice");
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        byte[] bytes = writer.toByteArray();
        Class<?> optimized = new ClassLoader(original.getClassLoader()) {
            Class<?> define() {
                return defineClass(MixinOpcodePatch.CLASS_NAME, bytes, 0, bytes.length);
            }
        }.define();
        var baseline = original.getMethod("getOpcodeName", int.class);
        var result = optimized.getMethod("getOpcodeName", int.class);
        for (int opcode = -500; opcode < 1024; opcode++) {
            check(baseline.invoke(null, opcode).equals(result.invoke(null, opcode)), "Wrong name for " + opcode);
        }
    }

    private static void verifyScannerFlags() throws Exception {
        Class<?> original = Class.forName(ForgeScanPatch.CLASS_NAME, false, StartupHotpathsSmokeTest.class.getClassLoader());
        ClassNode node = read(original);
        check(scanFlag(node) == ICONST_0, "Expected vanilla scanner flags");
        check(ForgeScanPatch.apply(node, original.getModule()), "Forge fast path did not match");
        check(scanFlag(node) == ICONST_1, "Expected SKIP_CODE on the existing visitor call");
        check(!ForgeScanPatch.apply(node, original.getModule()), "An already modified visitor was patched");
    }

    private static int scanFlag(ClassNode target) {
        for (var method : target.methods) {
            if (!method.name.equals("fileVisitor")) continue;
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals("org/objectweb/asm/ClassReader")
                        && call.name.equals("accept") && call.getPrevious() instanceof InsnNode flags) return flags.getOpcode();
            }
        }
        throw new AssertionError("Scanner does not contain the expected call");
    }

    private static ClassNode read(Class<?> type) throws Exception {
        String name = type.getName().replace('.', '/') + ".class";
        try (var stream = type.getModule().getResourceAsStream(name)) {
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.EXPAND_FRAMES);
            return node;
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
