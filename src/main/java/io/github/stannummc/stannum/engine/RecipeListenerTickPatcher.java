package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class RecipeListenerTickPatcher {
    static final String TARGET = "com.illusivesoulworks.polymorph.common.PolymorphCommonEvents";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String SERVER = "net/minecraft/server/MinecraftServer";
    private static final String TICKER = "com/illusivesoulworks/polymorph/common/util/BlockEntityTicker";
    private static final String METHOD = "levelTick";
    private static final String DESC = "(L" + LEVEL + ";)V";

    private RecipeListenerTickPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(TARGET, METHOD, DESC, RecipeListenerTickPatcher::matchesBody) != null;
    }

    static boolean patch(ClassNode target) {
        for (MethodNode method : target.methods) {
            if (!METHOD.equals(method.name) || !DESC.equals(method.desc) || !matchesBody(method)) continue;
            var code = BytecodeInstructions.of(method).code();
            LabelNode done = ((JumpInsnNode) code[9]).label;
            LabelNode tick = new LabelNode();
            int server = method.maxLocals++;
            InsnList check = new InsnList();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, LEVEL, "m_7654_", "()L" + SERVER + ";", false));
            check.add(new VarInsnNode(ASTORE, server));
            check.add(new VarInsnNode(ALOAD, server));
            check.add(new JumpInsnNode(IFNULL, tick));
            check.add(new VarInsnNode(ALOAD, server));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, SERVER, "m_129783_",
                    "()Lnet/minecraft/server/level/ServerLevel;", false));
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new JumpInsnNode(IF_ACMPNE, done));
            check.add(tick);
            method.instructions.insertBefore(code[10], check);
            return true;
        }
        return false;
    }

    private static boolean matchesBody(MethodNode method) {
        if ((method.access & ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) return false;
        var body = BytecodeInstructions.of(method);
        var code = body.code();
        var level = variable(ALOAD, 0);
        return code.length == 12
                && body.matches(0, List.of(level, member(INVOKEVIRTUAL, LEVEL, "m_5776_", "()Z"), opcode(IFNE)))
                && body.matches(3, List.of(level, member(INVOKEVIRTUAL, LEVEL, "m_46467_", "()J"),
                        node -> node instanceof LdcInsnNode value && Long.valueOf(5).equals(value.cst),
                        opcode(LREM), opcode(LCONST_0), opcode(LCMP), opcode(IFNE)))
                && member(INVOKESTATIC, TICKER, "tick", "()V").test(code[10]) && code[11].getOpcode() == RETURN
                && body.jumpsTo(2, 11) && body.jumpsTo(9, 11);
    }
}
