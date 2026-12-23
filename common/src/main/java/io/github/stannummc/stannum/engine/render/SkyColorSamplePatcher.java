package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/** Retains the ordinary biome reads and sampler weights, replacing only the private RGB conversion. */
public final class SkyColorSamplePatcher {
    private static final String BIOME = "net/minecraft/world/level/biome/Biome";
    private static final String MANAGER = BIOME + "Manager";
    private static final String HOLDER = "net/minecraft/core/Holder";
    private static final String VECTOR = "net/minecraft/world/phys/Vec3";

    private SkyColorSamplePatcher() {}

    public static boolean patch(ClassNode target) {
        for (var method : target.methods) {
            if (!"m_194159_".equals(method.name) || !("(L" + MANAGER + ";III)L" + VECTOR + ";").equals(method.desc)
                    || (method.access & (ACC_PRIVATE | ACC_STATIC)) != (ACC_PRIVATE | ACC_STATIC)) continue;
            var body = BytecodeInstructions.of(method);
            if (body.code().length != 10 || !body.matches(0, List.of(
                    local(ALOAD, 0), local(ILOAD, 1), local(ILOAD, 2), local(ILOAD, 3),
                    member(INVOKEVIRTUAL, MANAGER, "m_204210_", "(III)L" + HOLDER + ";"),
                    member(INVOKEINTERFACE, HOLDER, "m_203334_", "()Ljava/lang/Object;"),
                    n -> n instanceof TypeInsnNode t && t.getOpcode() == CHECKCAST && BIOME.equals(t.desc),
                    member(INVOKEVIRTUAL, BIOME, "m_47463_", "()I"),
                    member(INVOKESTATIC, VECTOR, "m_82501_", "(I)L" + VECTOR + ";"),
                    opcode(ARETURN)))) return false;
            MethodInsnNode color = (MethodInsnNode) body.code()[8];
            color.owner = "io/github/stannummc/stannum/worldgen/SkyColorVectors";
            color.name = "fromRgb";
            return true;
        }
        return false;
    }

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode local && local.getOpcode() == opcode && local.var == slot;
    }
}
