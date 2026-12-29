package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.ItemTagPatcher.MUGGING;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class MuggingNearestPatcher {
    private static final String HOOK = "io/github/stannummc/stannum/compat/TargetSelection";
    private static final String MARKER = HOOK + "$PointDistance";
    private static final String ENTITY = "Lnet/minecraft/world/entity/Entity;";
    private static final String LEVEL = "Lnet/minecraft/world/level/LevelAccessor;";
    private static final String STREAM = "java/util/stream/Stream";
    private static final String[] FACTORIES = {
            "3f0c6bb2a6c78cf5911e54f3", "551a668af9ae0b02400bc46f", null, "0025e79e1e17aa37e8b13a82",
            "7e5903bd43fea9031a19843c", "2de2c604c6ed33b88dd7ee85", "e40f8c17c833937ac73298b9"
    };

    private MuggingNearestPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        var node = p.findClass(MUGGING);
        if (!select(node, false) || !point(p.findClass("net.minecraft.world.entity.Entity"), false)) return false;
        if (helper(node) != null) return true;
        for (int i = 0; i < FACTORIES.length; i++) {
            if (FACTORIES[i] == null) continue;
            var factory = p.findClass(MUGGING + "$" + (i + 1));
            if (!original(method(factory, "compareDistOf", "(DDD)Ljava/util/Comparator;"), FACTORIES[i])
                    || !original(method(factory, "lambda$compareDistOf$0", "(DDD" + ENTITY + ")D"),
                    "6a5051d6ab1b3a20c7f57873")) return false;
        }
        return true;
    }

    static boolean point(ClassNode node, boolean apply) {
        if (!original(method(node, "m_20275_", "(DDD)D"), "a2734892874b5963229ae40a")
                || node.interfaces.contains(MARKER)) return false;
        // Some access transformers remove final from all three getters. The consumer
        // also checks their declaring class for every concrete entity type.
        if (!TargetSelectionPatcher.coordinates(node)
                && !(original(method(node, "m_20185_", "()D"), "8a22d016772b7e6a8e818df4")
                && original(method(node, "m_20186_", "()D"), "bee8fa3943c01a6a2f6b0eaf")
                && original(method(node, "m_20189_", "()D"), "c230a9b743a4f461965edecb"))) return false;
        if (apply) node.interfaces.add(MARKER);
        return true;
    }

    private static MethodNode helper(ClassNode node) {
        return method(node, "findEntityInWorldRange", "(" + LEVEL + "Ljava/lang/Class;DDDD)" + ENTITY);
    }

    static boolean select(ClassNode node, boolean apply) {
        var m = helper(node);
        boolean old = m == null;
        if (old) {
            m = method(node, "execute", "(Lnet/minecraftforge/eventbus/api/Event;" + LEVEL + "DDD" + ENTITY + ")V");
            // Include the two verified F26-A bodies if the tag getter patch was applied first.
            if (!original(m, "035878adc7813d67fab1c848", "3fe8d279d2f137507732122d",
                    "33b3f239edf644df419d6c47", "22d7d17b6047deaf4546becf")) return false;
        } else if (!original(m, "ce4292ff528b4cacb2c41b06")
                || !original(method(node, "lambda$findEntityInWorldRange$5", "(DDD" + ENTITY + ")D"),
                "7061504459fceb11a033c582")) return false;

        var code = of(m).code();
        var sorts = new ArrayList<Integer>();
        int gap = old ? 8 : 6;
        for (int i = gap; i + 1 < code.length; i++) {
            if (member(INVOKEINTERFACE, STREAM, "sorted", "(Ljava/util/Comparator;)L" + STREAM + ";").test(code[i])
                    && member(INVOKEINTERFACE, "java/util/List", "stream", "()L" + STREAM + ";").test(code[i - gap])
                    && member(INVOKEINTERFACE, STREAM, "findFirst", "()Ljava/util/Optional;").test(code[i + 1])) sorts.add(i);
        }
        if (sorts.size() != (old ? 6 : 1)) return false;
        if (!apply) return true;
        int slot = m.maxLocals++;
        for (int i : sorts) {
            var capture = new MethodNode();
            capture.visitInsn(DUP);
            capture.visitVarInsn(ASTORE, slot);
            m.instructions.insertBefore(code[i - gap], capture.instructions);
            var pick = new MethodNode();
            pick.visitVarInsn(ALOAD, slot);
            pick.visitMethodInsn(INVOKESTATIC, HOOK, "nearest",
                    "(L" + STREAM + ";Ljava/util/Comparator;Ljava/util/List;)Ljava/util/Optional;", false);
            m.instructions.insertBefore(code[i], pick.instructions);
            m.instructions.remove(code[i]);
            m.instructions.remove(code[i + 1]);
        }
        m.maxStack++;
        return true;
    }
}
