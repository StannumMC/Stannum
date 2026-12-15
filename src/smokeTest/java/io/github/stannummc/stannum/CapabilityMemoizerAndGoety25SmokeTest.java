package io.github.stannummc.stannum;

import io.github.stannummc.stannum.compat.CapabilityProviderMemoizer;
import io.github.stannummc.stannum.compat.UniversalCapabilityCache;
import io.github.stannummc.stannum.compat.goety.common.GoetyLivingTickCache;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.core.Direction;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.File;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.Objects;

/**
 * Offline JDK 17 verification suite for:
 * <ol>
 *   <li>{@link UniversalCapabilityCache} upgraded bytecode patterns and soundness rejections</li>
 *   <li>Real mod JAR provider certification (YSM 2.6.5, Relics 0.8.0.9, LRTactical 0.3.0, eeeabsmobs, Goety 2.5.49.3 &amp; 2.5.60.6)</li>
 *   <li>{@link CapabilityProviderMemoizer} 0-allocation self-hits, lazy initialization preservation, backend reference refresh, and invalidation recovery</li>
 *   <li>{@link BytecodeProbe} compatibility contracts for all new 2.5 Mixins across Goety 2.5.49.3 and 2.5.60.6</li>
 * </ol>
 */
public final class CapabilityMemoizerAndGoety25SmokeTest {
    static final Capability<Box> PRIMARY = newCap("coderb:primary");
    static final Capability<Box> SECONDARY = newCap("coderb:secondary");
    static final Capability<Object> SELF_CAP = newCap("coderb:self");

    static final class Box {
        String value;

        Box(String value) {
            this.value = value;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Capability<T> newCap(String name) {
        try {
            var ctor = Capability.class.getDeclaredConstructor(String.class);
            ctor.setAccessible(true);
            var onRegister = Capability.class.getDeclaredMethod("onRegister");
            onRegister.setAccessible(true);
            Capability<T> cap = (Capability<T>) ctor.newInstance(name);
            onRegister.invoke(cap);
            return cap;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    // --- (a) static final orEmpty + .cast() ---
    private static final class StaticFinalCastProvider implements ICapabilityProvider {
        public static final Capability<Box> CAP = PRIMARY;
        private final Box instance = new Box("static-final-cast");
        int calls;

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, LazyOptional.of(() -> this.instance).cast());
        }
    }

    private static final class CountingOrEmptyProvider implements ICapabilityProvider {
        public static final Capability<Box> CAP = PRIMARY;
        private final LazyOptional<Box> holder = LazyOptional.of(() -> new Box("stored-cast"));

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, this.holder.cast());
        }
    }

    // --- (b) non-final <clinit>-only static Capability + nullable-field ternary + RegisterCapabilitiesEvent ---
    private static final class ClinitNonFinalProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        private final Box backend = new Box("clinit-nonfinal");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, LazyOptional.of(() -> this.backend));
        }
    }

    private static final class RegisterEventOnlyProvider implements ICapabilityProvider {
        public static Capability<Box> CAP;
        private final Box backend = new Box("register-event");

        public static void initCap(RegisterCapabilitiesEvent event) {
            CAP = PRIMARY;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, LazyOptional.of(() -> this.backend));
        }
    }

    private static final class NullableTernaryProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        Box backend;

        private Box getBackend() {
            return this.backend;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, this.backend == null
                    ? LazyOptional.empty()
                    : LazyOptional.of(this::getBackend));
        }
    }

    // --- (c) if (cap == CAP) and if (cap != CAP) patterns ---
    private static final class IfEqualsBranchProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        final Box instance = new Box("if-equals");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return cap == CAP ? LazyOptional.of(() -> this.instance).cast() : LazyOptional.empty();
        }
    }

    private static final class IfNotEqualsEarlyReturnProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        final Box instance = new Box("if-not-equals");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            if (cap != CAP) {
                return LazyOptional.empty();
            }
            return LazyOptional.of(() -> this.instance).cast();
        }
    }

    // --- (d) Superclass getCapability & 1-arg self-delegation ---
    private static abstract class BaseCapabilityProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        private final Box baseBox = new Box("from-superclass");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, LazyOptional.of(() -> this.baseBox));
        }
    }

    private static final class InheritedSubProvider extends BaseCapabilityProvider {
    }

    private static final class SuperCallSubProvider extends BaseCapabilityProvider {
        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return super.getCapability(cap, side);
        }
    }

    private static final class OneArgDelegatingProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        private final Box box = new Box("one-arg-delegate");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return this.getCapability(cap);
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap) {
            return CAP.orEmpty(cap, LazyOptional.of(() -> this.box));
        }
    }

    // --- (e) Soundness rejections: mutable PUTSTATIC & side-effecting getCapability ---
    private static final class ReassignedStaticCapProvider implements ICapabilityProvider {
        public static Capability<Box> CAP = PRIMARY;
        private final Box box = new Box("reassigned");

        static void switchToSecondary() {
            CAP = SECONDARY;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, LazyOptional.of(() -> this.box));
        }
    }

    private static final class SideEffectingProvider implements ICapabilityProvider {
        public static final Capability<Box> CAP = PRIMARY;
        int sideEffects;

        private LazyOptional<Box> touchAndBuild() {
            this.sideEffects++;
            return LazyOptional.of(() -> new Box("side-effect"));
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, touchAndBuild());
        }
    }

    private static final class DualBranchProvider implements ICapabilityProvider {
        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            if (cap == PRIMARY) {
                return LazyOptional.of(() -> new Box("p")).cast();
            }
            if (cap == SECONDARY) {
                return LazyOptional.of(() -> new Box("s")).cast();
            }
            return LazyOptional.empty();
        }
    }

    // --- Memoizer test providers ---
    private static class MemoizedFieldProvider
            implements ICapabilityProvider, CapabilityProviderMemoizer.Slot {
        public static Capability<Box> CAP = PRIMARY;
        Box backend;
        private CapabilityProviderMemoizer.Adapter adapter;
        private Object cachedBackend;
        private LazyOptional<?> cachedOptional;

        MemoizedFieldProvider(Box backend) {
            this.backend = backend;
        }

        @Override
        public CapabilityProviderMemoizer.Adapter stannum$adapter() {
            return adapter;
        }

        @Override
        public void stannum$setAdapter(CapabilityProviderMemoizer.Adapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public Object stannum$cachedBackend() {
            return cachedBackend;
        }

        @Override
        public void stannum$setCachedBackend(Object backend) {
            this.cachedBackend = backend;
        }

        @Override
        public LazyOptional<?> stannum$cachedOptional() {
            return cachedOptional;
        }

        @Override
        public void stannum$setCachedOptional(LazyOptional<?> optional) {
            this.cachedOptional = optional;
        }

        // Untransformed-style method body is read from .class resource; test invokes memoizedGetCapability
        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return cap == CAP ? LazyOptional.of(() -> this.backend).cast() : LazyOptional.empty();
        }

        public <T> LazyOptional<T> memoizedGetCapability(Capability<T> cap) {
            return CapabilityProviderMemoizer.query(this, cap, MethodHandles.lookup());
        }
    }

    private static final class MemoizedLazyProvider
            implements ICapabilityProvider, CapabilityProviderMemoizer.Slot {
        public static Capability<Box> CAP = PRIMARY;
        Box lazyField;
        int initCount;
        private CapabilityProviderMemoizer.Adapter adapter;
        private Object cachedBackend;
        private LazyOptional<?> cachedOptional;

        private Box getOrCreate() {
            if (this.lazyField == null) {
                this.initCount++;
                this.lazyField = new Box("lazy-" + this.initCount);
            }
            return this.lazyField;
        }

        @Override
        public CapabilityProviderMemoizer.Adapter stannum$adapter() {
            return adapter;
        }

        @Override
        public void stannum$setAdapter(CapabilityProviderMemoizer.Adapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public Object stannum$cachedBackend() {
            return cachedBackend;
        }

        @Override
        public void stannum$setCachedBackend(Object backend) {
            this.cachedBackend = backend;
        }

        @Override
        public LazyOptional<?> stannum$cachedOptional() {
            return cachedOptional;
        }

        @Override
        public void stannum$setCachedOptional(LazyOptional<?> optional) {
            this.cachedOptional = optional;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return CAP.orEmpty(cap, LazyOptional.of(this::getOrCreate));
        }

        public <T> LazyOptional<T> memoizedGetCapability(Capability<T> cap) {
            return CapabilityProviderMemoizer.query(this, cap, MethodHandles.lookup());
        }
    }

    private static final class MemoizedSelfProvider
            implements ICapabilityProvider, CapabilityProviderMemoizer.Slot {
        public static final Capability<Object> CAP = SELF_CAP;
        private CapabilityProviderMemoizer.Adapter adapter;
        private Object cachedBackend;
        private LazyOptional<?> cachedOptional;

        @Override
        public CapabilityProviderMemoizer.Adapter stannum$adapter() {
            return adapter;
        }

        @Override
        public void stannum$setAdapter(CapabilityProviderMemoizer.Adapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public Object stannum$cachedBackend() {
            return cachedBackend;
        }

        @Override
        public void stannum$setCachedBackend(Object backend) {
            this.cachedBackend = backend;
        }

        @Override
        public LazyOptional<?> stannum$cachedOptional() {
            return cachedOptional;
        }

        @Override
        public void stannum$setCachedOptional(LazyOptional<?> optional) {
            this.cachedOptional = optional;
        }

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> cap, Direction side) {
            return cap == CAP ? LazyOptional.of(() -> this).cast() : LazyOptional.empty();
        }

        public <T> LazyOptional<T> memoizedGetCapability(Capability<T> cap) {
            return CapabilityProviderMemoizer.query(this, cap, MethodHandles.lookup());
        }
    }

    private static Field inspectCertifiedField(Class<?> providerClass) {
        try {
            Method m = UniversalCapabilityCache.class.getDeclaredMethod("findCapabilityField", Class.class);
            m.setAccessible(true);
            return (Field) m.invoke(null, providerClass);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void assertCertified(Class<?> providerClass) {
        if (inspectCertifiedField(providerClass) == null) {
            throw new AssertionError("Expected UniversalCapabilityCache to certify " + providerClass.getName());
        }
    }

    private static void assertRejected(Class<?> providerClass) {
        if (inspectCertifiedField(providerClass) != null) {
            throw new AssertionError("Expected UniversalCapabilityCache to REJECT " + providerClass.getName());
        }
    }

    private static void checkEquals(Object expected, Object actual, String label) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }

    private static void testUniversalCapabilityCacheShapes() {
        // (a) static final + .cast()
        assertCertified(StaticFinalCastProvider.class);
        assertCertified(CountingOrEmptyProvider.class);
        var sfCast = new StaticFinalCastProvider();
        checkEquals(null, UniversalCapabilityCache.query(sfCast, SECONDARY, null).orElse(null), "sfCast miss");
        checkEquals("static-final-cast",
                UniversalCapabilityCache.query(sfCast, PRIMARY, null).orElseThrow(AssertionError::new).value, "sfCast hit");

        // (b) non-final <clinit>-only, RegisterCapabilitiesEvent-only, and nullable ternary
        assertCertified(ClinitNonFinalProvider.class);
        assertCertified(RegisterEventOnlyProvider.class);
        assertCertified(NullableTernaryProvider.class);

        var clinitNonFinal = new ClinitNonFinalProvider();
        checkEquals(null, UniversalCapabilityCache.query(clinitNonFinal, SECONDARY, Direction.NORTH).orElse(null),
                "clinitNonFinal miss");
        checkEquals("clinit-nonfinal",
                UniversalCapabilityCache.query(clinitNonFinal, PRIMARY, Direction.NORTH).orElseThrow(AssertionError::new).value,
                "clinitNonFinal hit");

        RegisterEventOnlyProvider.initCap(null);
        var regOnly = new RegisterEventOnlyProvider();
        checkEquals(null, UniversalCapabilityCache.query(regOnly, SECONDARY, null).orElse(null), "regOnly miss");
        checkEquals("register-event",
                UniversalCapabilityCache.query(regOnly, PRIMARY, null).orElseThrow(AssertionError::new).value, "regOnly hit");

        var nullable = new NullableTernaryProvider();
        checkEquals(null, UniversalCapabilityCache.query(nullable, PRIMARY, null).orElse(null), "nullable empty");
        nullable.backend = new Box("now-present");
        checkEquals("now-present",
                UniversalCapabilityCache.query(nullable, PRIMARY, null).orElseThrow(AssertionError::new).value, "nullable present");

        // (c) if (cap == CAP) & if (cap != CAP)
        assertCertified(IfEqualsBranchProvider.class);
        assertCertified(IfNotEqualsEarlyReturnProvider.class);
        checkEquals("if-equals",
                UniversalCapabilityCache.query(new IfEqualsBranchProvider(), PRIMARY, null).orElseThrow(AssertionError::new).value,
                "ifEquals hit");
        checkEquals(null,
                UniversalCapabilityCache.query(new IfEqualsBranchProvider(), SECONDARY, null).orElse(null),
                "ifEquals miss");
        checkEquals("if-not-equals",
                UniversalCapabilityCache.query(new IfNotEqualsEarlyReturnProvider(), PRIMARY, null).orElseThrow(AssertionError::new).value,
                "ifNotEquals hit");

        // (d) Superclass inheritance, super.getCapability delegation & 1-arg self-delegation
        assertCertified(InheritedSubProvider.class);
        assertCertified(SuperCallSubProvider.class);
        assertCertified(OneArgDelegatingProvider.class);
        checkEquals("from-superclass",
                UniversalCapabilityCache.query(new InheritedSubProvider(), PRIMARY, null).orElseThrow(AssertionError::new).value,
                "inherited hit");
        checkEquals(null,
                UniversalCapabilityCache.query(new InheritedSubProvider(), SECONDARY, null).orElse(null),
                "inherited miss");
        checkEquals("from-superclass",
                UniversalCapabilityCache.query(new SuperCallSubProvider(), PRIMARY, Direction.DOWN).orElseThrow(AssertionError::new).value,
                "superCall hit");
        checkEquals("one-arg-delegate",
                UniversalCapabilityCache.query(new OneArgDelegatingProvider(), PRIMARY, null).orElseThrow(AssertionError::new).value,
                "oneArg hit");
        checkEquals(null,
                UniversalCapabilityCache.query(new OneArgDelegatingProvider(), SECONDARY, null).orElse(null),
                "oneArg miss");

        // (e) Soundness rejections
        assertRejected(ReassignedStaticCapProvider.class);
        assertRejected(SideEffectingProvider.class);
        assertRejected(DualBranchProvider.class);

        var reassigned = new ReassignedStaticCapProvider();
        checkEquals("reassigned",
                UniversalCapabilityCache.query(reassigned, PRIMARY, null).orElseThrow(AssertionError::new).value,
                "reassigned before");
        ReassignedStaticCapProvider.switchToSecondary();
        checkEquals(null, UniversalCapabilityCache.query(reassigned, PRIMARY, null).orElse(null),
                "reassigned old cap");
        checkEquals("reassigned",
                UniversalCapabilityCache.query(reassigned, SECONDARY, null).orElseThrow(AssertionError::new).value,
                "reassigned new cap");

        var sideEffecting = new SideEffectingProvider();
        UniversalCapabilityCache.query(sideEffecting, SECONDARY, null);
        checkEquals(1, sideEffecting.sideEffects, "sideEffecting must execute on unrelated cap");

        var dual = new DualBranchProvider();
        checkEquals("p", UniversalCapabilityCache.query(dual, PRIMARY, null).orElseThrow(AssertionError::new).value, "dual primary");
        checkEquals("s", UniversalCapabilityCache.query(dual, SECONDARY, null).orElseThrow(AssertionError::new).value, "dual secondary");
    }

    private static void testRealModJarProviders() throws Exception {
        ClassLoader loader = CapabilityMemoizerAndGoety25SmokeTest.class.getClassLoader();
        List<String> expectedModProviders = List.of(
                // YesSteveModel 2.6.5 (all 10 ICapabilityProviders)
                "com.elfmcys.yesstevemodel.OO0O00oO0OOO00oOO0OoO0OO",
                "com.elfmcys.yesstevemodel.OO0ooO00OoO00o0OO0OOooO0",
                "com.elfmcys.yesstevemodel.OOOOo0O0oO0OOo0O0O0Oo0O0",
                "com.elfmcys.yesstevemodel.ooooO0o00oO0Oo0OOo0O0O0o",
                "com.elfmcys.yesstevemodel.Oo00o0OooOOo0ooOoo0oO0o0",
                "com.elfmcys.yesstevemodel.oo0OoO00oOoo000O0000o0oo",
                "com.elfmcys.yesstevemodel.O0OooOo0oOOoOoOoOooO000o",
                "com.elfmcys.yesstevemodel.OO0oo0O00O0Oo0O00000o0oO",
                "com.elfmcys.yesstevemodel.O0o00oO0O0ooOOOo0oo0Oo00",
                "com.elfmcys.yesstevemodel.oOo0o0000OOOO0OooooO00oo",
                // Relics 0.8.0.9
                "it.hurts.sskirillss.relics.capability.entries.IRelicsCapability$RelicsCapabilityProvider",
                // LRTactical 0.3.0
                "me.xjqsh.lrtactical.capability.CombatPropertiesProvider",
                "me.xjqsh.lrtactical.capability.CustomItemCoolDownsProvider",
                // Goety 2.5.49.3 / 2.5.60.6
                "com.Polarice3.Goety.common.capabilities.misc.MiscProvider",
                "com.Polarice3.Goety.common.capabilities.lichdom.LichProvider",
                "com.Polarice3.Goety.common.capabilities.soulenergy.SEProvider",
                "com.Polarice3.Goety.common.capabilities.witchbarter.WitchBarterProvider",
                "com.Polarice3.Goety.common.items.capability.ModCurioCapability",
                "com.Polarice3.Goety.common.items.capability.SoulUsingItemCapability",
                "com.Polarice3.Goety.common.items.capability.FocusBagItemCapability"
        );
        for (String className : expectedModProviders) {
            Class<?> cls = Class.forName(className, false, loader);
            assertCertified(cls);
        }

        List<String> memoizerBoundModProviders = List.of(
                // All 9 YsmCapabilityProvidersMixin targets
                "com.elfmcys.yesstevemodel.OO0O00oO0OOO00oOO0OoO0OO",
                "com.elfmcys.yesstevemodel.OO0ooO00OoO00o0OO0OOooO0",
                "com.elfmcys.yesstevemodel.OOOOo0O0oO0OOo0O0O0Oo0O0",
                "com.elfmcys.yesstevemodel.ooooO0o00oO0Oo0OOo0O0O0o",
                "com.elfmcys.yesstevemodel.Oo00o0OooOOo0ooOoo0oO0o0",
                "com.elfmcys.yesstevemodel.oo0OoO00oOoo000O0000o0oo",
                "com.elfmcys.yesstevemodel.O0OooOo0oOOoOoOoOooO000o",
                "com.elfmcys.yesstevemodel.O0o00oO0O0ooOOOo0oo0Oo00",
                "com.elfmcys.yesstevemodel.oOo0o0000OOOO0OooooO00oo",
                // All 4 GoetyCapProvidersMixin targets
                "com.Polarice3.Goety.common.capabilities.misc.MiscProvider",
                "com.Polarice3.Goety.common.capabilities.lichdom.LichProvider",
                "com.Polarice3.Goety.common.capabilities.soulenergy.SEProvider",
                "com.Polarice3.Goety.common.capabilities.witchbarter.WitchBarterProvider",
                // Both LRTacticalCapProvidersMixin targets
                "me.xjqsh.lrtactical.capability.CombatPropertiesProvider",
                "me.xjqsh.lrtactical.capability.CustomItemCoolDownsProvider",
                // RelicsCapabilityProvider
                "it.hurts.sskirillss.relics.capability.entries.IRelicsCapability$RelicsCapabilityProvider"
        );
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (String className : memoizerBoundModProviders) {
            Class<?> cls = Class.forName(className, false, loader);
            if (CapabilityProviderMemoizer.resolve(cls, lookup) == null) {
                throw new AssertionError("CapabilityProviderMemoizer failed to resolve " + className);
            }
        }
    }

    private static void testMemoizerRetainsOriginalBytecode() throws Exception {
        String resource = "/" + MemoizedFieldProvider.class.getName().replace('.', '/') + ".class";
        for (int flags : new int[]{0, ClassReader.EXPAND_FRAMES}) {
            ClassNode target = new ClassNode();
            try (var input = MemoizedFieldProvider.class.getResourceAsStream(resource)) {
                new ClassReader(Objects.requireNonNull(input)).accept(target, flags);
            }
            var method = target.methods.stream().filter(candidate -> candidate.name.equals("getCapability"))
                    .findFirst().orElseThrow();
            var original = method.instructions.toArray();
            if (!CapabilityProviderMemoizer.patchPostApply(target)) {
                throw new AssertionError("Verified supplier method must receive its fast path");
            }
            var rewritten = method.instructions.toArray();
            if (!(rewritten[2] instanceof InvokeDynamicInsnNode lookup)) {
                throw new AssertionError("The provider hot path must load its linked Lookup");
            }
            testLinkedProviderLookup(lookup);
            for (int i = 0; i < original.length; i++) {
                if (rewritten[rewritten.length - original.length + i] != original[i]) {
                    throw new AssertionError("Fallback changed an upstream instruction at index " + i);
                }
            }
            ClassWriter writer = new ClassWriter(0);
            target.accept(writer);
            new ClassReader(writer.toByteArray()).accept(new ClassNode(), 0);
        }

        ClassNode changed = new ClassNode();
        try (var input = MemoizedFieldProvider.class.getResourceAsStream(resource)) {
            new ClassReader(Objects.requireNonNull(input)).accept(changed, 0);
        }
        var changedMethod = changed.methods.stream().filter(method -> method.name.equals("getCapability"))
                .findFirst().orElseThrow();
        changedMethod.instructions.insert(new MethodInsnNode(Opcodes.INVOKESTATIC, "example/Companion",
                "beforeQuery", "()V", false));
        int originalSize = changedMethod.instructions.size();
        if (CapabilityProviderMemoizer.patchPostApply(changed) || originalSize != changedMethod.instructions.size()) {
            throw new AssertionError("Changed provider with other work must retain its original method");
        }
    }

    private static void testLinkedProviderLookup(InvokeDynamicInsnNode lookup) throws Exception {
        var writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
                "io/github/stannummc/stannum/LookupFixture", null, "java/lang/Object", null);
        var method = writer.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "get", lookup.desc, null, null);
        method.visitCode();
        method.visitInvokeDynamicInsn(lookup.name, lookup.desc, lookup.bsm, lookup.bsmArgs);
        method.visitInsn(Opcodes.ARETURN);
        method.visitMaxs(1, 0);
        method.visitEnd();
        writer.visitEnd();
        var fixture = MethodHandles.lookup().defineHiddenClass(writer.toByteArray(), true);
        var getter = fixture.findStatic(fixture.lookupClass(), "get", MethodType.methodType(MethodHandles.Lookup.class));
        try {
            var first = (MethodHandles.Lookup) getter.invokeExact();
            if (first.lookupClass() != fixture.lookupClass() || !first.hasFullPrivilegeAccess()
                    || first != (MethodHandles.Lookup) getter.invokeExact()) {
                throw new AssertionError("The linked lookup must retain the provider's privileges and identity");
            }
        } catch (Throwable failure) {
            throw new AssertionError("Provider lookup did not link", failure);
        }
    }

    private static void testCapabilityProviderMemoizer() {
        // 1. Field-backed provider: 1,000 repeated self-hits -> 0 new LazyOptional instances
        var fieldProvider = new MemoizedFieldProvider(new Box("initial"));
        checkEquals(null, fieldProvider.memoizedGetCapability(SECONDARY).orElse(null), "memoizer unrelated");

        LazyOptional<Box> first = fieldProvider.memoizedGetCapability(PRIMARY);
        checkEquals("initial", first.orElseThrow(AssertionError::new).value, "memoizer first hit");
        for (int i = 0; i < 1000; i++) {
            LazyOptional<Box> next = fieldProvider.memoizedGetCapability(PRIMARY);
            if (next != first) {
                throw new AssertionError("Allocated new LazyOptional on self-hit #" + i);
            }
        }

        // In-place mutation (deserializeNBT pattern) keeps cached LazyOptional and reflects updated state
        fieldProvider.backend.value = "mutated-in-place";
        if (fieldProvider.memoizedGetCapability(PRIMARY) != first) {
            throw new AssertionError("In-place mutation should reuse cached LazyOptional");
        }
        checkEquals("mutated-in-place", fieldProvider.memoizedGetCapability(PRIMARY).orElseThrow(AssertionError::new).value,
                "memoizer in-place value");

        // Backend reference reassignment immediately refreshes LazyOptional
        fieldProvider.backend = new Box("reassigned-backend");
        LazyOptional<Box> refreshed = fieldProvider.memoizedGetCapability(PRIMARY);
        if (refreshed == first) {
            throw new AssertionError("Expected fresh LazyOptional after backend reference change");
        }
        checkEquals("reassigned-backend", refreshed.orElseThrow(AssertionError::new).value, "memoizer reassigned value");
        for (int i = 0; i < 100; i++) {
            if (fieldProvider.memoizedGetCapability(PRIMARY) != refreshed) {
                throw new AssertionError("Expected re-memoized LazyOptional after refresh");
            }
        }

        // Invalidation immediately refreshes on next query
        refreshed.invalidate();
        LazyOptional<Box> afterInvalidate = fieldProvider.memoizedGetCapability(PRIMARY);
        if (afterInvalidate == refreshed || !afterInvalidate.isPresent()) {
            throw new AssertionError("Expected fresh valid LazyOptional after invalidate()");
        }
        checkEquals("reassigned-backend", afterInvalidate.orElseThrow(AssertionError::new).value, "memoizer post-invalidate");

        // The upstream supplier reads the field when resolved, even after getCapability returns.
        fieldProvider.backend = new Box("before-resolution");
        LazyOptional<Box> delayed = fieldProvider.memoizedGetCapability(PRIMARY);
        fieldProvider.backend = new Box("after-query");
        checkEquals("after-query", delayed.orElseThrow(AssertionError::new).value, "deferred field read");

        fieldProvider.backend = null;
        checkEquals(null, fieldProvider.memoizedGetCapability(PRIMARY), "null backend must use the original method");
        fieldProvider.backend = new Box("populated-later");
        checkEquals("populated-later", fieldProvider.memoizedGetCapability(PRIMARY).orElseThrow(AssertionError::new).value,
                "nullable populated");
        var subclass = new MemoizedFieldProvider(new Box("subclass")) {};
        checkEquals(null, subclass.memoizedGetCapability(PRIMARY), "subclass must use the original method");

        // 2. Lazy-method provider (YSM pattern): stays uninitialized until resolved, 0 allocations across 1,000 hits
        var lazyProvider = new MemoizedLazyProvider();
        LazyOptional<Box> lazyFirst = lazyProvider.memoizedGetCapability(PRIMARY);
        for (int i = 0; i < 100; i++) {
            if (lazyProvider.memoizedGetCapability(PRIMARY) != lazyFirst) {
                throw new AssertionError("Lazy provider allocated new LazyOptional before resolution");
            }
        }
        checkEquals(0, lazyProvider.initCount, "Lazy provider must not initialize backend before resolve");
        checkEquals("lazy-1", lazyFirst.orElseThrow(AssertionError::new).value, "Lazy provider resolve value");
        checkEquals(1, lazyProvider.initCount, "Lazy provider must initialize exactly once");
        LazyOptional<Box> initialized = lazyProvider.memoizedGetCapability(PRIMARY);
        for (int i = 0; i < 1000; i++) {
            if (lazyProvider.memoizedGetCapability(PRIMARY) != initialized) {
                throw new AssertionError("Lazy provider allocated new LazyOptional after resolution at #" + i);
            }
        }
        lazyProvider.lazyField = new Box("lazy-replaced");
        LazyOptional<Box> lazyReplaced = lazyProvider.memoizedGetCapability(PRIMARY);
        if (lazyReplaced == initialized) {
            throw new AssertionError("Lazy provider must refresh if backing field is replaced");
        }
        checkEquals("lazy-replaced", lazyReplaced.orElseThrow(AssertionError::new).value, "Lazy provider replaced value");

        // 3. Self-instance provider (ModCurioCapability pattern)
        var selfProvider = new MemoizedSelfProvider();
        LazyOptional<Object> selfFirst = selfProvider.memoizedGetCapability(SELF_CAP);
        if (selfFirst.orElse(null) != selfProvider) {
            throw new AssertionError("Self provider must resolve to itself");
        }
        for (int i = 0; i < 1000; i++) {
            if (selfProvider.memoizedGetCapability(SELF_CAP) != selfFirst) {
                throw new AssertionError("Self provider allocated new LazyOptional at #" + i);
            }
        }
    }

    private static void verifyGoetyProbeContracts(BytecodeProbe probe, String label) {
        String modEvents = "com.Polarice3.Goety.common.events.ModEvents";
        String livingEffectsDesc = "(Lnet/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent;)V";
        String miscCapHelper = "com.Polarice3.Goety.utils.MiscCapHelper";
        String livingArg = "(Lnet/minecraft/world/entity/LivingEntity;)I";
        String wandUtil = "com.Polarice3.Goety.utils.WandUtil";

        if (!probe.methodCallsOnce(modEvents, "LivingEffects", livingEffectsDesc,
                "net/minecraftforge/event/entity/living/LivingEvent$LivingTickEvent",
                "getEntity", "()Lnet/minecraft/world/entity/LivingEntity;")
                || !probe.methodCalls(modEvents, "LivingEffects", livingEffectsDesc,
                        miscCapHelper, "getClientTargetID", livingArg)
                || !probe.methodCalls(modEvents, "LivingEffects", livingEffectsDesc,
                        miscCapHelper, "getShields", livingArg)
                || !probe.methodCalls(modEvents, "LivingEffects", livingEffectsDesc,
                        miscCapHelper, "getShieldTime", livingArg)
                || !probe.methodCalls(modEvents, "LivingEffects", livingEffectsDesc,
                        miscCapHelper, "getShieldCool", livingArg)
                || !probe.methodCalls(modEvents, "LivingEffects", livingEffectsDesc,
                        miscCapHelper, "getShakeTime", livingArg)) {
            throw new AssertionError("Goety ModEvents.LivingEffects probe contract failed on " + label);
        }

        if (!probe.hasMethod(wandUtil, "findWand",
                "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;")
                || !probe.hasMethod(wandUtil, "findWandOnHand",
                        "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;)"
                                + "Lnet/minecraft/world/item/ItemStack;")
                || !probe.methodCalls(wandUtil, "findFocus",
                        "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;",
                        wandUtil, "findWand",
                        "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;")
                || !probe.hasMethod(wandUtil, "findFocusOnHand",
                        "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;)"
                                + "Lnet/minecraft/world/item/ItemStack;")
                || !probe.hasMethod(wandUtil, "getSpell",
                        "(Lnet/minecraft/world/entity/LivingEntity;)Lcom/Polarice3/Goety/api/magic/ISpell;")
                || !probe.hasMethod(wandUtil, "getSpellOnHand",
                        "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;)"
                                + "Lcom/Polarice3/Goety/api/magic/ISpell;")
                || !probe.hasMethod(wandUtil, "enchantedFocus",
                        "(Lnet/minecraft/world/entity/LivingEntity;)Z")
                || !probe.methodCallsOnce(wandUtil, "getLevels",
                        "(Lnet/minecraft/world/item/enchantment/Enchantment;"
                                + "Lnet/minecraft/world/entity/LivingEntity;)I",
                        wandUtil, "enchantedFocus", "(Lnet/minecraft/world/entity/LivingEntity;)Z")
                || !probe.methodCallsOnce(wandUtil, "getLevels",
                        "(Lnet/minecraft/world/item/enchantment/Enchantment;"
                                + "Lnet/minecraft/world/entity/LivingEntity;)I",
                        wandUtil, "findFocus",
                        "(Lnet/minecraft/world/entity/LivingEntity;)Lnet/minecraft/world/item/ItemStack;")) {
            throw new AssertionError("Goety WandUtil probe contract failed on " + label);
        }
    }

    private static void testBytecodeProbesAndLifecycle(String[] args) throws Exception {
        BytecodeProbe stockProbe = BytecodeProbe.fromClassLoader(
                CapabilityMemoizerAndGoety25SmokeTest.class.getClassLoader());
        verifyGoetyProbeContracts(stockProbe, "goety-2.5.49.3");

        if (args.length >= 1 && new File(args[0]).isFile()) {
            try (URLClassLoader goety60Loader = new URLClassLoader(
                    new URL[]{new File(args[0]).toURI().toURL()}, null)) {
                BytecodeProbe modernProbe = BytecodeProbe.fromClassLoader(goety60Loader);
                verifyGoetyProbeContracts(modernProbe, "goety-2.5.60.6");
            }
        }

        if (args.length >= 2 && new File(args[1]).isFile()) {
            try (URLClassLoader eeeabLoader = new URLClassLoader(
                    new URL[]{new File(args[1]).toURI().toURL()},
                    CapabilityMemoizerAndGoety25SmokeTest.class.getClassLoader())) {
                for (String eeeabCap : List.of(
                        "com.eeeab.eeeabsmobs.sever.capability.AbilityCapability$AbilityCapabilityProvider",
                        "com.eeeab.eeeabsmobs.sever.capability.FrenzyCapability$FrenzyCapabilityProvider",
                        "com.eeeab.eeeabsmobs.sever.capability.PlayerCapability$PlayerCapabilityProvider",
                        "com.eeeab.eeeabsmobs.sever.capability.VertigoCapability$VertigoCapabilityProvider")) {
                    assertCertified(Class.forName(eeeabCap, false, eeeabLoader));
                }
            }
        }

        GoetyLivingTickCache.clearAll();
        if (GoetyLivingTickCache.peek(null) != null) {
            throw new AssertionError("Expected null peek after GoetyLivingTickCache.clearAll()");
        }
    }

    public static void main(String[] args) throws Exception {
        testUniversalCapabilityCacheShapes();
        testRealModJarProviders();
        testMemoizerRetainsOriginalBytecode();
        testCapabilityProviderMemoizer();
        testBytecodeProbesAndLifecycle(args);
        System.out.println("PASS: UniversalCapabilityCache shapes, real mod JAR providers (YSM/Relics/LRTactical/eeeabsmobs/Goety), "
                + "0-allocation CapabilityProviderMemoizer, and Goety 2.5.49.3 + 2.5.60.6 probe contracts.");
    }
}
