package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

public final class TerrainDrawCommandsPatcher {
    static final String TARGET = "me.jellysquid.mods.sodium.client.render.chunk.DefaultChunkRenderer";
    private static final String BASE = "me/jellysquid/mods/sodium/client/";
    private static final String BATCH = BASE + "gl/device/MultiDrawBatch";
    private static final String SECTION = BASE + "render/chunk/data/SectionRenderDataUnsafe";
    private static final String DESC = "(L" + BATCH + ";JII)V";
    public static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, "addDrawCommands", DESC, TerrainDrawCommandsPatcher::isOriginal) != null;
    }

    public static boolean patch(ClassNode target) {
        for (MethodNode m : target.methods) {
            if (!isOriginal(m)) continue;
            m.instructions.clear();
            if (m.localVariables != null) m.localVariables.clear();
            m.instructions.add(new VarInsnNode(ALOAD, 0));
            m.instructions.add(new VarInsnNode(LLOAD, 1));
            m.instructions.add(new VarInsnNode(ILOAD, 3));
            m.instructions.add(new VarInsnNode(ILOAD, 4));
            m.instructions.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/embeddium/TerrainDrawCommands",
                    "append", DESC, false));
            m.instructions.add(new InsnNode(RETURN));
            return true;
        }
        return false;
    }

    private static boolean isOriginal(MethodNode m) {
        if (!m.name.equals("addDrawCommands") || !m.desc.equals(DESC) || (m.access & ACC_STATIC) == 0
                || (m.tryCatchBlocks != null && !m.tryCatchBlocks.isEmpty())) return false;
        var b = BytecodeInstructions.of(m);
        var header = List.of(variable(ALOAD, 0), member(GETFIELD, BATCH, "pBaseVertex", "J"), variable(LSTORE, 5),
                variable(ALOAD, 0), member(GETFIELD, BATCH, "pElementCount", "J"), variable(LSTORE, 7),
                variable(ALOAD, 0), member(GETFIELD, BATCH, "pElementPointer", "J"), variable(LSTORE, 9),
                variable(ALOAD, 0), member(GETFIELD, BATCH, "size", "I"), variable(ISTORE, 11),
                opcode(ICONST_0), variable(ISTORE, 12));
        int test = header.size();
        int loop = test + 3;
        List<Predicate<AbstractInsnNode>> stores = new ArrayList<>();
        addStore(stores, 5, "getVertexOffset", false);
        addStore(stores, 7, "getElementCount", false);
        addStore(stores, 9, "getIndexOffset", true);
        stores.addAll(List.of(variable(ILOAD, 11), variable(ILOAD, 3), variable(ILOAD, 12), opcode(ISHR),
                opcode(ICONST_1), opcode(IAND), opcode(IADD), variable(ISTORE, 11),
                n -> n instanceof IincInsnNode inc && inc.var == 12 && inc.incr == 1, opcode(GOTO)));
        int end = loop + stores.size();
        return b.code().length == end + 4 && b.matches(0, header)
                && b.matches(test, List.of(variable(ILOAD, 12), member(GETSTATIC,
                        BASE + "model/quad/properties/ModelQuadFacing", "COUNT", "I"), opcode(IF_ICMPGE)))
                && b.jumpsTo(test + 2, end) && b.matches(loop, stores) && b.jumpsTo(end - 1, test)
                && b.matches(end, List.of(variable(ALOAD, 0), variable(ILOAD, 11),
                        member(PUTFIELD, BATCH, "size", "I"), opcode(RETURN)));
    }

    private static void addStore(List<Predicate<AbstractInsnNode>> code, int address, String getter, boolean pointer) {
        code.addAll(List.of(variable(LLOAD, address), variable(ILOAD, 11), opcode(pointer ? ICONST_3 : ICONST_2),
                opcode(ISHL), opcode(I2L), opcode(LADD), variable(LLOAD, 1), variable(ILOAD, 12),
                member(INVOKESTATIC, SECTION, getter, "(JI)I")));
        if (pointer) code.addAll(List.of(variable(ILOAD, 4), opcode(IAND), opcode(I2L)));
        code.add(member(INVOKESTATIC, "org/lwjgl/system/MemoryUtil", pointer ? "memPutAddress" : "memPutInt",
                pointer ? "(JJ)V" : "(JI)V"));
    }
}
