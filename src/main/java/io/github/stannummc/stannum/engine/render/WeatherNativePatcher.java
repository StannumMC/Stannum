package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class WeatherNativePatcher {
    private static final String RANDOM = "net/minecraft/util/RandomSource";
    private static final String JAVA = "io/github/stannummc/stannum/compat/WeatherColumnRandom";
    private static final String NATIVE = "io/github/stannummc/stannum/natives/NativeWeather";
    private static final String COLUMNS = "L" + NATIVE + "$Columns;";
    private static final String SAMPLE = "(L" + RANDOM + ";" + COLUMNS + "II";

    private WeatherNativePatcher() {}

    record Loop(int start, int center, int radius) {}

    static boolean patch(MethodNode draw) {
        var body = BytecodeInstructions.of(draw);
        var code = body.code();
        Predicate<AbstractInsnNode> factory = member(INVOKESTATIC, JAVA, "forColumn", "(JL" + RANDOM + ";)L" + RANDOM + ";");
        for (int i = 21; i + 3 < code.length; i++) {
            if (!factory.test(code[i])) continue;
            int x = slot(code[i - 21], ILOAD);
            int z = slot(code[i - 12], ILOAD);
            int random = slot(code[i + 3], ASTORE);
            if (x < 0 || z < 0 || random < 0
                    || !body.matches(i - 21, seed(x, z))
                    || !body.matches(i, List.of(factory, opcode(DUP), opcode(ASTORE), variable(ASTORE, random)))) {
                return false;
            }
            Loop outer = loop(body, z, i);
            Loop inner = loop(body, x, i);
            if (outer == null || inner == null || outer.start >= inner.start || outer.radius != inner.radius) {
                return false;
            }

            List<MethodInsnNode> calls = new ArrayList<>(5);
            for (int j = i + 4; j + 1 < code.length; j++) {
                if (slot(code[j], ALOAD) == random && code[j + 1] instanceof MethodInsnNode call) {
                    calls.add(call);
                }
            }
            if (!isWeatherSequence(calls)) return false;

            int cache = draw.maxLocals++;
            InsnList open = new InsnList();
            open.add(new VarInsnNode(ILOAD, inner.center));
            open.add(new VarInsnNode(ILOAD, outer.center));
            open.add(new VarInsnNode(ILOAD, outer.radius));
            open.add(new MethodInsnNode(INVOKESTATIC, NATIVE, "columns", "(III)" + COLUMNS, false));
            open.add(new VarInsnNode(ASTORE, cache));
            draw.instructions.insertBefore(code[outer.start], open);

            for (int sample = 0; sample < calls.size(); sample++) {
                MethodInsnNode call = calls.get(sample);
                InsnList args = new InsnList();
                args.add(new VarInsnNode(ALOAD, cache));
                args.add(new VarInsnNode(ILOAD, x));
                args.add(new VarInsnNode(ILOAD, z));
                if (sample != 0) args.add(new InsnNode(ICONST_0 + sample - 1));
                draw.instructions.insertBefore(call, args);
                String name = sample == 0 ? "rain" : (sample & 1) == 1 ? "snowUniform" : "snowGaussian";
                draw.instructions.set(call, new MethodInsnNode(INVOKESTATIC, NATIVE, name,
                        SAMPLE + (sample == 0 ? ")F" : "I)D"), false));
            }
            return true;
        }
        return false;
    }

    private static Loop loop(BytecodeInstructions body, int column, int end) {
        var code = body.code();
        Loop found = null;
        for (int i = 0; i + 9 <= end; i++) {
            int center = slot(code[i], ILOAD);
            int radius = slot(code[i + 1], ILOAD);
            if (center < 0 || radius < 0 || !body.matches(i, List.of(variable(ILOAD, center),
                    variable(ILOAD, radius), opcode(ISUB), variable(ISTORE, column)))) continue;
            if (!body.matches(i + 4, List.of(variable(ILOAD, column), variable(ILOAD, center),
                    variable(ILOAD, radius), opcode(IADD), opcode(IF_ICMPGT)))) continue;
            if (found != null) return null;
            found = new Loop(i, center, radius);
        }
        return found;
    }

    private static boolean isWeatherSequence(List<MethodInsnNode> calls) {
        if (calls.size() != 5) return false;
        String[] methods = {"m_188501_", "m_188500_", "m_188583_", "m_188500_", "m_188583_"};
        for (int i = 0; i < calls.size(); i++) {
            if (!member(INVOKEINTERFACE, RANDOM, methods[i], i == 0 ? "()F" : "()D").test(calls.get(i))) return false;
        }
        return true;
    }

    private static List<Predicate<AbstractInsnNode>> seed(int x, int z) {
        return List.of(variable(ILOAD, x), variable(ILOAD, x), opcode(IMUL), n -> isInt(n, 3121), opcode(IMUL),
                variable(ILOAD, x), n -> isInt(n, 45_238_971), opcode(IMUL), opcode(IADD),
                variable(ILOAD, z), variable(ILOAD, z), opcode(IMUL), n -> isInt(n, 418_711), opcode(IMUL),
                variable(ILOAD, z), n -> isInt(n, 13_761), opcode(IMUL), opcode(IADD), opcode(IXOR), opcode(I2L));
    }

    private static int slot(AbstractInsnNode node, int opcode) {
        return node instanceof VarInsnNode variable && variable.getOpcode() == opcode ? variable.var : -1;
    }
}
