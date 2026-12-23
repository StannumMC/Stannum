package io.github.stannummc.stannum.engine.terrain;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import io.github.stannummc.stannum.compat.iris.IrisQuadCenterScratch;
import io.github.stannummc.stannum.compat.iris.IrisQuadSortingAccess;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import me.jellysquid.mods.sodium.client.util.sorting.VertexSorters;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class IrisQuadSortingSmokeTest {
    private static final String BUILDER = BufferBuilder.class.getName();
    private static final String MIXIN = "io.github.stannummc.stannum.mixin.oculus.IrisQuadSortingBufferMixin";
    private static final VertexFormat FORMAT = DefaultVertexFormat.f_85812_;
    private static final int STRIDE = FORMAT.m_86020_();

    public static void main(String[] args) throws Exception {
        check(IrisQuadSortingPatcher.matches(BytecodeProbe.fromClassLoader(IrisQuadSortingSmokeTest.class.getClassLoader())),
                "Stock Mekalus and Forge must match");
        check(!IrisQuadSortingPatcher.matches(new BytecodeProbe(name -> null)), "Absent jars must skip");
        ClassNode builder = node(bytes(BUILDER));
        check(!IrisQuadSortingPatcher.patch(builder), "Builder must have the installed bridge");
        ClassNode changed = node(bytes(BUILDER));
        installBridge(changed);
        changed.methods.stream().filter(m -> m.name.equals("m_166770_")).findFirst().orElseThrow()
                .instructions.insert(new InsnNode(Opcodes.NOP));
        check(!IrisQuadSortingPatcher.patch(changed), "Changed snapshot path must keep the original builder");
        installBridge(builder);
        check(IrisQuadSortingPatcher.patch(builder) && !IrisQuadSortingPatcher.patch(builder), "Apply once");
        byte[] patched = write(builder);
        Class<?> optimized = new FixtureLoader(patched).loadClass(BUILDER);
        try (var original = new Fixture(BufferBuilder.class); var actual = new Fixture(optimized)) {
            runBatches(original, actual);
            runSnapshots(actual);
            runCustomSorter(actual);
        }
        String wovenClass = System.getenv("STANNUM_WOVEN_BUFFER");
        if (wovenClass != null && !wovenClass.isBlank()) {
            byte[] originalWoven = Files.readAllBytes(Path.of(wovenClass));
            ClassNode woven = node(originalWoven);
            installBridge(woven);
            check(IrisQuadSortingPatcher.patch(woven), "Actual Embeddium-woven builder must match");
            Class<?> wovenUpstream = new FixtureLoader(originalWoven).loadClass(BUILDER);
            Class<?> wovenOptimized = new FixtureLoader(write(woven)).loadClass(BUILDER);
            try (var original = new Fixture(wovenUpstream); var actual = new Fixture(wovenOptimized)) {
                // The exported builders run with an already selected format in this fixture.
                // Their format-change hooks expect a separate transformed VertexFormat class.
                wovenUpstream.getField("f_85658_").set(original.buffer, FORMAT);
                wovenOptimized.getField("f_85658_").set(actual.buffer, FORMAT);
                runBatches(original, actual);
                runSnapshots(actual);
                runCustomSorter(actual);
            }
            System.out.println("PASS actual Embeddium-woven vertex, index and sort-state output");
        }
        System.out.println("PASS Iris buffer sorting, retained buffers, saved states and custom sorter fallback");
    }

    private static void runBatches(Fixture original, Fixture actual) throws Exception {
        for (VertexSorting sorting : List.of(VertexSorting.f_276450_, VertexSorting.f_276633_,
                VertexSorters.sortByDistance(new Vector3f(3.5f, -1.0f, 9.0f)))) {
            List<Object> expected = new ArrayList<>(), actualDraws = new ArrayList<>();
            for (int size : new int[]{0, 1, 16, 128, 17, 1024, 16, 2048, 16}) {
                original.prepare(size, 23);
                actual.prepare(size, 23);
                original.sort(sorting);
                actual.access().stannum$prepareSegmentSort(sorting);
                expected.add(original.end());
                actualDraws.add(actual.end());
            }
            for (int i = 0; i < expected.size(); i++) {
                Object a = expected.get(i), b = actualDraws.get(i);
                check(invoke(a, "m_231198_").toString().equals(invoke(b, "m_231198_").toString()), "Draw state");
                check(invoke(a, "m_231196_").equals(invoke(b, "m_231196_")), "Vertex bytes");
                check(invoke(a, "m_231197_").equals(invoke(b, "m_231197_")), "Index bytes");
                invoke(a, "m_231200_");
                invoke(b, "m_231200_");
            }
        }
    }

    private static void runSnapshots(Fixture actual) throws Exception {
        VertexSorting sorting = VertexSorting.f_276450_;
        check(IrisQuadCenterScratch.builtIn(sorting), "Vanilla sorter must be recognized");
        actual.prepare(65, 117);
        actual.access().stannum$prepareSegmentSort(sorting);
        Vector3f[] borrowed = actual.centers();
        Object saved = invoke(actual.buffer, "m_166770_");
        Vector3f[] snapshot = (Vector3f[]) field(saved.getClass(), "f_166819_").get(saved);
        Vector3f[] values = copy(snapshot);
        check(snapshot != borrowed && snapshot[3] != borrowed[3], "Detach saved state from scratch");
        invoke(actual.end(), "m_231200_");
        actual.prepare(65, 47);
        actual.access().stannum$prepareSegmentSort(sorting);
        check(actual.centers() == borrowed, "Same-size batch reuses center array");
        check(Arrays.equals(values, snapshot), "A later draw must leave saved centers intact");
        invoke(actual.end(), "m_231200_");
        actual.prepare(0, 0);
        actual.buffer.getClass().getMethod("m_166775_", saved.getClass()).invoke(actual.buffer, saved);
        check(actual.centers() == snapshot, "Restoring a state keeps its own array");
        invoke(actual.end(), "m_231200_");
    }

    private static void runCustomSorter(Fixture actual) throws Exception {
        VertexSorting sorting = VertexSorting.f_276633_;
        Vector3f[][] retained = new Vector3f[1][];
        VertexSorting custom = centers -> {
            retained[0] = centers;
            return sorting.m_277065_(centers);
        };
        check(!IrisQuadCenterScratch.builtIn(custom), "Unknown sorting callback");
        actual.prepare(65, 31);
        actual.access().stannum$prepareSegmentSort(sorting);
        Vector3f[] borrowed = actual.centers();
        actual.sort(custom);
        invoke(actual.end(), "m_231200_");
        check(retained[0] != borrowed && retained[0][8] != borrowed[8], "Custom sorter must get detached values");
        Vector3f[] values = copy(retained[0]);
        actual.prepare(65, 71);
        actual.access().stannum$prepareSegmentSort(sorting);
        invoke(actual.end(), "m_231200_");
        check(Arrays.equals(values, retained[0]), "Retained custom input must stay intact");
    }

    private static Vector3f[] copy(Vector3f[] source) {
        return Arrays.stream(source).map(Vector3f::new).toArray(Vector3f[]::new);
    }

    private static void installBridge(ClassNode target) throws IOException {
        ClassNode bridge = new ClassNode();
        new ClassReader(bytes(MIXIN)).accept(new ClassRemapper(bridge, new Remapper() {
            @Override public String map(String name) {
                return name.equals(MIXIN.replace('.', '/')) ? target.name : name;
            }
        }), 0);
        target.interfaces.add(Type.getInternalName(IrisQuadSortingAccess.class));
        bridge.fields.stream().filter(f -> f.name.startsWith("stannum$")).forEach(target.fields::add);
        bridge.methods.stream().filter(m -> m.name.startsWith("stannum$")).forEach(target.methods::add);
    }

    private static byte[] bytes(String name) throws IOException {
        String path = name.replace('.', '/') + ".class";
        try (var in = IrisQuadSortingSmokeTest.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) throw new IOException("Missing " + path);
            return in.readAllBytes();
        }
    }

    private static ClassNode node(byte[] bytes) {
        var n = new ClassNode();
        new ClassReader(bytes).accept(n, 0);
        return n;
    }

    private static byte[] write(ClassNode node) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return writer.toByteArray();
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        Field f = owner.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Object invoke(Object target, String name) throws Exception {
        return target.getClass().getMethod(name).invoke(target);
    }

    private static void check(boolean passed, String message) {
        if (!passed) throw new AssertionError(message);
    }

    private static final class FixtureLoader extends ClassLoader {
        private final byte[] builder;

        FixtureLoader(byte[] builder) {
            super(IrisQuadSortingSmokeTest.class.getClassLoader());
            this.builder = builder;
        }

        @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(BUILDER) && !name.startsWith(BUILDER + "$")) return super.loadClass(name, resolve);
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                try {
                    byte[] code = name.equals(BUILDER) ? builder : bytes(name);
                    loaded = defineClass(name, code, 0, code.length);
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            }
            if (resolve) resolveClass(loaded);
            return loaded;
        }
    }

    static final class Fixture implements AutoCloseable {
        final Object buffer;
        final Field bytes, vertices, start, offset, positions;
        final Method begin, sort, end;

        Fixture(Class<?> type) throws Exception {
            buffer = type.getConstructor(int.class).newInstance(1 << 20);
            bytes = field(type, "f_85648_");
            vertices = field(type, "f_85654_");
            start = field(type, "f_231157_");
            offset = field(type, "f_85652_");
            positions = field(type, "f_166766_");
            begin = type.getMethod("m_166779_", VertexFormat.Mode.class, VertexFormat.class);
            sort = type.getMethod("m_277127_", VertexSorting.class);
            end = type.getMethod("m_231175_");
        }

        void prepare(int quads, int seed) throws Exception {
            begin.invoke(buffer, VertexFormat.Mode.QUADS, FORMAT);
            int first = start.getInt(buffer);
            int count = quads * 4;
            ByteBuffer data = (ByteBuffer) bytes.get(buffer);
            for (int index = 0; index < count; index++) {
                int at = first + index * STRIDE;
                float x = switch (index % 17) {
                    case 0 -> Float.NaN;
                    case 1 -> Float.NEGATIVE_INFINITY;
                    case 2 -> Float.POSITIVE_INFINITY;
                    case 3 -> -0.0f;
                    default -> ((seed * 73 + index) % 159) - 80;
                };
                data.putFloat(at, x);
                data.putFloat(at + 4, (index & 1) == 0 ? -0.0f : 0.0f);
                data.putFloat(at + 8, (index / 4 + seed) % 5);
                for (int j = 12; j < STRIDE; j++) data.put(at + j, (byte) (seed + index + j));
            }
            vertices.setInt(buffer, count);
            offset.setInt(buffer, first + count * STRIDE);
        }

        IrisQuadSortingAccess access() { return (IrisQuadSortingAccess) buffer; }
        Vector3f[] centers() throws Exception { return (Vector3f[]) positions.get(buffer); }
        void sort(VertexSorting sorting) throws Exception { sort.invoke(buffer, sorting); }
        Object end() throws Exception { return end.invoke(buffer); }
        @Override public void close() throws Exception { MemoryUtil.memFree((ByteBuffer) bytes.get(buffer)); }
    }
}
