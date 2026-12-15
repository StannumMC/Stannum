package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import java.util.List;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodNode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

/** Coalesces identical barriers only on the final pass's direct path into Program.use(). */
public final class FinalPassBarrierPatcher {
    public static final String TARGET = "net.irisshaders.iris.pipeline.FinalPassRenderer";
    private static final String OWNER = TARGET.replace('.', '/');
    private static final String PASS = "L" + OWNER + "$Pass;";
    private static final String PROGRAM = "net/irisshaders/iris/gl/program/Program";
    private static final String GL = "net/irisshaders/iris/gl/IrisRenderSystem";
    private static final int MASK = 8232;

    public static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(PROGRAM.replace('/', '.'), "use", "()V", m ->
                m.name.equals("use") && BytecodeInstructions.of(m).matches(0, List.of(
                        n -> isInt(n, MASK), member(INVOKESTATIC, GL, "memoryBarrier", "(I)V")))) != null
                && probe.resolveMethod(TARGET, "renderFinalPass", "()V", m -> site(m) >= 0) != null;
    }

    public static boolean patch(ClassNode target) {
        for (MethodNode m : target.methods) {
            int i = site(m);
            if (i < 0) continue;
            var code = BytecodeInstructions.of(m).code();
            m.instructions.remove(code[i]);
            m.instructions.remove(code[i + 1]);
            m.instructions.insert(code[i + 6], code[i + 1]);
            m.instructions.insert(code[i + 6], code[i]);
            return true;
        }
        return false;
    }

    private static int site(MethodNode m) {
        if (!m.name.equals("renderFinalPass") || !m.desc.equals("()V")) return -1;
        var body = BytecodeInstructions.of(m);
        var code = body.code();
        for (int i = 0; i + 6 < code.length; i++) {
            if (!isInt(code[i], MASK) || !body.matches(i, List.of(
                    n -> isInt(n, MASK), member(INVOKESTATIC, GL, "memoryBarrier", "(I)V"),
                    variable(ALOAD, 0), member(GETFIELD, OWNER, "finalPass", PASS),
                    member(GETFIELD, OWNER + "$Pass", "mipmappedBuffers", "Lcom/google/common/collect/ImmutableSet;"),
                    member(INVOKEVIRTUAL, "com/google/common/collect/ImmutableSet", "isEmpty", "()Z"),
                    opcode(IFNE)))) continue;
            Integer use = body.labels().get(((JumpInsnNode) code[i + 6]).label);
            if (use != null && body.matches(use, List.of(variable(ALOAD, 0),
                    member(GETFIELD, OWNER, "finalPass", PASS),
                    member(GETFIELD, OWNER + "$Pass", "program", "L" + PROGRAM + ";"),
                    member(INVOKEVIRTUAL, PROGRAM, "use", "()V")))) return i;
        }
        return -1;
    }
}
