package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.Predicate;

/** Keeps the creative player preview on YSM's inventory render path. */
public final class YsmInventoryPreview {
    // YSM 2.6.5's InventoryScreenMixin sets this flag around a normal preview.
    public static final String STATE_CLASS = "com.elfmcys.yesstevemodel.OoO00Oo00Ooo0OoOoo00o000";
    public static final String STATE_ACCESSOR = "Oo0Oo0o00O00Oo0OOoOOoooo";

    private static final List<Predicate<AbstractInsnNode>> GET_FLAG = List.of(
            BytecodeInstructions.member(Opcodes.GETSTATIC, STATE_CLASS, STATE_ACCESSOR, "Z"),
            BytecodeInstructions.opcode(Opcodes.IRETURN));
    private static final List<Predicate<AbstractInsnNode>> SET_FLAG = List.of(
            node -> node instanceof VarInsnNode var && var.getOpcode() == Opcodes.ILOAD && var.var == 0,
            BytecodeInstructions.member(Opcodes.PUTSTATIC, STATE_CLASS, STATE_ACCESSOR, "Z"),
            BytecodeInstructions.opcode(Opcodes.RETURN));

    private static final class Binding {
        private static final PreviewFlag FLAG = bind();
    }

    private YsmInventoryPreview() {}

    public static void render(GuiGraphics graphics, int x, int y, int scale,
                              float mouseX, float mouseY, LivingEntity entity) {
        PreviewFlag flag = Binding.FLAG;
        if (flag == null) {
            InventoryScreen.m_274545_(graphics, x, y, scale, mouseX, mouseY, entity);
            return;
        }
        boolean previous = flag.get();
        flag.set(true);
        try {
            InventoryScreen.m_274545_(graphics, x, y, scale, mouseX, mouseY, entity);
        } finally {
            flag.set(previous);
        }
    }

    private static PreviewFlag bind() {
        try {
            Class<?> state = Class.forName(STATE_CLASS, false, YsmInventoryPreview.class.getClassLoader());
            Accessors accessors = resolveAccessors(BytecodeProbe.fromClassLoader(state.getClassLoader()));
            if (accessors == null) {
                return null;
            }
            var lookup = MethodHandles.publicLookup();
            return new PreviewFlag(
                    lookup.findStatic(state, accessors.getter(), MethodType.methodType(boolean.class)),
                    lookup.findStatic(state, accessors.setter(), MethodType.methodType(void.class, boolean.class)));
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    public static Accessors resolveAccessors(BytecodeProbe probe) {
        if (!probe.hasField(STATE_CLASS, STATE_ACCESSOR, "Z")) {
            return null;
        }
        var getter = probe.resolveMethod(STATE_CLASS, STATE_ACCESSOR, "()Z", method -> isFlagAccessor(method, GET_FLAG));
        var setter = probe.resolveMethod(STATE_CLASS, STATE_ACCESSOR, "(Z)V", method -> isFlagAccessor(method, SET_FLAG));
        return getter == null || setter == null ? null : new Accessors(getter.name, setter.name);
    }

    private static boolean isFlagAccessor(MethodNode method, List<Predicate<AbstractInsnNode>> sequence) {
        int required = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
        if ((method.access & required) != required || (method.access & Opcodes.ACC_SYNCHRONIZED) != 0
                || method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        BytecodeInstructions code = BytecodeInstructions.of(method);
        return code.code().length == sequence.size() && code.matches(0, sequence);
    }

    public record Accessors(String getter, String setter) {}

    private record PreviewFlag(MethodHandle getter, MethodHandle setter) {
        boolean get() {
            try {
                return (boolean) getter.invokeExact();
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable impossible) {
                throw new IllegalStateException(impossible);
            }
        }

        void set(boolean value) {
            try {
                setter.invokeExact(value);
            } catch (RuntimeException | Error failure) {
                throw failure;
            } catch (Throwable impossible) {
                throw new IllegalStateException(impossible);
            }
        }
    }
}
