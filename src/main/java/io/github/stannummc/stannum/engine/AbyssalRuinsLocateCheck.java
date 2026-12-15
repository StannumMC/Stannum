package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class AbyssalRuinsLocateCheck {
    static final String STRUCTURE = "com.github.alexmodguy.alexscaves.server.level.structure.AbyssalRuinsStructure";
    private static final String BASE = "net/minecraft/world/level/levelgen/structure/Structure";
    private static final String CONTEXT = BASE + "$GenerationContext";
    private static final String STUB = BASE + "$GenerationStub";
    private static final String GENERATOR = "net/minecraft/world/level/chunk/ChunkGenerator";
    private static final String CHUNK = "net/minecraft/world/level/ChunkPos";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String FIND = "(L" + CONTEXT + ";)Ljava/util/Optional;";

    private AbyssalRuinsLocateCheck() {}

    static boolean matches(BytecodeProbe probe) {
        String check = "net.minecraft.world.level.levelgen.structure.StructureCheck";
        return probe.methodCallsOnce(check, "m_226755_", "(L" + CHUNK + ";L" + BASE + ";)Z", BASE, "m_262864_", FIND)
                && probe.methodCallsOnce(BASE, "m_262828_", "(L" + STUB + ";L" + CONTEXT + ";)Z",
                "net/minecraft/world/level/biome/BiomeSource", "m_203407_",
                "(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;")
                && probe.resolveMethod(STRUCTURE, "m_214086_", FIND, method -> {
                    if (!"m_214086_".equals(method.name)) return false;
                    var body = BytecodeInstructions.of(method);
                    for (int i = 0; i < body.code().length; i++) {
                        if (!body.matches(i, List.of(
                                node -> node instanceof TypeInsnNode type && node.getOpcode() == NEW && POS.equals(type.desc),
                                opcode(DUP),
                                variable(ALOAD, 1), member(INVOKEVIRTUAL, CONTEXT, "f_226628_", "()L" + CHUNK + ";"),
                                member(INVOKEVIRTUAL, CHUNK, "m_45604_", "()I"),
                                variable(ALOAD, 1), member(INVOKEVIRTUAL, CONTEXT, "f_226622_", "()L" + GENERATOR + ";"),
                                member(INVOKEVIRTUAL, GENERATOR, "m_142062_", "()I"),
                                node -> BytecodeInstructions.isInt(node, 15), opcode(IADD),
                                variable(ALOAD, 1), member(INVOKEVIRTUAL, CONTEXT, "f_226628_", "()L" + CHUNK + ";"),
                                member(INVOKEVIRTUAL, CHUNK, "m_45605_", "()I"),
                                member(INVOKESPECIAL, POS, "<init>", "(III)V"), opcode(ASTORE)))) continue;
                        int position = ((VarInsnNode) body.code()[i + 14]).var;
                        int allocations = 0, stubs = 0, positionStores = 0;
                        boolean stubUsesPosition = false;
                        for (int j = 0; j < body.code().length; j++) {
                            var node = body.code()[j];
                            if (node instanceof TypeInsnNode type && node.getOpcode() == NEW) {
                                if (POS.equals(type.desc)) allocations++;
                                if (STUB.equals(type.desc)) {
                                    stubs++;
                                    stubUsesPosition = body.matches(j + 1, List.of(opcode(DUP), variable(ALOAD, position)));
                                }
                            }
                            if (node instanceof VarInsnNode store && node.getOpcode() == ASTORE && store.var == position) {
                                positionStores++;
                            }
                        }
                        return allocations == 1 && stubs == 1 && positionStores == 1 && stubUsesPosition;
                    }
                    return false;
                }) != null;
    }
}
