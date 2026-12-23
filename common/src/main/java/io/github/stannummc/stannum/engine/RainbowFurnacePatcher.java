package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class RainbowFurnacePatcher {
    static final String TARGET = "ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase";
    private static final String RAINBOW = "ironfurnaces/tileentity/furnaces/BlockMillionFurnaceTile";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String CHUNK = "net/minecraft/world/level/chunk/LevelChunk";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String ENTITY = "Lnet/minecraft/world/level/block/entity/BlockEntity;";
    private static final String DESC = "(L" + LEVEL + ";" + POS + "Lnet/minecraft/world/level/block/state/BlockState;L"
            + TARGET.replace('.', '/') + ";)V";
    private static final List<java.util.function.Predicate<org.objectweb.asm.tree.AbstractInsnNode>> LINK_LOOKUP = List.of(
            variable(ALOAD, 0), variable(ALOAD, 16), variable(ILOAD, 17),
            member(INVOKEINTERFACE, "java/util/List", "get", "(I)Ljava/lang/Object;"),
            node -> node instanceof TypeInsnNode type && type.getOpcode() == CHECKCAST
                    && "net/minecraft/core/BlockPos".equals(type.desc));

    private RainbowFurnacePatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, "tick", DESC, method -> linkedLookup(BytecodeInstructions.of(method)) >= 0) != null;
    }

    static boolean patch(ClassNode target) {
        for (var method : target.methods) {
            if (!"tick".equals(method.name) || !DESC.equals(method.desc)) continue;
            return patchTick(method);
        }
        return false;
    }

    private static boolean patchTick(MethodNode method) {
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        int start = linkedLookup(body);
        if (start < 0) return false;
        for (int i = start; i < start + 8; i++) method.instructions.remove(code[i]);
        method.instructions.set(code[start + 13], new MethodInsnNode(INVOKESTATIC,
                "io/github/stannummc/stannum/compat/LoadedFurnaceLookup", "get", "(L" + LEVEL + ";" + POS + ")" + ENTITY, false));
        moveRainbowLists(method, body);
        return true;
    }

    private static int linkedLookup(BytecodeInstructions body) {
        var code = body.code();
        int index = -1;
        for (int i = 0; i < code.length; i++) {
            if (!body.matches(i, LINK_LOOKUP)
                    || !body.matches(i + 5, List.of(member(INVOKEVIRTUAL, LEVEL, "m_46745_", "(" + POS + ")L" + CHUNK + ";"),
                            opcode(ICONST_1), member(INVOKEVIRTUAL, CHUNK, "m_62913_", "(Z)V")))
                    || !body.matches(i + 8, LINK_LOOKUP)
                    || !body.matches(i + 13, List.of(member(INVOKEVIRTUAL, LEVEL, "m_7702_", "(" + POS + ")" + ENTITY),
                            variable(ASTORE, 18)))) continue;
            int boundary = body.boundaries().nextSetBit(i + 1);
            if (index >= 0 || (boundary >= 0 && boundary < i + 15)) return -1;
            index = i;
        }
        return index;
    }

    private static void moveRainbowLists(MethodNode method, BytecodeInstructions body) {
        var code = body.code();
        int first = 9;
        int end = first + 40;
        if (!body.matches(first - 2, List.of(opcode(ICONST_0), variable(ISTORE, 4)))) return;
        for (int i = 0; i < 10; i++) {
            if (!body.matches(first + i * 4, List.of(
                    node -> node instanceof TypeInsnNode type && type.getOpcode() == NEW && "java/util/ArrayList".equals(type.desc),
                    opcode(DUP), member(INVOKESPECIAL, "java/util/ArrayList", "<init>", "()V"), variable(ASTORE, 5 + i)))) return;
        }
        if (!body.matches(end, List.of(variable(ALOAD, 3), node -> node instanceof TypeInsnNode type
                        && type.getOpcode() == INSTANCEOF && RAINBOW.equals(type.desc), opcode(IFEQ)))
                || !body.matches(end + 3, List.of(variable(ALOAD, 3), node -> node instanceof TypeInsnNode type
                        && type.getOpcode() == CHECKCAST && RAINBOW.equals(type.desc), variable(ASTORE, 15)))) return;
        int boundary = body.boundaries().nextSetBit(first + 1);
        if (boundary >= 0 && boundary < end + 3) return;
        InsnList init = new InsnList();
        for (int i = first; i < end; i++) {
            method.instructions.remove(code[i]);
            init.add(code[i]);
        }
        method.instructions.insert(code[end + 5], init);
    }
}
