package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.TestPaths;
import io.github.stannummc.stannum.engine.BytecodeInstructions;

import it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.jar.JarFile;
import java.util.stream.Stream;

import static org.objectweb.asm.Opcodes.*;

public final class ModelPoseResetSmokeTest {
    private static final String PART = "net/minecraft/client/model/geom/ModelPart";
    private static final String RESET = "io/github/stannummc/stannum/compat/ModelPoseReset";
    private static final String SUBCLASS = "fixture/OverridePart";
    private static final String TEST = "io/github/stannummc/stannum/engine/render/ModelPoseResetSmokeTest";
    private static final String CONSTRUCTOR = "(Ljava/util/List;Ljava/util/Map;)V";
    private static final String STREAM = "()Ljava/util/stream/Stream;";
    private static final String PART_ACTION = "(L" + PART + ";)V";
    private static final String MAP = "Ljava/util/Map;";

    private static int nativeStreamCalls;
    private static int streamCalls;
    private static int resetCalls;
    private static int streamCloses;
    private static int changedWriterCalls;

    public static void main(String[] args) throws Exception {
        verifyModelBytecode("legendarymonsters-", "/entity/client/", ModelPoseResetPatcher.LEGENDARY_MONSTERS,
                "legendarymonsters/LegendaryMonstersModelPoseResetMixin", 34);
        verifyModelBytecode("L_Enders_Cataclysm-", "/client/model/entity/", ModelPoseResetPatcher.CATACLYSM,
                "cataclysm/ModelPoseResetCataclysmMixin", 21);
        verifyGenericConsumers();
        verifyVanillaTraversal();
        System.out.println("PASS: 34 Legendary and 21 Cataclysm model resets, generic flag writers, live topology and virtual fallback");
    }

    private static void verifyGenericConsumers() throws Exception {
        try (var in = resources("net/minecraft/client/renderer/entity/layers/WardenEmissiveLayer")) {
            if (ModelPoseResetPatcher.patchConsumers(read(in)) != 2) {
                throw new AssertionError("Expected both real Warden emission traversals");
            }
        }
        byte[] fixture = unrelatedModel();
        byte[] transformed = ModelPartTraversalExtension.transform(ModelPoseResetSmokeTest.class.getModule(), fixture);
        if (transformed == null) {
            throw new AssertionError("An unregistered class with a plain flag writer was missed");
        }
        var patched = new ClassNode();
        new ClassReader(transformed).accept(patched, 0);
        var run = patched.methods.stream().filter(method -> "run".equals(method.name)).findFirst().orElseThrow();
        var code = BytecodeInstructions.of(run).code();
        if (!(code[1] instanceof InvokeDynamicInsnNode)
                || !(code[2] instanceof MethodInsnNode direct) || !RESET.equals(direct.owner)
                || !"forEachPart".equals(direct.name)
                || !(code[4] instanceof MethodInsnNode original) || !"m_171331_".equals(original.name)) {
            throw new AssertionError("Plain writer was not rewritten, or a writer with extra instructions was rewritten");
        }
        Class<?> fixtureType = new ClassLoader(ModelPoseResetSmokeTest.class.getClassLoader()) {
            Class<?> loadFixture() {
                return defineClass(null, transformed, 0, transformed.length);
            }
        }.loadFixture();
        var part = Class.forName(PART.replace('/', '.'));
        var constructor = part.getConstructor(List.class, Map.class);
        Object child = constructor.newInstance(List.of(), Map.of());
        Object root = constructor.newInstance(List.of(), Map.of("child", child));
        fixtureType.getDeclaredMethod("run", part).invoke(null, root);
        var skipDraw = part.getField("f_233556_");
        if (!skipDraw.getBoolean(root) || !skipDraw.getBoolean(child) || changedWriterCalls != 2) {
            throw new AssertionError("Source flags or the unmodified writer's side effects were lost");
        }
        if (ModelPoseResetPatcher.patchConsumers(patched) != 0) {
            throw new AssertionError("Generic traversal rewrite is not idempotent");
        }
    }

    private static byte[] unrelatedModel() {
        String owner = "fixture/OtherModRenderer";
        String consumer = "Ljava/util/function/Consumer;";
        var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        writer.visit(V17, ACC_PUBLIC, owner, null, "java/lang/Object", null);
        var site = writer.visitMethod(ACC_PUBLIC | ACC_STATIC, "run", PART_ACTION, null, null);
        site.visitCode();
        for (String action : List.of("hide", "changedHide")) {
            site.visitVarInsn(ALOAD, 0);
            site.visitMethodInsn(INVOKEVIRTUAL, PART, "m_171331_", STREAM, false);
            site.visitInvokeDynamicInsn("accept", "()" + consumer, BytecodeInstructions.LAMBDA_METAFACTORY,
                    Type.getMethodType("(Ljava/lang/Object;)V"),
                    new Handle(H_INVOKESTATIC, owner, action, PART_ACTION, false), Type.getMethodType(PART_ACTION));
            site.visitMethodInsn(INVOKEINTERFACE, "java/util/stream/Stream", "forEach", "(" + consumer + ")V", true);
            var body = writer.visitMethod(ACC_PRIVATE | ACC_STATIC, action, PART_ACTION, null, null);
            body.visitCode();
            if ("changedHide".equals(action)) {
                body.visitMethodInsn(INVOKESTATIC, TEST, "recordChangedWriter", "()V", false);
            }
            body.visitVarInsn(ALOAD, 0);
            body.visitInsn(ICONST_1);
            body.visitFieldInsn(PUTFIELD, PART, "f_233556_", "Z");
            body.visitInsn(RETURN);
            body.visitMaxs(0, 0);
            body.visitEnd();
        }
        site.visitInsn(RETURN);
        site.visitMaxs(0, 0);
        site.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    public static void recordChangedWriter() {
        changedWriterCalls++;
    }

    private static void verifyModelBytecode(String prefix, String modelDir, String anchor, String mixin, int count)
            throws Exception {
        Path mods = TestPaths.mods();
        Path archive;
        try (var files = Files.list(mods)) {
            archive = files.filter(path -> path.getFileName().toString().startsWith(prefix))
                    .findFirst().orElseThrow();
        }
        String anchorEntry = anchor.replace('.', '/') + ".class";
        try (var jar = new JarFile(archive.toFile())) {
            Set<String> patched = new TreeSet<>();
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                if (!entry.getName().contains(modelDir) || !entry.getName().endsWith(".class")) {
                    continue;
                }
                ClassNode model;
                try (var in = jar.getInputStream(entry)) {
                    model = read(in);
                }
                if (!ModelPoseResetPatcher.patch(model)) {
                    continue;
                }
                patched.add(model.name.replace('/', '.'));
                verifyCall(model);
            }
            Set<String> targets = declaredTargets(mixin);
            if (patched.size() != count || !patched.equals(targets)) {
                throw new AssertionError("Patched targets differ from declared models for " + archive
                        + ". Expected " + count + ", matched " + patched.size());
            }
            ClassNode changed;
            try (var in = jar.getInputStream(jar.getJarEntry(anchorEntry))) {
                changed = read(in);
            }
            for (var method : changed.methods) {
                for (var instruction : method.instructions) {
                    if (instruction instanceof InvokeDynamicInsnNode call && call.name.equals("accept")) {
                        call.bsmArgs[1] = new Handle(H_INVOKEVIRTUAL, "java/lang/Object", "hashCode", "()I", false);
                    }
                }
            }
            if (ModelPoseResetPatcher.patch(changed)) {
                throw new AssertionError("An unrelated stream consumer was accepted for " + archive);
            }
        }
    }

    private static Set<String> declaredTargets(String mixin) throws Exception {
        ClassNode node;
        try (var in = resources("io/github/stannummc/stannum/mixin/" + mixin)) {
            node = read(in);
        }
        var annotations = new java.util.ArrayList<org.objectweb.asm.tree.AnnotationNode>();
        if (node.invisibleAnnotations != null) {
            annotations.addAll(node.invisibleAnnotations);
        }
        if (node.visibleAnnotations != null) {
            annotations.addAll(node.visibleAnnotations);
        }
        for (var annotation : annotations) {
            if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;") || annotation.values == null) {
                continue;
            }
            for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                if ("targets".equals(annotation.values.get(i)) && annotation.values.get(i + 1) instanceof List<?> names) {
                    Set<String> targets = new TreeSet<>();
                    for (Object name : names) {
                        targets.add((String) name);
                    }
                    return targets;
                }
            }
        }
        throw new AssertionError("Missing @Mixin targets on " + mixin);
    }

    private static void verifyCall(ClassNode node) {
        int resets = 0;
        for (var method : node.methods) {
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(RESET)) {
                    if (call.getOpcode() != INVOKESTATIC || !call.itf || !call.name.equals("reset")
                            || !call.desc.equals("(L" + PART + ";)V")) {
                        throw new AssertionError("Wrong replacement call");
                    }
                    resets++;
                }
            }
        }
        if (resets == 0) {
            throw new AssertionError("Missing replacement call");
        }
    }

    private static void verifyVanillaTraversal() throws Exception {
        ClassNode original;
        try (var in = resources(PART)) {
            original = read(in);
        }
        // An override from another mod must prevent installing direct access.
        var changed = new ClassNode();
        original.accept(changed);
        changed.methods.stream().filter(method -> method.name.equals("m_171331_")).findFirst().orElseThrow()
                .instructions.insert(new InsnNode(NOP));
        addReadOnlyWrapper(original);
        if (ModelPoseResetPatcher.patchAccess(changed) || !ModelPoseResetPatcher.patchAccess(original)) {
            throw new AssertionError("Unsafe ModelPart traversal accepted, or vanilla rejected");
        }

        // Entity Model Features makes ModelPart non-final. Reproduce a child overriding traversal and reset.
        original.access &= ~ACC_FINAL;
        // Test-only counter distinguishes real fast traversal from a silently falling back path.
        original.methods.stream().filter(method -> method.name.equals("m_171331_")).findFirst().orElseThrow()
                .instructions.insert(new MethodInsnNode(INVOKESTATIC, TEST, "recordNativeStream", "()V", false));
        var writer = new ClassWriter(0);
        original.accept(writer);
        byte[] helper;
        try (var in = resources(RESET)) {
            helper = in.readAllBytes();
        }
        var classes = Map.of(PART.replace('/', '.'), writer.toByteArray(), RESET.replace('/', '.'), helper,
                SUBCLASS.replace('/', '.'), subclass());
        ClassLoader loader = new ClassLoader(ModelPoseResetSmokeTest.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                byte[] bytecode = classes.get(name);
                if (bytecode == null) {
                    return super.loadClass(name, resolve);
                }
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    loaded = defineClass(name, bytecode, 0, bytecode.length);
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        };
        Class<?> part = loader.loadClass(PART.replace('/', '.'));
        var create = part.getConstructor(List.class, Map.class);
        Class<?> access = loader.loadClass(RESET.replace('/', '.'));
        var reset = access.getMethod("reset", part);
        var x = part.getField("f_104200_");

        var children = new Object2ObjectArrayMap<String, Object>();
        var grandchildren = new Object2ObjectArrayMap<String, Object>();
        Object root = create.newInstance(List.of(), children);
        Object branch = create.newInstance(List.of(), grandchildren);
        Object previous = create.newInstance(List.of(), new Object2ObjectArrayMap<>());
        Object replacement = create.newInstance(List.of(), new Object2ObjectArrayMap<>());
        children.put("branch", branch);
        grandchildren.put("leaf", previous);
        var wrap = part.getMethod("wrapChildren");
        wrap.invoke(root);
        wrap.invoke(branch);
        wrap.invoke(previous);
        wrap.invoke(replacement);
        x.setFloat(previous, 5.0F);
        reset.invoke(null, root);
        if (x.getFloat(previous) != 0.0F) {
            throw new AssertionError("First leaf did not reset");
        }
        grandchildren.put("leaf", replacement);
        x.setFloat(previous, 9.0F);
        x.setFloat(replacement, 12.0F);
        x.setFloat(root, 8.0F);
        x.setFloat(branch, 7.0F);
        reset.invoke(null, root);
        if (x.getFloat(previous) != 9.0F || x.getFloat(replacement) != 0.0F
                || x.getFloat(root) != 0.0F || x.getFloat(branch) != 0.0F) {
            throw new AssertionError("A same-size nested replacement was not respected");
        }

        if (nativeStreamCalls != 0) {
            throw new AssertionError("Vanilla model still allocated traversal streams");
        }
        Object unsupportedMap = create.newInstance(List.of(), Map.of());
        x.setFloat(unsupportedMap, 10.0F);
        reset.invoke(null, unsupportedMap);
        if (nativeStreamCalls != 1 || x.getFloat(unsupportedMap) != 0.0F) {
            throw new AssertionError("Unknown child map did not preserve the original traversal");
        }

        var subType = loader.loadClass(SUBCLASS.replace('/', '.'));
        Object special = subType.getConstructor(List.class, Map.class).newInstance(List.of(), Map.of());
        children.put("override1", special);
        children.put("override2", special);
        reset.invoke(null, root);
        if (streamCalls != 2 || resetCalls != 2 || streamCloses != 2) {
            throw new AssertionError("Overridden descendant bypassed, deduplicated, or left unclosed");
        }
        reset.invoke(null, special);
        if (streamCalls != 3 || resetCalls != 3 || streamCloses != 2) {
            throw new AssertionError("Overridden root no longer uses vanilla stream semantics");
        }
        var observed = new java.util.ArrayList<>();
        access.getMethod("forEachPart", part, Consumer.class).invoke(null, root, (Consumer<?>) observed::add);
        if (!observed.equals(List.of(root, branch, replacement, special, special))
                || nativeStreamCalls != 1 || streamCalls != 5 || streamCloses != 4) {
            throw new AssertionError("Direct flag traversal changed live preorder or the semantics of custom parts");
        }
        var childField = part.getDeclaredField("f_104213_");
        childField.setAccessible(true);
        var unsupported = Map.of("new", previous);
        childField.set(root, unsupported);
        if (access.getMethod("stannum$getResetChildren").invoke(root) != unsupported) {
            throw new AssertionError("A replaced map kept using the previous wrapper's backing map");
        }
    }

    private static void addReadOnlyWrapper(ClassNode model) {
        model.fields.stream().filter(field -> "f_104213_".equals(field.name)).findFirst().orElseThrow()
                .access &= ~ACC_FINAL;
        var method = new MethodNode(ACC_PUBLIC, "wrapChildren", "()V", null, null);
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new VarInsnNode(ALOAD, 0));
        method.instructions.add(new FieldInsnNode(GETFIELD, PART, "f_104213_", MAP));
        method.instructions.add(new MethodInsnNode(INVOKESTATIC, "java/util/Collections", "unmodifiableMap",
                "(" + MAP + ")" + MAP, false));
        method.instructions.add(new FieldInsnNode(PUTFIELD, PART, "f_104213_", MAP));
        method.instructions.add(new InsnNode(RETURN));
        method.maxStack = 2;
        method.maxLocals = 1;
        model.methods.add(method);
    }

    public static Stream<Object> overridingStream(Object part) {
        streamCalls++;
        return Stream.of(part).onClose(() -> streamCloses++);
    }

    public static void recordNativeStream() {
        nativeStreamCalls++;
    }

    public static void recordReset() {
        resetCalls++;
    }

    private static byte[] subclass() {
        var writer = new ClassWriter(0);
        writer.visit(V17, ACC_PUBLIC, SUBCLASS, null, PART, null);
        MethodVisitor constructor = writer.visitMethod(ACC_PUBLIC, "<init>", CONSTRUCTOR, null, null);
        constructor.visitCode();
        constructor.visitVarInsn(ALOAD, 0);
        constructor.visitVarInsn(ALOAD, 1);
        constructor.visitVarInsn(ALOAD, 2);
        constructor.visitMethodInsn(INVOKESPECIAL, PART, "<init>", CONSTRUCTOR, false);
        constructor.visitInsn(RETURN);
        constructor.visitMaxs(3, 3);
        constructor.visitEnd();

        MethodVisitor stream = writer.visitMethod(ACC_PUBLIC, "m_171331_", STREAM, null, null);
        stream.visitCode();
        stream.visitVarInsn(ALOAD, 0);
        stream.visitMethodInsn(INVOKESTATIC, TEST, "overridingStream", "(Ljava/lang/Object;)Ljava/util/stream/Stream;", false);
        stream.visitInsn(ARETURN);
        stream.visitMaxs(1, 1);
        stream.visitEnd();

        MethodVisitor reset = writer.visitMethod(ACC_PUBLIC, "m_233569_", "()V", null, null);
        reset.visitCode();
        reset.visitMethodInsn(INVOKESTATIC, TEST, "recordReset", "()V", false);
        reset.visitVarInsn(ALOAD, 0);
        reset.visitMethodInsn(INVOKESPECIAL, PART, "m_233569_", "()V", false);
        reset.visitInsn(RETURN);
        reset.visitMaxs(1, 1);
        reset.visitEnd();
        writer.visitEnd();
        return writer.toByteArray();
    }

    private static InputStream resources(String type) {
        var in = ModelPoseResetSmokeTest.class.getClassLoader().getResourceAsStream(type + ".class");
        if (in == null) {
            throw new AssertionError("Missing " + type);
        }
        return in;
    }

    private static ClassNode read(InputStream in) throws Exception {
        var node = new ClassNode();
        new ClassReader(in).accept(node, 0);
        return node;
    }
}
