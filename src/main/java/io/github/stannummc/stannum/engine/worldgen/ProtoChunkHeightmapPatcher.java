package io.github.stannummc.stannum.engine.worldgen;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

public final class ProtoChunkHeightmapPatcher {
    static final String TARGET = "net.minecraft.world.level.chunk.ProtoChunk";
    private static final String BLOCK = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String DESC = "(Lnet/minecraft/core/BlockPos;" + BLOCK + "Z)" + BLOCK;
    private static final String TYPE = "net/minecraft/world/level/levelgen/Heightmap$Types";
    private static final String CURSOR = "io/github/stannummc/stannum/worldgen/HeightmapTypeCursor";

    public static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, "m_6978_", DESC, m -> loops(m).size() == 2) != null;
    }

    /** Both loops must consume only hasNext/next on the local iterator and return to the same header. */
    private static List<Integer> loops(MethodNode m) {
        var b = BytecodeInstructions.of(m);
        var code = b.code();
        var found = new ArrayList<Integer>(2);
        for (int i = 0; i + 7 < code.length; i++) {
            if (!member(INVOKEVIRTUAL, "java/util/EnumSet", "iterator", "()Ljava/util/Iterator;").test(code[i])) continue;
            if (!(code[i + 1] instanceof VarInsnNode slot) || slot.getOpcode() != ASTORE
                    || !b.matches(i + 2, List.of(variable(ALOAD, slot.var),
                        member(INVOKEINTERFACE, "java/util/Iterator", "hasNext", "()Z"), opcode(IFEQ)))
                    || !b.matches(i + 5, List.of(variable(ALOAD, slot.var),
                        member(INVOKEINTERFACE, "java/util/Iterator", "next", "()Ljava/lang/Object;"),
                        n -> n instanceof TypeInsnNode cast && n.getOpcode() == CHECKCAST && cast.desc.equals(TYPE)))) return List.of();
            int end = b.labels().get(((JumpInsnNode) code[i + 4]).label);
            if (end <= i + 7 || end > code.length || !b.jumpsTo(end - 1, i + 2)
                    || code[end - 1].getOpcode() != GOTO) return List.of();
            for (int j = i + 8; j < end; j++)
                if (code[j] instanceof VarInsnNode use && use.var == slot.var) return List.of();
            found.add(i);
        }
        return found;
    }

    public static boolean patch(ClassNode target) {
        for (var m : target.methods) {
            if (!m.name.equals("m_6978_") || !m.desc.equals(DESC)) continue;
            var sites = loops(m);
            if (sites.size() != 2) return false;
            var code = BytecodeInstructions.of(m).code();
            for (int i : sites) {
                int slot = ((VarInsnNode)code[i + 1]).var;
                m.instructions.set(code[i], new MethodInsnNode(INVOKESTATIC, CURSOR, "snapshot",
                        "(Ljava/util/EnumSet;)L" + CURSOR + ";", false));
                m.instructions.remove(code[i + 3]);
                ((JumpInsnNode)code[i + 4]).setOpcode(IFNULL);
                var step = new InsnList();
                step.add(new InsnNode(DUP));
                step.add(new FieldInsnNode(GETFIELD, CURSOR, "next", "L" + CURSOR + ";"));
                step.add(new VarInsnNode(ASTORE, slot));
                step.add(new FieldInsnNode(GETFIELD, CURSOR, "value", "L" + TYPE + ";"));
                m.instructions.insertBefore(code[i + 6], step);
                m.instructions.remove(code[i + 6]);
                m.instructions.remove(code[i + 7]);
            }
            return true;
        }
        return false;
    }
}
