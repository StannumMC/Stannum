package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class ChampionHudProfilerPatcher {
    static final String TARGET = "top.theillusivec4.champions.client.util.MouseHelper";
    private static final String METHOD = "getMouseOverChampion";
    private static final String CLIENT = "net/minecraft/client/Minecraft";
    private static final String PROFILER = "net/minecraft/util/profiling/ProfilerFiller";
    private static final String DESC = "(L" + CLIENT + ";F)Ljava/util/Optional;";

    private ChampionHudProfilerPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, METHOD, DESC, method -> hitReturn(method) != null) != null;
    }

    static boolean patch(ClassNode target) {
        for (var method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc)) continue;
            var result = hitReturn(method);
            if (result == null) return false;
            var pop = new InsnList();
            pop.add(new VarInsnNode(ALOAD, 0));
            pop.add(new MethodInsnNode(INVOKEVIRTUAL, CLIENT, "m_91307_", "()L" + PROFILER + ";", false));
            pop.add(new MethodInsnNode(INVOKEINTERFACE, PROFILER, "m_7238_", "()V", true));
            method.instructions.insert(result, pop);
            method.maxStack++;
            return true;
        }
        return false;
    }

    private static MethodInsnNode hitReturn(MethodNode method) {
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var profiler = member(INVOKEVIRTUAL, CLIENT, "m_91307_", "()L" + PROFILER + ";");
        var hit = member(INVOKEVIRTUAL, "net/minecraftforge/common/util/LazyOptional",
                "map", "(Lnet/minecraftforge/common/util/NonNullFunction;)Ljava/util/Optional;");
        if (!body.matches(8, List.of(variable(ALOAD, 0), profiler,
                node -> node instanceof LdcInsnNode text && "mouse_champion".equals(text.cst),
                member(INVOKEINTERFACE, PROFILER, "m_6180_", "(Ljava/lang/String;)V")))) return null;
        for (int i = 12; i < code.length; i++) {
            if (body.matches(i, List.of(hit, opcode(ARETURN)))
                    && body.matches(i + 2, List.of(variable(ALOAD, 0), profiler,
                    member(INVOKEINTERFACE, PROFILER, "m_7238_", "()V")))) {
                return (MethodInsnNode) code[i];
            }
        }
        return null;
    }
}
