package io.github.stannummc.stannum.compat;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class UniversalCapabilityCacheSmokeTest {
    private static final Capability<String> PRIMARY = newCap("audit:primary");
    private static final Capability<String> SECONDARY = newCap("audit:secondary");
    private static final Capability<String> LATE = newCap("audit:late", false);
    private static final Capability<String> UNRELATED = newCap("audit:unrelated");

    private static Capability<String> newCap(String name) {
        return newCap(name, true);
    }

    @SuppressWarnings("unchecked")
    private static Capability<String> newCap(String name, boolean registered) {
        try {
            var constructor = Capability.class.getDeclaredConstructor(String.class);
            constructor.setAccessible(true);
            Capability<String> capability = (Capability<String>) constructor.newInstance(name);
            if (registered) {
                register(capability);
            }
            return capability;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void register(Capability<?> capability) {
        try {
            var onRegister = Capability.class.getDeclaredMethod("onRegister");
            onRegister.setAccessible(true);
            onRegister.invoke(capability);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static final class DelayedProvider implements ICapabilityProvider {
        private boolean ready;

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return ready ? PRIMARY.orEmpty(capability, LazyOptional.of(() -> "parent")) : LazyOptional.empty();
        }
    }

    private static final class StoredProvider implements ICapabilityProvider {
        private final LazyOptional<String> value = LazyOptional.of(() -> "fallback");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return PRIMARY.orEmpty(capability, value);
        }
    }

    private static final class WrapperProvider implements ICapabilityProvider {
        private String value = "fallback";

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return PRIMARY.orEmpty(capability, LazyOptional.of(() -> value));
        }
    }

    private static final class MutableCapabilityProvider implements ICapabilityProvider {
        private static Capability<String> active = PRIMARY;
        private final LazyOptional<String> value = LazyOptional.of(() -> "mutable");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            return active.orEmpty(capability, value);
        }
    }

    private static final class ConditionalProvider implements ICapabilityProvider {
        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            var primary = PRIMARY.orEmpty(capability, LazyOptional.of(() -> "primary"));
            return primary.isPresent() ? primary : SECONDARY.orEmpty(capability, LazyOptional.of(() -> "secondary"));
        }
    }

    private static final class MultiProvider implements ICapabilityProvider {
        private final LazyOptional<String> primary = LazyOptional.of(() -> "primary");
        private final LazyOptional<String> secondary = LazyOptional.of(() -> "secondary");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            if (PRIMARY == capability) {
                return primary.cast();
            }
            if (capability == LATE) {
                return side == Direction.UP ? secondary.cast() : LazyOptional.empty();
            }
            return LazyOptional.empty();
        }
    }

    private static final class SharedBranchProvider implements ICapabilityProvider {
        private final LazyOptional<String> shared = LazyOptional.of(() -> "shared");

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            if (capability == PRIMARY || capability == SECONDARY) {
                return shared.cast();
            }
            return LazyOptional.empty();
        }
    }

    private static final class SideEffectProvider implements ICapabilityProvider {
        private int misses;

        @Override
        public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
            if (capability == PRIMARY || capability == SECONDARY) {
                return LazyOptional.empty();
            }
            misses++;
            return LazyOptional.empty();
        }
    }

    private static ICapabilityProvider optimized(ICapabilityProvider provider) {
        return new ICapabilityProvider() {
            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
                return UniversalCapabilityCache.query(provider, capability, side);
            }
        };
    }

    private static CapabilityDispatcher dispatcher(ICapabilityProvider parent, ICapabilityProvider fallback) {
        return new CapabilityDispatcher(Map.of(new ResourceLocation("audit", "fallback"), fallback), List.of(), parent);
    }

    private static void testPriority(ICapabilityProvider fallback) {
        var parent = new DelayedProvider();
        var forge = dispatcher(parent, fallback);
        var optimized = dispatcher(optimized(parent), optimized(fallback));
        for (boolean ready : new boolean[]{false, true, false}) {
            parent.ready = ready;
            String expected = ready ? "parent" : "fallback";
            check(expected, forge.getCapability(PRIMARY, null).orElse(null));
            check(expected, optimized.getCapability(PRIMARY, null).orElse(null));
        }
    }

    public static void main(String[] args) {
        testPriority(new StoredProvider());
        testPriority(new WrapperProvider());

        var wrapper = new WrapperProvider();
        var before = UniversalCapabilityCache.query(wrapper, PRIMARY, null);
        check("fallback", before.orElse(null));
        wrapper.value = "updated";
        var after = UniversalCapabilityCache.query(wrapper, PRIMARY, null);
        check("updated", after.orElse(null));
        before.invalidate();
        check("updated", after.orElse(null));

        var mutable = new MutableCapabilityProvider();
        check("mutable", UniversalCapabilityCache.query(mutable, PRIMARY, Direction.UP).orElse(null));
        MutableCapabilityProvider.active = SECONDARY;
        check(null, UniversalCapabilityCache.query(mutable, PRIMARY, Direction.UP).orElse(null));
        check("mutable", UniversalCapabilityCache.query(mutable, SECONDARY, Direction.UP).orElse(null));

        var conditional = new ConditionalProvider();
        check("primary", UniversalCapabilityCache.query(conditional, PRIMARY, null).orElse(null));
        check("secondary", UniversalCapabilityCache.query(conditional, SECONDARY, null).orElse(null));
        assertSkip(ConditionalProvider.class, UNRELATED, true);
        check(null, UniversalCapabilityCache.query(new StoredProvider(), SECONDARY, null).orElse(null));

        testMultipleFixedKeys();

        if (EmptyCapabilityListeners.nextLock() == EmptyCapabilityListeners.nextLock()) {
            throw new AssertionError("LazyOptional locks should be isolated per instance by default");
        }
        @SuppressWarnings("unchecked")
        var sharedSet = (java.util.Set<Object>) EmptyCapabilityListeners.shared();
        sharedSet.add("unexpected");
        if (!sharedSet.isEmpty()) {
            throw new AssertionError("Shared empty listener placeholder must reject mutation");
        }
        System.out.println("PASS: Forge provider order, delayed readiness, multi-key misses, fresh results and lock isolation.");
    }

    private static void testMultipleFixedKeys() {
        var provider = new MultiProvider();
        assertSkip(MultiProvider.class, UNRELATED, false);
        check("primary", UniversalCapabilityCache.query(provider, PRIMARY, null).orElse(null));
        check("secondary", UniversalCapabilityCache.query(provider, LATE, Direction.UP).orElse(null));
        register(LATE);
        assertSkip(MultiProvider.class, UNRELATED, true);
        assertSkip(MultiProvider.class, PRIMARY, false);
        assertSkip(MultiProvider.class, LATE, false);
        check(null, UniversalCapabilityCache.query(provider, LATE, null).orElse(null));
        var result = UniversalCapabilityCache.query(provider, LATE, Direction.UP);
        if (result != provider.secondary) {
            throw new AssertionError("Recognized keys must return the upstream optional");
        }
        result.invalidate();
        check(null, UniversalCapabilityCache.query(provider, LATE, Direction.UP).orElse(null));

        assertSkip(SharedBranchProvider.class, UNRELATED, true);
        check("shared", UniversalCapabilityCache.query(new SharedBranchProvider(), SECONDARY, null).orElse(null));

        var sideEffect = new SideEffectProvider();
        assertSkip(SideEffectProvider.class, UNRELATED, false);
        check(null, UniversalCapabilityCache.query(sideEffect, UNRELATED, null).orElse(null));
        if (sideEffect.misses != 1) {
            throw new AssertionError("An unmatched request must preserve upstream side effects");
        }
        assertSkip(StoredProvider.class, UNRELATED, true);
    }

    private static void assertSkip(Class<?> provider, Capability<?> requested, boolean expected) {
        if (UniversalCapabilityCache.canSkip(provider, requested) != expected) {
            throw new AssertionError("Unexpected fast path for " + provider.getSimpleName() + ": " + expected);
        }
    }

    private static void check(String expected, String actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected " + expected + ", got " + actual);
        }
    }
}
