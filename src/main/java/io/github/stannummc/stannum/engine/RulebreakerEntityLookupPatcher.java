package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.compat.RulebreakerEntityLookup;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class RulebreakerEntityLookupPatcher {
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String MIRROR = "com.yongye.tacztest.util.StarsClientMirror";
    private static final String BOSS = "com.yongye.tacztest.util.BossWatch";
    private static final String HELPER = RulebreakerEntityLookup.class.getName().replace('.', '/');

    static boolean matchesMirror(BytecodeProbe probe) {
        return probe.resolveMethod(MIRROR, "value", "(L" + ENTITY + ";)Ljava/lang/Float;",
                method -> findLookup(method, false) >= 0) != null;
    }

    static boolean matchesBoss(BytecodeProbe probe) {
        return probe.resolveMethod(BOSS, "protects", "(L" + ENTITY + ";)Z",
                method -> findLookup(method, true) >= 0) != null;
    }

    static boolean patch(ClassNode target) {
        boolean boss = BOSS.replace('.', '/').equals(target.name);
        if (!boss && !MIRROR.replace('.', '/').equals(target.name)) return false;
        String descriptor = "(L" + ENTITY + ";)" + (boss ? "Z" : "Ljava/lang/Float;");
        for (MethodNode method : target.methods) {
            if (!(boss ? "protects" : "value").equals(method.name) || !descriptor.equals(method.desc)) continue;
            int i = findLookup(method, boss);
            if (i < 0) return false;
            var code = of(method).code();
            method.instructions.remove(code[i + 1]);
            method.instructions.set(code[i + 2], new MethodInsnNode(INVOKESTATIC, HELPER,
                    boss ? "contains" : "get", boss ? "(Ljava/util/Set;I)Z" : "(Ljava/util/Map;I)Ljava/lang/Object;", false));
            return true;
        }
        return false;
    }

    private static int findLookup(MethodNode method, boolean boss) {
        var body = of(method);
        var sequence = List.of(member(INVOKEVIRTUAL, ENTITY, "m_19879_", "()I"),
                member(INVOKESTATIC, "java/lang/Integer", "valueOf", "(I)Ljava/lang/Integer;"),
                member(INVOKEINTERFACE, boss ? "java/util/Set" : "java/util/Map", boss ? "contains" : "get",
                        boss ? "(Ljava/lang/Object;)Z" : "(Ljava/lang/Object;)Ljava/lang/Object;"));
        int match = -1;
        for (int i = 0; i <= body.code().length - sequence.size(); i++) {
            if (body.matches(i, sequence)) {
                if (match >= 0) return -1;
                match = i;
            }
        }
        return match;
    }
}
