package io.github.stannummc.stannum.worldgen;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Iterator;

/**
 * Tri-state emptiness resolver for {@code Beardifier} instances, including optional
 * {@code YungsApi} {@code EnhancedBeardifierData} iterators populated after {@code <init>}.
 */
public final class BeardifierEmptyCheck {
    public static final byte STATE_UNKNOWN = 0;
    public static final byte STATE_EMPTY = 1;
    public static final byte STATE_NON_EMPTY = 2;

    public static final String YUNGS_ENHANCED_DATA_CLASS =
            "com.yungnickyoung.minecraft.yungsapi.world.structure.terrainadaptation.beardifier.EnhancedBeardifierData";

    private static volatile YungsBinding cachedBinding;

    private BeardifierEmptyCheck() {}

    public interface StateAccess {
        boolean stannum$resolveIsEmpty();

        void stannum$resetEmptyState();
    }

    public static boolean resolveEmptyState(Object instance, Iterator<?> pieceIterator, Iterator<?> junctionIterator) {
        try {
            if ((pieceIterator != null && pieceIterator.hasNext())
                    || (junctionIterator != null && junctionIterator.hasNext())) {
                return false;
            }
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("beardifierEmptyCheck", "Beardifier iterators", failure);
            return false;
        }
        return areModIteratorsEmpty(instance);
    }

    public static boolean areModIteratorsEmpty(Object instance) {
        if (instance == null) {
            return true;
        }
        ClassLoader loader = instance.getClass().getClassLoader();
        YungsBinding binding = bindingFor(loader);
        if (!binding.usable) {
            return !binding.failed;
        }
        if (!binding.dataClass.isInstance(instance)) {
            return true;
        }
        try {
            Iterator<?> rigid = (Iterator<?>) binding.getRigid.invokeExact(instance);
            if (rigid != null && rigid.hasNext()) {
                return false;
            }
            Iterator<?> junction = (Iterator<?>) binding.getJunction.invokeExact(instance);
            return junction == null || !junction.hasNext();
        } catch (Throwable failure) {
            // MethodHandle can throw checked exceptions as well as linkage failures.
            if (failure instanceof Error error && !(error instanceof LinkageError)) {
                throw error;
            }
            OptimizationWarnings.fallback("beardifierEmptyCheck", YUNGS_ENHANCED_DATA_CLASS, failure);
            return false;
        }
    }

    private static YungsBinding bindingFor(ClassLoader loader) {
        YungsBinding current = cachedBinding;
        if (current != null && current.loader == loader) {
            return current;
        }
        YungsBinding resolved = resolveYungsBinding(loader);
        cachedBinding = resolved;
        return resolved;
    }

    private static YungsBinding resolveYungsBinding(ClassLoader loader) {
        Class<?> dataClass;
        try {
            dataClass = Class.forName(YUNGS_ENHANCED_DATA_CLASS, false, loader);
        } catch (ClassNotFoundException absent) {
            return new YungsBinding(loader, null, null, null, false, false);
        } catch (RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("beardifierEmptyCheck", YUNGS_ENHANCED_DATA_CLASS, failure);
            return new YungsBinding(loader, null, null, null, false, true);
        }
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodType rawType = MethodType.methodType(ObjectListIterator.class);
            MethodType erasedType = MethodType.methodType(Iterator.class, Object.class);
            MethodHandle getRigid = lookup.findVirtual(dataClass, "getEnhancedRigidIterator", rawType).asType(erasedType);
            MethodHandle getJunction = lookup.findVirtual(dataClass, "getEnhancedJunctionIterator", rawType).asType(erasedType);
            return new YungsBinding(loader, dataClass, getRigid, getJunction, true, false);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            OptimizationWarnings.fallback("beardifierEmptyCheck", YUNGS_ENHANCED_DATA_CLASS, failure);
            return new YungsBinding(loader, dataClass, null, null, false, true);
        }
    }

    private record YungsBinding(
            ClassLoader loader,
            Class<?> dataClass,
            MethodHandle getRigid,
            MethodHandle getJunction,
            boolean usable,
            boolean failed
    ) {}
}
