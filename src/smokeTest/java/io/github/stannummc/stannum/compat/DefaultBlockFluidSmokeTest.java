package io.github.stannummc.stannum.compat;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Type;

import static org.objectweb.asm.Opcodes.*;

public final class DefaultBlockFluidSmokeTest {
    public static void main(String[] args) {
        var loader = new FixtureLoader();
        var defaultGetter = loader.define("stannum.fixture.DefaultFluidBlock", Block.class, false);
        var overriddenGetter = loader.define("stannum.fixture.CustomFluidBlock", Block.class, true);
        var inheritedOverride = loader.define("stannum.fixture.InheritedCustomFluidBlock", overriddenGetter, false);
        var hiddenOverride = loader.define("stannum.fixture.HiddenCustomFluidBlock", Block.class, true, 0);
        var inheritedHiddenOverride = loader.define("stannum.fixture.InheritedHiddenFluidBlock", hiddenOverride, false);

        if (!DefaultBlockFluid.inheritsDefaultGetter(defaultGetter)) {
            throw new AssertionError("The unrelated missing optional type must not disable the inherited getter fast path");
        }
        if (DefaultBlockFluid.inheritsDefaultGetter(overriddenGetter)
                || DefaultBlockFluid.inheritsDefaultGetter(inheritedOverride)
                || DefaultBlockFluid.inheritsDefaultGetter(inheritedHiddenOverride)) {
            throw new AssertionError("A custom fluid getter must keep its original behavior");
        }
    }

    private static final class FixtureLoader extends ClassLoader {
        Class<?> define(String name, Class<?> base, boolean overrideGetter) {
            return define(name, base, overrideGetter, ACC_PUBLIC);
        }

        Class<?> define(String name, Class<?> base, boolean overrideGetter, int access) {
            var writer = new ClassWriter(0);
            writer.visit(V17, access | ACC_SUPER, name.replace('.', '/'), null, Type.getInternalName(base), null);
            var optionalMethod = writer.visitMethod(ACC_PUBLIC, "probe", "(Lstannum/fixture/MissingProbeType;)V", null, null);
            optionalMethod.visitCode();
            optionalMethod.visitInsn(RETURN);
            optionalMethod.visitMaxs(0, 2);
            optionalMethod.visitEnd();
            if (overrideGetter) {
                var getter = writer.visitMethod(ACC_PUBLIC, "m_5888_",
                        Type.getMethodDescriptor(Type.getType(FluidState.class), Type.getType(BlockState.class)), null, null);
                getter.visitCode();
                getter.visitInsn(ACONST_NULL);
                getter.visitInsn(ARETURN);
                getter.visitMaxs(1, 2);
                getter.visitEnd();
            }
            writer.visitEnd();
            byte[] bytes = writer.toByteArray();
            return defineClass(name, bytes, 0, bytes.length);
        }
    }
}
