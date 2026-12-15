package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.arcana.ArcanaAttachmentLookup;
import io.github.stannummc.stannum.compat.tacz.TacZResourceIdCache;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.ConstantDynamic;
import org.objectweb.asm.commons.MethodRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.management.ManagementFactory;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.jar.JarFile;

import static org.objectweb.asm.Opcodes.*;

public final class TaCZAddonHotpathsSmokeTest {
    private static final String GUN_MIXIN = "io.github.stannummc.stannum.mixin.taczexpands.ArcanaGunIdCacheMixin";
    private static final String ATTACHMENT_MIXIN = "io.github.stannummc.stannum.mixin.taczexpands.ArcanaAttachmentLookupMixin";
    private static final String SKILL_MIXIN = "io.github.stannummc.stannum.mixin.taczexpands.ArcanaGunSkillLookupMixin";
    private static final String FIXTURE = "fixture/TaCZAddonHotpaths";
    private static final String TEST = TaCZAddonHotpathsSmokeTest.class.getName().replace('.', '/');
    private static final List<Integer> CHECKED_SLOTS = new ArrayList<>();
    private static volatile List<?> resultSink;

    public static void main(String[] args) throws Throwable {
        ResourceLocation fallback = new ResourceLocation("tacz", "fallback");
        for (String raw : new String[]{"arcana:example", "example", "Invalid:ID", null, new String("arcana:example")}) {
            ResourceLocation original = raw == null ? null : ResourceLocation.m_135820_(raw);
            check(TacZResourceIdCache.parse(raw, fallback).equals(original == null ? fallback : original), "ID parity");
        }
        check(new ArrayList<>(ArcanaAttachmentLookup.distinctEntries(List.of(
                Arrays.asList("scope", null, "grip"), List.of("scope", "laser"))))
                .equals(Arrays.asList("scope", null, "grip", "laser")), "Attachment order or null handling");
        var absent = StannumMixinEngine.evaluate(new BytecodeProbe(name -> null), new Properties());
        check(!active(absent, GUN_MIXIN) && !active(absent, ATTACHMENT_MIXIN)
                && !active(absent, RulebreakerInventoryPatcher.MIXIN), "Optional modules must stay absent");
        String arcana = System.getenv("STANNUM_ARCANA_SAMPLE");
        if (arcana != null) {
            try (var jar = new JarFile(arcana)) {
                verifyArcana(jar);
            }
        }
        String rulebreaker = System.getenv("STANNUM_RULEBREAKER_SAMPLE");
        if (rulebreaker != null) {
            try (var jar = new JarFile(rulebreaker)) {
                verifyRulebreaker(jar, 0);
                verifyRulebreaker(jar, ClassReader.EXPAND_FRAMES);
            }
        }
    }

    private static void verifyArcana(JarFile jar) throws Throwable {
        var probe = new BytecodeProbe(name -> read(jar, name, 0));
        var enabled = StannumMixinEngine.evaluate(probe, new Properties(), true);
        check(active(enabled, GUN_MIXIN) && active(enabled, ATTACHMENT_MIXIN)
                && active(enabled, SKILL_MIXIN), "Arcana binary detection: " + enabled.activeMixins());
        check(StannumMixinEngine.evaluate(probe, new Properties()).containsMixin("ArcanaCameraSelectionMixin")
                && !enabled.containsMixin("ArcanaCameraSelectionMixin"), "Arcana camera side selection");
        var disabled = new Properties();
        disabled.setProperty("stannum.taczIdCache", "false");
        disabled.setProperty("stannum.arcanaAttachmentLookup", "false");
        enabled = StannumMixinEngine.evaluate(probe, disabled);
        check(!active(enabled, GUN_MIXIN) && !active(enabled, ATTACHMENT_MIXIN)
                && !active(enabled, SKILL_MIXIN), "Arcana switches");

        var engine = new StannumMixinEngine();
        var gun = probe.findClass(ArcanaGunLookupPatcher.GUN_DATA);
        MethodNode gunMethod = method(gun, "NiuTclRy");
        MethodNode displayMethod = method(gun, "YpvZ7ciY");
        gunMethod.name = "fixtureGunId"; // The obfuscated name is not part of the call-site match.
        var types = Map.of("net/minecraft/world/item/ItemStack", TEST + "$NbtStack",
                "net/minecraft/nbt/CompoundTag", TEST + "$Nbt",
                "com/tacz/guns/api/DefaultAssets", TEST + "$Assets");
        Class<?> originalIds = define(gun, types, gunMethod, displayMethod);
        engine.postApply(ArcanaGunLookupPatcher.GUN_DATA, gun, GUN_MIXIN, null);
        check(hasCall(gunMethod, "io/github/stannummc/stannum/compat/tacz/TacZResourceIdCache", "parse")
                && hasCall(displayMethod, "io/github/stannummc/stannum/compat/tacz/TacZResourceIdCache", "parse")
                && ArcanaGunLookupPatcher.patchGunIds(gun) == 0, "Arcana IDs were not woven exactly once");
        Class<?> optimizedIds = define(gun, types, gunMethod, displayMethod);
        verifyIds(originalIds, optimizedIds, gunMethod.name, Assets.EMPTY_GUN_ID);
        verifyIds(originalIds, optimizedIds, displayMethod.name, Assets.DEFAULT_GUN_DISPLAY_ID);
        verifyLists(probe.findClass(ArcanaGunLookupPatcher.ATTACHMENTS), "gRaLqvtx", "IY18wyul", ATTACHMENT_MIXIN);
        verifyLists(probe.findClass(ArcanaGunLookupPatcher.GUN_SKILLS), "wiWxzp4i", "sUcf4mod", SKILL_MIXIN);
    }

    private static void verifyIds(Class<?> original, Class<?> optimized, String name, ResourceLocation fallback)
            throws Exception {
        var upstream = original.getDeclaredMethod(name, NbtStack.class);
        var patched = optimized.getDeclaredMethod(name, NbtStack.class);
        upstream.setAccessible(true);
        patched.setAccessible(true);
        Object before = original.getConstructor().newInstance();
        Object after = optimized.getConstructor().newInstance();
        var input = new NbtStack();
        for (String raw : new String[]{null, "arcana:first", "arcana:first", "INVALID", "arcana:second"}) {
            input.tag.id = raw;
            Object expected = upstream.invoke(before, input);
            check(expected.equals(patched.invoke(after, input)) && input.tagReads == 2, "Arcana item tag changed");
            if (raw == null || raw.equals("INVALID")) check(expected.equals(fallback), "Arcana fallback changed");
            input.tagReads = 0;
        }
    }

    private static void verifyLists(ClassNode owner, String methodName, String field, String mixin) throws Throwable {
        MethodNode lookup = method(owner, methodName);
        Class<?> before = define(owner, Map.of(), lookup);
        var reloadable = new LinkedHashMap<String, Map<ResourceLocation, List<String>>>();
        new StannumMixinEngine().postApply(owner.name.replace('/', '.'), owner, mixin, null);
        check(hasCall(lookup, "io/github/stannummc/stannum/compat/arcana/ArcanaAttachmentLookup", "distinctEntries")
                && !ArcanaGunLookupPatcher.patchAttachments(owner), "Arcana list lookup was not woven exactly once");
        Class<?> after = define(owner, Map.of(), lookup);
        MethodHandle original = lookup(before, reloadable, methodName, field);
        MethodHandle optimized = lookup(after, reloadable, methodName, field);
        var id = new ResourceLocation("arcana", "fixture");
        assertLists(original, optimized, id, List.of());
        reloadable.put("first", Map.of(id, List.of("scope")));
        assertLists(original, optimized, id, List.of("scope"));
        reloadable.put("second", Map.of(id, Arrays.asList("grip", "scope", null)));
        reloadable.put("third", Map.of(id, List.of("stock", "grip")));
        assertLists(original, optimized, id, Arrays.asList("scope", "grip", null, "stock"));
        assertLists(original, optimized, new ResourceLocation("arcana", "missing"), List.of());
        long beforeBytes = allocatedBytes(original, id);
        long afterBytes = allocatedBytes(optimized, id);
        System.out.printf(Locale.ROOT, "Arcana %s fixture %.1f -> %.1f bytes/call%n",
                methodName, beforeBytes / 25_000d, afterBytes / 25_000d);
        reloadable.clear();
        reloadable.put("reloaded", Map.of(id, List.of("laser")));
        assertLists(original, optimized, id, List.of("laser"));
    }

    private static void verifyRulebreaker(JarFile jar, int readerFlags) throws Exception {
        var probe = new BytecodeProbe(name -> read(jar, name, readerFlags));
        var enabled = StannumMixinEngine.evaluate(probe, new Properties(), true);
        check(active(enabled, RulebreakerInventoryPatcher.MIXIN) && enabled.containsMixin("RulebreakerFieldCensusMixin"),
                "Rulebreaker binary detection: " + enabled.activeMixins());
        check(StannumMixinEngine.evaluate(probe, new Properties()).containsMixin("RulebreakerHexagramMixin")
                && !enabled.containsMixin("RulebreakerHexagramMixin"), "Rulebreaker Hexagram side selection");
        check(RulebreakerEntityLookupPatcher.matchesMirror(probe) && RulebreakerEntityLookupPatcher.matchesBoss(probe),
                "Expected both entity ID lookup shapes in the original Rulebreaker JAR");
        var stars = probe.findClass("com.yongye.tacztest.util.StarsClientMirror");
        var bosses = probe.findClass("com.yongye.tacztest.util.BossWatch");
        check(RulebreakerEntityLookupPatcher.patch(stars) && !RulebreakerEntityLookupPatcher.patch(stars)
                && RulebreakerEntityLookupPatcher.patch(bosses) && !RulebreakerEntityLookupPatcher.patch(bosses),
                "Rulebreaker entity lookup must be woven exactly once");
        var properties = new Properties();
        properties.setProperty("stannum.rulebreakerInventory", "false");
        check(!active(StannumMixinEngine.evaluate(probe, properties), RulebreakerInventoryPatcher.MIXIN),
                "Rulebreaker switch");
        ClassNode owner = probe.findClass(RulebreakerInventoryPatcher.TARGET);
        var method = method(owner, "hasImmortalItem");
        var fixturePredicate = method(owner, "isImmortalStack");
        fixturePredicate.instructions.clear();
        fixturePredicate.instructions.add(new VarInsnNode(ALOAD, 0));
        fixturePredicate.instructions.add(new MethodInsnNode(INVOKESTATIC, TEST, "checked",
                "(L" + TEST + "$Stack;)Z", false));
        fixturePredicate.instructions.add(new InsnNode(IRETURN));
        fixturePredicate.localVariables = null;
        fixturePredicate.maxStack = 1;
        fixturePredicate.maxLocals = 1;
        var types = Map.of("net/minecraft/world/entity/player/Player", TEST + "$Player",
                "net/minecraft/world/entity/player/Inventory", TEST + "$Inventory",
                "net/minecraft/world/item/ItemStack", TEST + "$Stack");
        Class<?> original = define(owner, types, method, fixturePredicate);
        check(!RulebreakerInventoryPatcher.patch(owner), "Unmerged Rulebreaker helper must not be called");
        MethodNode slotHelper = mergeSlotHelper(owner, readerFlags);
        new StannumMixinEngine().postApply(RulebreakerInventoryPatcher.TARGET, owner,
                RulebreakerInventoryPatcher.MIXIN, null);
        long installed = Arrays.stream(method.instructions.toArray())
                .filter(n -> n instanceof MethodInsnNode call && call.name.equals(slotHelper.name)).count();
        check(installed == 2 && !RulebreakerInventoryPatcher.patch(owner), "Rulebreaker loops were not woven as a pair");
        Class<?> optimized = define(owner, types, method, fixturePredicate, slotHelper);
        var runOriginal = original.getMethod("hasImmortalItem", Player.class);
        var runOptimized = optimized.getMethod("hasImmortalItem", Player.class);
        var player = new Player();
        for (int winner : new int[]{-1, 0, 1, 2, 5, 6, 41}) {
            player.fill(winner);
            CHECKED_SLOTS.clear();
            Object expected = runOriginal.invoke(null, player);
            var order = List.copyOf(CHECKED_SLOTS);
            CHECKED_SLOTS.clear();
            check(expected.equals(runOptimized.invoke(null, player)) && order.equals(CHECKED_SLOTS),
                    "Rulebreaker inventory order or early result for slot " + winner);
        }
        player.armor = () -> List.of(new Stack(70, true)).iterator();
        CHECKED_SLOTS.clear();
        check(Boolean.TRUE.equals(runOptimized.invoke(null, player)) && CHECKED_SLOTS.equals(List.of(0, 1, 70)),
                "A custom armor iterable must keep its iterator");
        player.inventory = null;
        check(Boolean.FALSE.equals(runOptimized.invoke(null, player)), "A missing inventory must return false");
    }

    private static MethodNode mergeSlotHelper(ClassNode owner, int readerFlags) throws Exception {
        String mixin = RulebreakerInventoryPatcher.MIXIN.replace('.', '/');
        var mixinClass = new ClassNode();
        try (var stream = TaCZAddonHotpathsSmokeTest.class.getResourceAsStream("/" + mixin + ".class")) {
            new ClassReader(stream).accept(mixinClass, readerFlags);
        }
        var source = method(mixinClass, "stannum$containsImmortalItem");
        var merged = new MethodNode(source.access, source.name, source.desc, null, null);
        source.accept(new MethodRemapper(merged, remapper(Map.of(mixin, owner.name))));
        var provenance = new AnnotationNode("Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;");
        provenance.values = List.of("mixin", RulebreakerInventoryPatcher.MIXIN);
        merged.visibleAnnotations = List.of(provenance);
        owner.methods.add(merged);
        return merged;
    }

    private static Class<?> define(ClassNode owner, Map<String, String> types, MethodNode... methods) {
        var mapping = new HashMap<>(types);
        mapping.put(owner.name, FIXTURE);
        var remapper = remapper(mapping);
        var writer = new ClassWriter(0);
        writer.visit(V17, ACC_PUBLIC | ACC_SUPER, FIXTURE, null, "java/lang/Object", null);
        owner.fields.stream().filter(field -> "Ljava/util/HashMap;".equals(field.desc)
                        && (field.access & ACC_STATIC) != 0).forEach(field ->
                        writer.visitField(ACC_PUBLIC | ACC_STATIC, field.name, field.desc, null, null).visitEnd());
        var constructor = writer.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(ALOAD, 0);
        constructor.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(RETURN);
        constructor.visitMaxs(1, 1);
        constructor.visitEnd();
        for (var method : methods) {
            var target = writer.visitMethod(method.access, method.name, remapper.mapMethodDesc(method.desc), null, null);
            method.accept(new MethodRemapper(target, remapper) {
                @Override
                public void visitLdcInsn(Object constant) {
                    // The extracted NBT reader has no upstream string bootstrap in this fixture.
                    super.visitLdcInsn(constant instanceof ConstantDynamic ? "fixture_id" : constant);
                }
            });
        }
        byte[] bytes = writer.toByteArray();
        return new ClassLoader(TaCZAddonHotpathsSmokeTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(FIXTURE.replace('/', '.'), bytes, 0, bytes.length);
            }
        }.define();
    }

    private static Remapper remapper(Map<String, String> types) {
        return new Remapper() {
            @Override
            public String map(String internalName) {
                return types.getOrDefault(internalName, internalName);
            }
        };
    }

    private static MethodHandle lookup(Class<?> type, Map<?, ?> data, String method, String field)
            throws ReflectiveOperationException {
        type.getField(field).set(null, data);
        return MethodHandles.lookup().unreflect(type.getMethod(method, ResourceLocation.class))
                .bindTo(type.getConstructor().newInstance());
    }

    private static void assertLists(MethodHandle original, MethodHandle optimized, ResourceLocation id,
                                    List<?> expected) throws Throwable {
        List<?> before = (List<?>) original.invokeExact(id);
        List<?> after = (List<?>) optimized.invokeExact(id);
        check(before.equals(expected) && before.equals(after) && before.getClass() == after.getClass(),
                "Arcana attachment order, contents, or list implementation changed");
    }

    private static long allocatedBytes(MethodHandle method, ResourceLocation id) throws Throwable {
        for (int i = 0; i < 12_000; i++) resultSink = (List<?>) method.invokeExact(id);
        var allocations = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long start = allocations.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < 25_000; i++) resultSink = (List<?>) method.invokeExact(id);
        return allocations.getCurrentThreadAllocatedBytes() - start;
    }

    private static boolean hasCall(MethodNode method, String owner, String name) {
        return Arrays.stream(method.instructions.toArray())
                .anyMatch(n -> n instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name));
    }

    private static boolean active(StannumMixinEngine.Evaluation modules, String mixin) {
        return modules.containsMixin(mixin.substring(mixin.lastIndexOf('.') + 1));
    }

    private static ClassNode read(JarFile jar, String name, int flags) throws Exception {
        var entry = jar.getJarEntry(name.replace('.', '/') + ".class");
        if (entry == null) return null;
        var owner = new ClassNode();
        try (var stream = jar.getInputStream(entry)) {
            new ClassReader(stream).accept(owner, flags);
        }
        return owner;
    }

    private static MethodNode method(ClassNode owner, String name) {
        return owner.methods.stream().filter(method -> name.equals(method.name)).findFirst().orElseThrow();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public record Stack(int slot, boolean immortal) {}

    public static final class Assets {
        public static final ResourceLocation EMPTY_GUN_ID = new ResourceLocation("tacz", "empty_gun");
        public static final ResourceLocation DEFAULT_GUN_DISPLAY_ID = new ResourceLocation("tacz", "display");
    }

    public static final class NbtStack {
        final Nbt tag = new Nbt();
        int tagReads;

        public Nbt m_41784_() {
            tagReads++;
            return tag;
        }
    }

    public static final class Nbt {
        String id;

        public boolean m_128425_(String name, int type) { return type == 8 && id != null; }
        public String m_128461_(String name) { return id; }
    }

    public static boolean checked(Stack stack) {
        CHECKED_SLOTS.add(stack.slot);
        return stack.immortal;
    }

    public static final class Inventory {
        public final NonNullList<Stack> f_35974_ = NonNullList.m_122780_(36, new Stack(-1, false));
    }

    public static final class Player {
        Inventory inventory = new Inventory();
        Stack main;
        Stack off;
        Iterable<Stack> armor;

        public Inventory m_150109_() { return inventory; }
        public Stack m_21205_() { return main; }
        public Stack m_21206_() { return off; }
        public Iterable<Stack> m_6168_() { return armor; }

        private void fill(int winner) {
            main = new Stack(0, winner == 0);
            off = new Stack(1, winner == 1);
            var armorSlots = NonNullList.m_122780_(4, new Stack(-1, false));
            for (int i = 0; i < armorSlots.size(); i++) armorSlots.set(i, new Stack(i + 2, winner == i + 2));
            armor = armorSlots;
            for (int i = 0; i < inventory.f_35974_.size(); i++) {
                inventory.f_35974_.set(i, new Stack(i + 6, winner == i + 6));
            }
        }
    }
}
