package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.EntitySectionRange;
import io.github.stannummc.stannum.compat.RulebreakerEntityLookup;
import io.github.stannummc.stannum.engine.render.ShadowPlaneOrderPatcher;
import io.github.stannummc.stannum.engine.render.WhitelistLogPatcher;
import it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import net.minecraft.core.Cursor3D;
import org.joml.Vector4f;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.objectweb.asm.Opcodes.*;

public final class FrameTailHotpathsSmokeTest {
    private static final String CURSOR = "net.minecraft.core.Cursor3D";
    private static final String FRUSTUM = "net.irisshaders.iris.shadows.frustum.advanced.AdvancedShadowCullingFrustum";
    private static final String ENTITY_SECTIONS = "net.minecraft.world.level.entity.EntitySectionStorage";
    private static final String VANILLA = "io.github.stannummc.stannum.mixin.vanilla.";
    private static final String OCULUS = "io.github.stannummc.stannum.mixin.oculus.";

    public static void main(String[] args) throws Exception {
        var probe = BytecodeProbe.fromClassLoader(FrameTailHotpathsSmokeTest.class.getClassLoader());
        testCursor(probe);
        testFrustum(probe);
        testRange(probe);
        testRulebreaker();
        testPhysicsCallback();
        testWhitelistLog(probe);
        System.out.println("PASS frame-tail collision cursor, shadow plane results, section ranges and boxed entity ids");
    }

    private static void testWhitelistLog(BytecodeProbe probe) {
        check(WhitelistLogPatcher.matches(probe), "Embeddium++ whitelist debug call not detected");
        var woven = new ClassNode();
        probe.findClass(WhitelistLogPatcher.UPSTREAM).accept(woven);
        var check = method(woven, "embPlus$isWhitelisted");
        check(!WhitelistLogPatcher.patch(woven), "Whitelist method with no verified Mixin origin was modified");
        var merged = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        merged.values = List.of("mixin", WhitelistLogPatcher.UPSTREAM);
        check.visibleAnnotations = List.of(merged);
        var message = java.util.Arrays.stream(check.instructions.toArray())
                .filter(i -> i instanceof LdcInsnNode text && "Whitelist checked for {}".equals(text.cst))
                .map(LdcInsnNode.class::cast).findFirst().orElseThrow();
        message.cst = "Other diagnostic {}";
        check(!WhitelistLogPatcher.patch(woven), "An unrelated log message was deferred");
        message.cst = "Whitelist checked for {}";
        check(WhitelistLogPatcher.patch(woven) && !WhitelistLogPatcher.patch(woven),
                "Verified whitelist log must be rewritten once");
        check(java.util.Arrays.stream(check.instructions.toArray())
                        .anyMatch(i -> i instanceof MethodInsnNode call && "org/apache/logging/log4j/Logger".equals(call.owner)
                                && "warn".equals(call.name)), "Whitelist warning was altered");
    }

    private static void testCursor(BytecodeProbe probe) throws Exception {
        check(CollisionCursorPatcher.matches(probe), "Cursor detection");
        ClassNode cursor = read(CURSOR);
        addHelper(cursor, read(VANILLA + "CollisionCursorMixin"));
        MethodNode advance = method(cursor, "m_122304_");
        var changed = new org.objectweb.asm.tree.InsnNode(NOP);
        advance.instructions.insert(changed);
        check(!CollisionCursorPatcher.patch(cursor), "Modified cursor must be preserved");
        advance.instructions.remove(changed);
        check(CollisionCursorPatcher.patch(cursor) && !CollisionCursorPatcher.patch(cursor), "Cursor weaving");
        Class<?> type = define(cursor);
        var constructor = type.getConstructor(int.class, int.class, int.class, int.class, int.class, int.class);
        Method step = type.getMethod("m_122304_"), x = type.getMethod("m_122305_"), y = type.getMethod("m_122306_"),
                z = type.getMethod("m_122307_"), edge = type.getMethod("m_122308_");
        for (int width : new int[] {1, 2, 5}) {
            for (int height : new int[] {1, 3, 7}) {
                Cursor3D original = new Cursor3D(-4, -1, 15, -5 + width, -2 + height, 19);
                Object optimized = constructor.newInstance(-4, -1, 15, -5 + width, -2 + height, 19);
                for (int i = 0; i <= width * height * 5 + 1; i++) {
                    check(original.m_122304_() == (boolean) step.invoke(optimized)
                            && original.m_122305_() == (int) x.invoke(optimized)
                            && original.m_122306_() == (int) y.invoke(optimized)
                            && original.m_122307_() == (int) z.invoke(optimized)
                            && original.m_122308_() == (int) edge.invoke(optimized), "Cursor point or boundary changed");
                }
            }
        }
        check(!(boolean) step.invoke(constructor.newInstance(0, 0, 0, -1, 0, 0)), "Zero-width range");
    }

    private static void testFrustum(BytecodeProbe probe) throws Exception {
        check(ShadowPlaneOrderPatcher.matches(probe), "Shadow box detection");
        ClassNode stock = read(FRUSTUM);
        Class<?> original = define(stock);
        addHelper(stock, read(OCULUS + "ShadowPlaneOrderMixin"));
        check(ShadowPlaneOrderPatcher.patch(stock) && !ShadowPlaneOrderPatcher.patch(stock), "Shadow weaving");
        Class<?> optimized = define(stock);
        Vector4f[] planes = {new Vector4f(1, 0, 0, 8), new Vector4f(0, 0, -1, 8),
                new Vector4f(-0.25f, 0.5f, -0.8f, 9), new Vector4f(-0.0f, 0.0f, Float.NaN, 1)};
        Object before = frustum(original, planes);
        Object after = frustum(optimized, planes);
        Method baseline = corner(original), candidate = corner(optimized);
        Random random = new Random(527);
        for (int step = 0; step < 4000; step++) {
            float x = random.nextFloat() * 100 - 50, y = random.nextFloat() * 100 - 50, z = step % 70 - 35;
            Object[] box = {x, y, z, x + 0.5f, y + 3.0f, z + 3.5f};
            check(baseline.invoke(before, box).equals(candidate.invoke(after, box)), "Shadow box verdict changed");
        }
    }

    private static Object frustum(Class<?> type, Vector4f[] planes) throws Exception {
        var c = type.getConstructors()[0];
        var matrix = new org.joml.Matrix4f();
        Object instance = c.newInstance(matrix, matrix, new org.joml.Vector3f(0, 1, 0), null);
        var buffer = type.getDeclaredField("planes");
        buffer.setAccessible(true);
        System.arraycopy(planes, 0, (Vector4f[]) buffer.get(instance), 0, planes.length);
        var count = type.getDeclaredField("planeCount");
        count.setAccessible(true);
        count.setInt(instance, planes.length);
        return instance;
    }

    private static Method corner(Class<?> type) throws Exception {
        Method method = type.getDeclaredMethod("checkCornerVisibility", float.class, float.class, float.class,
                float.class, float.class, float.class);
        method.setAccessible(true);
        return method;
    }

    private static void testRange(BytecodeProbe probe) throws Exception {
        check(EntitySectionRangePatcher.matches(probe), "Entity section detection");
        ClassNode target = read(ENTITY_SECTIONS);
        check(EntitySectionRangePatcher.patch(target) && !EntitySectionRangePatcher.patch(target), "Entity section weaving");
        define(target).getDeclaredConstructors();
        var sections = new LongAVLTreeSet(new long[] {Long.MIN_VALUE, -10, -5, -1, 0, 1, 10, Long.MAX_VALUE});
        for (long from : new long[] {Long.MIN_VALUE, -11, -10, -1, 0, 1, 3}) {
            for (long to : new long[] {-1, 1, 2, 15, Long.MAX_VALUE}) {
                if (to < from) continue;
                var old = sections.subSet(from, to).iterator();
                var next = EntitySectionRange.iterator(sections, from, to);
                long key = 0;
                while (old.hasNext()) {
                    check(next.hasNext(), "Direct iterator ended early");
                    key = next.nextLong();
                    check(key == old.nextLong(), "Section key order or bound changed");
                }
                if (next.hasNext()) check(next.nextLong() >= to, "Direct iterator missed an in-range key");
            }
        }
    }

    private static void testRulebreaker() {
        var mirrors = new ConcurrentHashMap<Integer, Float>();
        var bosses = new HashSet<Integer>();
        for (int id : new int[] {-32768, -1, 1, 8_001, 8_513, Integer.MAX_VALUE}) {
            check(RulebreakerEntityLookup.get(mirrors, id) == null && !RulebreakerEntityLookup.contains(bosses, id),
                    "An absent id must remain absent");
            mirrors.put(id, 10.5f);
            bosses.add(id);
            check(Float.valueOf(10.5f).equals(RulebreakerEntityLookup.get(mirrors, id))
                    && RulebreakerEntityLookup.contains(bosses, id)
                    && RulebreakerEntityLookup.contains(Set.of(id), id), "Visible entity state changed");
            mirrors.remove(id);
            bosses.remove(id);
        }
    }

    private static int capturedVertices;

    public static void captureVertex() {
        capturedVertices++;
    }

    private static void testPhysicsCallback() throws Exception {
        var target = new ClassNode();
        target.version = V17;
        target.access = ACC_PUBLIC;
        target.name = "net/caffeinemc/mods/sodium/api/vertex/format/common/ModelVertex";
        target.superName = "java/lang/Object";
        String callback = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
        String desc = "(JFFFIFFIIIL" + callback + ";)V";
        var handler = new MethodNode(ACC_PRIVATE | ACC_STATIC, "mergedHandler", desc, null, null);
        handler.instructions.add(new MethodInsnNode(INVOKESTATIC,
                FrameTailHotpathsSmokeTest.class.getName().replace('.', '/'), "captureVertex", "()V", false));
        handler.instructions.add(new InsnNode(RETURN));
        handler.maxStack = 1;
        handler.maxLocals = 12;
        var merged = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        merged.values = List.of("mixin", "net.diebuddies.mixins.sodium.MixinQuad");
        handler.visibleAnnotations = List.of(merged);
        target.methods.add(handler);

        var write = new MethodNode(ACC_PUBLIC | ACC_STATIC, "write", "(JFFFIFFIII)V", null, null);
        write.instructions.add(new VarInsnNode(LLOAD, 0));
        for (int i = 2; i <= 10; i++) {
            write.instructions.add(new VarInsnNode(i == 5 || i >= 8 ? ILOAD : FLOAD, i));
        }
        write.instructions.add(new TypeInsnNode(NEW, callback));
        write.instructions.add(new InsnNode(DUP));
        write.instructions.add(new LdcInsnNode("write"));
        write.instructions.add(new InsnNode(ICONST_0));
        write.instructions.add(new MethodInsnNode(INVOKESPECIAL, callback, "<init>", "(Ljava/lang/String;Z)V", false));
        write.instructions.add(new MethodInsnNode(INVOKESTATIC, target.name, handler.name, desc, false));
        write.instructions.add(new InsnNode(RETURN));
        write.maxStack = 16;
        write.maxLocals = 11;
        target.methods.add(write);

        var read = new VarInsnNode(ALOAD, 11);
        var pop = new InsnNode(POP);
        var use = new InsnList();
        use.add(read);
        use.add(pop);
        handler.instructions.insert(use);
        check(!PhysicsVertexCallbackPatcher.patch(target), "Callback use must keep allocation");
        handler.instructions.remove(read);
        handler.instructions.remove(pop);
        check(PhysicsVertexCallbackPatcher.patch(target) && !PhysicsVertexCallbackPatcher.patch(target), "Physics callback weaving");
        var type = define(target);
        var methods = type.getDeclaredMethods();
        for (Method method : methods) {
            if (method.getName().equals("write")) method.invoke(null, 0L, 0f, 0f, 0f, 0, 0f, 0f, 0, 0, 0);
        }
        check(capturedVertices == 1, "Physics handler side effect missing");
    }

    private static void addHelper(ClassNode target, ClassNode mixin) {
        mixin.fields.stream().filter(f -> f.name.startsWith("stannum$")).forEach(target.fields::add);
        for (MethodNode helper : mixin.methods) {
            if (!helper.name.startsWith("stannum$")) continue;
            for (var instruction : helper.instructions) {
                if (instruction instanceof FieldInsnNode field && field.owner.equals(mixin.name)) field.owner = target.name;
                if (instruction instanceof MethodInsnNode call && call.owner.equals(mixin.name)) call.owner = target.name;
                if (instruction instanceof FrameNode frame && frame.local != null) {
                    frame.local.replaceAll(value -> mixin.name.equals(value) ? target.name : value);
                }
            }
            if (helper.visibleAnnotations == null) helper.visibleAnnotations = new ArrayList<>();
            var merged = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
            merged.values = List.of("mixin", mixin.name.replace('/', '.'));
            helper.visibleAnnotations.add(merged);
            target.methods.add(helper);
        }
    }

    private static MethodNode method(ClassNode node, String name) {
        return node.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
    }

    private static ClassNode read(String name) throws Exception {
        try (var stream = FrameTailHotpathsSmokeTest.class.getClassLoader()
                .getResourceAsStream(name.replace('.', '/') + ".class")) {
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.EXPAND_FRAMES);
            return node;
        }
    }

    private static Class<?> define(ClassNode node) {
        var writer = new ClassWriter(0);
        node.accept(writer);
        byte[] bytes = writer.toByteArray();
        return new ClassLoader(FrameTailHotpathsSmokeTest.class.getClassLoader()) {
            Class<?> define() { return defineClass(null, bytes, 0, bytes.length); }
        }.define();
    }

    private static void check(boolean passed, String description) {
        if (!passed) throw new AssertionError(description);
    }
}
