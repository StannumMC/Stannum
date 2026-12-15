package io.github.stannummc.stannum.engine;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.MethodRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.jar.JarFile;

import static org.objectweb.asm.Opcodes.ACC_PUBLIC;
import static org.objectweb.asm.Opcodes.ACC_STATIC;

public final class ArcanaCameraSelectionSmokeTest {
    public static void main(String[] args) throws Throwable {
        check(!ArcanaCameraSelectionPatcher.matches(new BytecodeProbe(name -> null)), "Missing Arcana");
        String sample = System.getenv("STANNUM_ARCANA_SAMPLE");
        if (sample == null) return;

        byte[] binary;
        try (var jar = new JarFile(Path.of(sample).toFile())) {
            String entry = ArcanaCameraSelectionPatcher.TARGET.replace('.', '/') + ".class";
            try (var in = jar.getInputStream(jar.getJarEntry(entry))) {
                binary = in.readAllBytes();
            }
        }

        var source = read(binary);
        check(ArcanaCameraSelectionPatcher.matches(new BytecodeProbe(name -> source)), "Exact Arcana match");
        MethodHandle baseline = extract(source);
        check(ArcanaCameraSelectionPatcher.patch(source), "Patch installed");
        check(!ArcanaCameraSelectionPatcher.patch(source), "Patch installed only once");
        MethodHandle candidate = extract(source);

        var ambiguous = read(binary);
        var duplicate = new MethodNode(ACC_PUBLIC | ACC_STATIC, "duplicate", "(FJ)V", null, null);
        frameMethod(ambiguous).accept(duplicate);
        ambiguous.methods.add(duplicate);
        check(!ArcanaCameraSelectionPatcher.patch(ambiguous), "Ambiguous candidate left alone");

        var sameDeadline = new Surface("sameDeadline", true, true, Long.MIN_VALUE);
        var selected = new Surface("selected", true, true, Long.MIN_VALUE);
        var late = new Surface("late", true, true, Long.MAX_VALUE);
        var standard = new Surface("standard", true, false, Long.MIN_VALUE);
        var inactive = new Surface("inactive", false, true, Long.MIN_VALUE);
        var mixed = List.of(inactive, standard, late, selected, sameDeadline);
        for (var input : List.of(List.<Surface>of(), List.of(selected), List.of(inactive), mixed)) {
            check(runFrame(baseline, input).equals(runFrame(candidate, input)), "Frame call sequence: " + input);
        }
        check(runFrame(candidate, List.of()).contains("maintain:-"), "Empty frame still maintains camera state");
        var traced = runFrame(candidate, mixed);
        check(traced.contains("maintain:selected") && traced.contains("render:standard")
                && traced.contains("render:selected") && !traced.contains("render:sameDeadline"), "Stable deadline tie");
        Fixture.paused = true;
        check(runFrame(baseline, mixed).equals(runFrame(candidate, mixed)), "Paused frame");
        Fixture.paused = false;
        measure(baseline, candidate, List.of());
        measure(baseline, candidate, mixed);
        System.out.println("PASS Arcana camera selection from the actual zDFnc222 method");
    }

    private static ClassNode read(byte[] binary) {
        var node = new ClassNode();
        new ClassReader(binary).accept(node, 0);
        return node;
    }

    private static MethodNode frameMethod(ClassNode node) {
        return node.methods.stream().filter(m -> m.name.equals("zDFnc222")).findFirst().orElseThrow();
    }

    private static MethodHandle extract(ClassNode source) throws ReflectiveOperationException {
        String target = "fixture/ArcanaFrame";
        var remapper = new Remapper() {
            @Override public String map(String name) {
                if (name.equals(source.name)) return target;
                return switch (name) {
                    case "group/taczexpands/dist/HDoqtZlz" -> Type.getInternalName(Hooks.class);
                    case "group/taczexpands/dist/B0UzWSV4" -> Type.getInternalName(Camera.class);
                    case "group/taczexpands/dist/sV1PkX4h" -> Type.getInternalName(Surface.class);
                    case "net/minecraft/client/Minecraft" -> Type.getInternalName(Game.class);
                    case "net/minecraft/client/multiplayer/ClientLevel", "net/minecraft/client/player/LocalPlayer" -> "java/lang/Object";
                    default -> name;
                };
            }
        };
        var fixture = new ClassWriter(0);
        fixture.visit(source.version, ACC_PUBLIC, target, null, Type.getInternalName(Fixture.class), null);
        frameMethod(source).accept(new MethodRemapper(fixture.visitMethod(ACC_PUBLIC | ACC_STATIC,
                "frame", "(FJ)V", null, null), remapper));
        fixture.visitEnd();
        byte[] code = fixture.toByteArray();
        class FixtureLoader extends ClassLoader {
            Class<?> loadFixture() { return defineClass("fixture.ArcanaFrame", code, 0, code.length); }
        }
        return MethodHandles.publicLookup().findStatic(new FixtureLoader().loadFixture(), "frame",
                MethodType.methodType(void.class, float.class, long.class));
    }

    private static List<String> runFrame(MethodHandle method, List<Surface> surfaces) throws Throwable {
        initialize(surfaces);
        Fixture.trace = new ArrayList<>();
        method.invokeExact(0.5f, 8L);
        return Fixture.trace;
    }

    private static void initialize(List<Surface> surfaces) {
        Fixture.r9FYRpuI.clear();
        Fixture.auzbg5Wv = 0;
        for (var surface : surfaces) Fixture.r9FYRpuI.put(surface.name, surface);
    }

    private static void measure(MethodHandle baseline, MethodHandle candidate, List<Surface> surfaces) throws Throwable {
        initialize(surfaces);
        Fixture.trace = null;
        var allocations = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        double[] results = new double[2];
        MethodHandle[] methods = {baseline, candidate};
        for (int i = 0; i < methods.length; i++) {
            MethodHandle method = methods[i];
            for (int n = 0; n < 25_000; n++) method.invokeExact(0.5f, 8L);
            long begin = allocations.getCurrentThreadAllocatedBytes();
            for (int n = 0; n < 100_000; n++) method.invokeExact(0.5f, 8L);
            results[i] = (allocations.getCurrentThreadAllocatedBytes() - begin) / 100_000d;
        }
        System.out.printf(Locale.ROOT, "%d surfaces %.1f → %.1f bytes/frame%n",
                surfaces.size(), results[0], results[1]);
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static class Fixture {
        public static long auzbg5Wv;
        public static final Map<String, Surface> r9FYRpuI = new LinkedHashMap<>();
        private static boolean paused;
        private static List<String> trace;

        static void add(String verb, String name) {
            if (trace != null) trace.add(verb + ':' + name);
        }

        public static void drItY4Nq() { add("world", "refresh"); }
        public static void J9T9VWy0(Surface surface, float tick, long time) { add("render", surface.name); }
        public static boolean ta6CcQYI(Surface selected, Surface candidate) {
            return candidate.rAgZ3tbL() && candidate != selected;
        }
    }

    public static final class Hooks {
        public static boolean O90YOuZj() { return false; }
        public static void vFL9RRs2(Surface surface, float tick, long now) { Fixture.add("prepare", surface.name); }
    }

    public static final class Game {
        private static final Game INSTANCE = new Game();
        public Object f_91073_ = this;
        public Object f_91074_ = this;

        public static Game m_91087_() { return INSTANCE; }
        public boolean m_91104_() { return Fixture.paused; }
    }

    public static final class Camera {
        public static final Camera D8TIqE8T = new Camera();
        public void uGdFlTi3(float tick, List<Surface> views) {
            Fixture.add("maintain", views.isEmpty() ? "-" : views.get(0).name);
        }
    }

    public record Surface(String name, boolean active, boolean special, long deadline) {
        public boolean rf3ctVu6(long frame, long now) { return active; }
        public boolean rAgZ3tbL() { Fixture.add("eligible", name); return special; }
        public long cm8dNMUn() { Fixture.add("deadline", name); return deadline; }
        public void MtCXe4rJ(long now) { Fixture.add("timestamp", name); }
    }
}
