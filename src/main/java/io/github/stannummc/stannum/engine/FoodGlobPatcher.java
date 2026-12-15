package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class FoodGlobPatcher {
    static final String TARGET = "com.cazsius.solcarrot.SOLCarrotConfig";
    private static final String METHOD = "matchesAnyPattern";
    private static final String DESC = "(Ljava/lang/String;Ljava/util/Collection;)Z";

    private FoodGlobPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, METHOD, DESC, FoodGlobPatcher::matchesBody) != null;
    }

    static boolean patch(ClassNode target) {
        for (var method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc) || !matchesBody(method)) continue;
            method.instructions.clear();
            if (method.localVariables != null) method.localVariables.clear();
            method.instructions.add(new VarInsnNode(ALOAD, 0));
            method.instructions.add(new VarInsnNode(ALOAD, 1));
            method.instructions.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/FoodGlobMatcher",
                    "matches", DESC, false));
            method.instructions.add(new InsnNode(IRETURN));
            return true;
        }
        return false;
    }

    private static boolean matchesBody(MethodNode method) {
        if ((method.access & (ACC_PRIVATE | ACC_STATIC)) != (ACC_PRIVATE | ACC_STATIC)
                || !method.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        if (code.length != 66) return false;
        boolean split = false, quote = false, append = false, matches = false;
        for (int i = 0; i < code.length; i++) {
            split |= body.matches(i, List.of(node -> node instanceof LdcInsnNode ldc && "\\*".equals(ldc.cst),
                    opcode(ICONST_M1), member(INVOKEVIRTUAL, "java/lang/String", "split", "(Ljava/lang/String;I)[Ljava/lang/String;")));
            quote |= member(INVOKESTATIC, "java/util/regex/Pattern", "quote", "(Ljava/lang/String;)Ljava/lang/String;").test(code[i]);
            append |= body.matches(i, List.of(node -> node instanceof LdcInsnNode ldc && ".*".equals(ldc.cst),
                    member(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;")));
            matches |= member(INVOKESTATIC, "java/util/regex/Pattern", "matches", "(Ljava/lang/String;Ljava/lang/CharSequence;)Z").test(code[i]);
        }
        return split && quote && append && matches;
    }
}
