package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class DebugTextModules {
    private static final String BASE = "me.cominixo.betterf3.modules.Misc";
    private DebugTextModules() {}

    static MixinModule module() {
        var left = new RenderTarget(BASE + "LeftModule", node -> adapt(node, true));
        var right = new RenderTarget(BASE + "RightModule", node -> adapt(node, false));
        return MixinModule.forMod("betterf3_lines", "betterf3", "BetterF3 debug lines", "betterf3")
                .anchors(left.owner(), right.owner())
                .patch("DebugLineFlagsMixin", "stannum.debugLineFlags", left::matches, left::patch)
                .patch("DebugLinePositionMixin", "stannum.debugLinePosition", right::matches, right::patch)
                .build();
    }

    private static Runnable adapt(ClassNode owner, boolean left) {
        if (!RenderWorkModules.body(owner, "update", left
                ? "6c236481a5d4fd43b0bf37ea39d7ef8a3167b793bc8e57c0517d99d2dbe2f1c1"
                : "566ff4cb67cfcc4279a6ef2b6b24d2e19f4ff15b6ce9fe8519f6f984351851fc")) return null;
        for (var method : owner.methods) {
            if (!method.name.equals("update") || !method.desc.equals("(Ljava/util/List;)V")) continue;
            return () -> {
                var copy = RenderLocals.expanded(owner, method);
                var code = BytecodeInstructions.of(copy).code();
                if (left) {
                    copy.instructions.remove(code[30]);
                    copy.instructions.set(code[31], new MethodInsnNode(INVOKESTATIC,
                            "io/github/stannummc/stannum/compat/DebugLineFlags", "flags", "(Ljava/lang/String;)I", false));
                    copy.instructions.set(code[32], new VarInsnNode(ISTORE, 5));
                    useFlag(copy, code[52], (JumpInsnNode) code[61], ICONST_1);
                    useFlag(copy, code[66], (JumpInsnNode) code[73], ICONST_2);
                    for (var op : copy.instructions) {
                        if (op instanceof FrameNode frame && frame.local.size() > 5) frame.local.set(5, INTEGER);
                    }
                    if (copy.localVariables != null) {
                        for (var v : copy.localVariables) if (v.index == 5) v.desc = "I";
                    }
                } else {
                    // Only the snapshot is searched. Repeated values must still use the first equal index.
                    RenderLocals.append(copy, 67, 112, 8, INTEGER);
                    for (int i = 74; i <= 77; i++) {
                        copy.instructions.remove(code[i]);
                        copy.instructions.insertBefore(code[64], code[i]);
                    }
                }
                owner.methods.set(owner.methods.indexOf(method), copy);
            };
        }
        return null;
    }

    private static void useFlag(MethodNode method, AbstractInsnNode start, JumpInsnNode end, int bit) {
        var code = method.instructions;
        code.insertBefore(start, new VarInsnNode(ILOAD, 5));
        code.insertBefore(start, new InsnNode(bit));
        code.insertBefore(start, new InsnNode(IAND));
        while (start != end) {
            var next = start.getNext();
            code.remove(start);
            start = next;
        }
    }
}
