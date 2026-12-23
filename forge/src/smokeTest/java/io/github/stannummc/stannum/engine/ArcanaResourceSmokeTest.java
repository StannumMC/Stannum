package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.arcana.ArcanaResourceSnapshot;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarFile;
import java.util.function.ToLongFunction;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.commons.MethodRemapper;
import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

public final class ArcanaResourceSmokeTest {
    public static final class Entry {
        public long LeILys1L, s37dEgNh;
        public int ceyt8Pug;
        public volatile Object Eub6PIUw;
    }
    public static class Storage {
        public Map<Integer, Entry> neO5Q3ng = new LinkedHashMap<>(), XWTXc435 = new LinkedHashMap<>(), pLqPgWAc = new LinkedHashMap<>();
        public Set<Entry> TlZAuoN7 = new HashSet<>();
        public boolean hhvkaagt;
    }
    public static long testTime() { return 10_000_000_000L; }

    public static void main(String[] args) throws Exception {
        var rng = new Random(71);
        record Item(int slot, long age) {}
        ToLongFunction<Object> key = item -> ((Item)item).age;
        for (int n : new int[]{0, 1, 25, 25, 25, 256, 17, 256}) {
            var expect = new ArrayList<>();
            for (int i = 0; i < n; i++) expect.add(new Item(i, rng.nextInt(7)));
            var list = ArcanaResourceSnapshot.acquire();
            list.addAll(expect);
            list.sortKeys(key);
            expect.sort(Comparator.comparingLong(key));
            if (!list.equals(expect)) throw new AssertionError("Stable resource order");
            var nested = ArcanaResourceSnapshot.acquire();
            if (nested == list || !nested.isEmpty()) throw new AssertionError("Reentrant borrow");
            nested.release();
            list.release();
        }
        if (ArcanaResourcePatcher.matches(new BytecodeProbe(n -> null))) throw new AssertionError("Absent mod");
        String sample = System.getenv("STANNUM_ARCANA_SAMPLE");
        if (sample != null) verifyBinary(Path.of(sample));
    }

    private static void verifyBinary(Path sample) throws Exception {
        try (var jar = new JarFile(sample.toFile())) {
            var probe = new BytecodeProbe(name -> {
                var e = jar.getJarEntry(name.replace('.', '/') + ".class");
                if (e == null) return null;
                var node = new ClassNode();
                try (var in = jar.getInputStream(e)) { new ClassReader(in).accept(node, 0); }
                return node;
            });
            if (!ArcanaResourcePatcher.matches(probe)) throw new AssertionError("Arcana 1.4.2 mismatch");
            var target = probe.findClass(ArcanaResourcePatcher.TARGET);
            var original = loadFixture(target);
            if (!ArcanaResourcePatcher.patch(target) || ArcanaResourcePatcher.patch(target))
                throw new AssertionError("Patch application");
            var optimized = loadFixture(target);
            for (int variant = 0; variant < 8; variant++) {
                var a = populate(original, variant);
                var b = populate(optimized, variant);
                for (int i = 0; i < 2; i++) {
                    run(a); run(b);
                    if (!states(a).equals(states(b))) throw new AssertionError("Resource eviction diverged");
                }
            }
            for (var type : List.of(original, optimized)) {
                Storage s = populate(type, 0);
                var m = type.getMethod("elKza5HG");
                for(int i=0;i<1500;i++) m.invoke(s);
                var alloc = (com.sun.management.ThreadMXBean)java.lang.management.ManagementFactory.getThreadMXBean();
                long start = alloc.getCurrentThreadAllocatedBytes(), ns = System.nanoTime();
                for(int i=0;i<5000;i++) m.invoke(s);
                System.out.printf(Locale.ROOT, "%s snapshot %.1f bytes/call, %.0f ns/call%n",
                        type==original?"original":"optimized", (alloc.getCurrentThreadAllocatedBytes()-start)/5000d,
                        (System.nanoTime()-ns)/5000d);
            }
        }
    }

    private static Storage populate(Class<? extends Storage> type, int v) throws Exception {
        var s = type.getConstructor().newInstance();
        var maps = List.of(s.neO5Q3ng, s.XWTXc435, s.pLqPgWAc);
        s.hhvkaagt = (v & 1) != 0;
        for (int i = 0; i < 96; i++) {
            var e = new Entry();
            e.Eub6PIUw = i % 11 == 0 ? null : new Object();
            e.LeILys1L = (v & 2) != 0 ? 3_000_000 : 30;
            e.s37dEgNh = testTime() - ((v & 4) != 0 && i%4==0 ? 5_000_000_000L : i%7);
            e.ceyt8Pug = i % 9 == 0 ? 1 : 0;
            if(i%13==0) s.TlZAuoN7.add(e);
            maps.get(i%3).put(i,e);
        }
        return s;
    }
    private static List<Boolean> states(Storage s) {
        var states = new ArrayList<Boolean>();
        for(var map:List.of(s.neO5Q3ng,s.XWTXc435,s.pLqPgWAc))
            for(var e:map.values()) states.add(e.Eub6PIUw!=null);
        return states;
    }
    private static void run(Storage s) throws Exception { s.getClass().getMethod("elKza5HG").invoke(s); }

    private static Class<? extends Storage> loadFixture(ClassNode source) {
        String name="fixture/ArcanaBudget";
        var remap = new Remapper() {
            @Override public String map(String owner) {
                if(owner.equals(source.name)) return name;
                if(owner.equals("group/taczexpands/dist/tpTPsSSi")) return Type.getInternalName(Entry.class);
                return owner;
            }
        };
        var w=new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        String parent=Type.getInternalName(Storage.class);
        w.visit(V17, ACC_PUBLIC, name, null, parent, null);
        var ctor=w.visitMethod(ACC_PUBLIC,"<init>","()V",null,null);
        ctor.visitCode(); ctor.visitVarInsn(ALOAD,0);
        ctor.visitMethodInsn(INVOKESPECIAL,parent,"<init>","()V",false);
        ctor.visitInsn(RETURN); ctor.visitMaxs(1,1); ctor.visitEnd();
        for(var m:source.methods) if(m.name.equals("elKza5HG") || m.name.equals("C8BXcbug")) {
            var out = w.visitMethod((m.access & ACC_STATIC) | ACC_PUBLIC,m.name,remap.mapMethodDesc(m.desc),null,null);
            m.accept(new MethodRemapper(out,remap) {
                @Override public void visitMethodInsn(int op,String owner,String method,String desc,boolean itf) {
                    if (owner.equals("java/lang/System") && method.equals("nanoTime"))
                        super.visitMethodInsn(op,Type.getInternalName(ArcanaResourceSmokeTest.class),"testTime",desc,false);
                    else super.visitMethodInsn(op,owner,method,desc,itf);
                }
            });
        }
        w.visitEnd();
        byte[] bytes=w.toByteArray();
        return new ClassLoader(ArcanaResourceSmokeTest.class.getClassLoader()) {
            Class<?> define() { return defineClass(null,bytes,0,bytes.length); }
        }.define().asSubclass(Storage.class);
    }
}
