package io.github.stannummc.stannum.engine.worldgen;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

public final class FastNoiseColumnPatcher {
    public static final String TARGET =
            "com.bobmowzie.mowziesmobs.server.world.feature.structure.WroughtnautChamberStructure";
    private static final String GENERATOR = "net/minecraft/world/level/chunk/ChunkGenerator";
    private static final String HEIGHT = "Lnet/minecraft/world/level/LevelHeightAccessor;";
    private static final String STATE = "Lnet/minecraft/world/level/levelgen/RandomState;";
    private static final String COLUMN = "net/minecraft/world/level/NoiseColumn";
    private static final String METHOD = "tryWroughtChamber";
    private static final String DESC = "(L" + GENERATOR + ";" + HEIGHT + "III" + STATE
            + ")Lorg/apache/commons/lang3/tuple/Pair;";
    private static final String CACHE = "io/github/stannummc/stannum/worldgen/BaseNoiseColumns";
    private static final String CURSOR = "net/minecraft/core/BlockPos$MutableBlockPos";

    private FastNoiseColumnPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, METHOD, DESC, method -> callSites(method).size() == 2) != null;
    }

    public static boolean patch(ClassNode target) {
        for (MethodNode method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc)) continue;
            List<MethodInsnNode> sites = callSites(method);
            if (sites.size() != 2) return false;

            // Mixin's class writer recomputes frames for the invocation-local slot.
            int cache = method.maxLocals++;
            InsnList init = new InsnList();
            init.add(new VarInsnNode(ALOAD, 0));
            init.add(new MethodInsnNode(INVOKESTATIC, CACHE, "create",
                    "(L" + GENERATOR + ";)L" + CACHE + ";", false));
            init.add(new VarInsnNode(ASTORE, cache));
            method.instructions.insert(init);
            for (MethodInsnNode site : sites) {
                method.instructions.insertBefore(site, new VarInsnNode(ALOAD, cache));
                method.instructions.set(site, new MethodInsnNode(INVOKESTATIC, CACHE, "get",
                        "(L" + GENERATOR + ";II" + HEIGHT + STATE + "L" + CACHE + ";)L" + COLUMN + ";", false));
            }
            return true;
        }
        return false;
    }

    private static List<MethodInsnNode> callSites(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) return List.of();
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var query = member(INVOKEVIRTUAL, GENERATOR, "m_214184_", "(II" + HEIGHT + STATE + ")L" + COLUMN + ";");
        var readBlock = member(INVOKEVIRTUAL, COLUMN, "m_183556_", "(I)Lnet/minecraft/world/level/block/state/BlockState;");
        List<MethodInsnNode> sites = new ArrayList<>(2);
        for (int i = 0; i < code.length; i++) {
            if (code[i] instanceof VarInsnNode variable && variable.getOpcode() == ASTORE
                    && (variable.var == 0 || variable.var == 1 || variable.var == 5)) return List.of();
            // A cached column can only be sampled. A new consumer could retain or mutate it.
            if (variable(ALOAD, 12).test(code[i])
                    && !body.matches(i, List.of(variable(ALOAD, 12), opcode(ILOAD), readBlock))) return List.of();
            if (variable(ALOAD, 18).test(code[i])
                    && !body.matches(i, List.of(variable(ALOAD, 18), variable(ALOAD, 16),
                            member(INVOKEVIRTUAL, CURSOR, "m_123342_", "()I"), readBlock))) return List.of();
            if (!query.test(code[i])) continue;
            boolean grid = sites.isEmpty();
            boolean matched = grid
                    ? body.matches(i - 9, List.of(variable(ALOAD, 0),
                            variable(ILOAD, 2), variable(ILOAD, 9), opcode(IADD),
                            variable(ILOAD, 4), variable(ILOAD, 10), opcode(IADD),
                            variable(ALOAD, 1), variable(ALOAD, 5), query, variable(ASTORE, 12)))
                    : body.matches(i - 7, List.of(variable(ALOAD, 0),
                            variable(ALOAD, 16), member(INVOKEVIRTUAL, CURSOR, "m_123341_", "()I"),
                            variable(ALOAD, 16), member(INVOKEVIRTUAL, CURSOR, "m_123343_", "()I"),
                            variable(ALOAD, 1), variable(ALOAD, 5), query, variable(ASTORE, 18)));
            if (!matched) return List.of();
            sites.add((MethodInsnNode) code[i]);
        }
        return sites;
    }
}
