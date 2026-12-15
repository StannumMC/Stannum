package io.github.stannummc.stannum.compat;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public final class DefaultBlockFluid {
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();
    private static volatile boolean defaultGetterVerified;
    private static final ClassValue<Boolean> INHERITS_DEFAULT = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return inheritsDefaultGetter(type);
        }
    };

    private DefaultBlockFluid() {}

    private static final class GetterSignature {
        // The Mixin can verify BlockBehaviour before the fluid and state classes finish transforming.
        private static final MethodType TYPE = MethodType.methodType(FluidState.class, BlockState.class);
    }

    static boolean inheritsDefaultGetter(Class<?> type) {
        try {
            // Resolve only the fluid getter. Other public methods can reference optional mods.
            var getter = LOOKUP.findVirtual(type, "m_5888_", GetterSignature.TYPE);
            return LOOKUP.revealDirect(getter).getDeclaringClass() == BlockBehaviour.class;
        } catch (NoSuchMethodException | IllegalAccessException | IllegalArgumentException ignored) {
            // revealDirect can reject an inherited method declared by a non-public class.
            return false;
        } catch (LinkageError | SecurityException failure) {
            OptimizationWarnings.fallback("modernFixEmptyFluidCache", type.getName(), failure);
            return false;
        }
    }

    public static void verifyDefaultGetter() {
        defaultGetterVerified = true;
    }

    public static boolean isAlwaysEmpty(Block block) {
        return defaultGetterVerified && INHERITS_DEFAULT.get(block.getClass());
    }
}
