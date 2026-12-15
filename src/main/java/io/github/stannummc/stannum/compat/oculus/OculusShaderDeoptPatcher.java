package io.github.stannummc.stannum.compat.oculus;

import io.github.stannummc.stannum.compat.OptimizationWarnings;
import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

/**
 * ASM {@code postApply} patcher eliminating HotSpot C2 {@code unstable_if/none} deoptimization storms
 * in Oculus/Mekalus {@code ExtendedShader.apply()} ({@code m_173363_}) and
 * {@code ProgramUniforms.update()}.
 */
public final class OculusShaderDeoptPatcher {
    public static final String EXTENDED_SHADER_PROPERTY = "stannum.oculusExtendedShaderDeopt";
    public static final String PROGRAM_UNIFORMS_PROPERTY = "stannum.oculusProgramUniformsDeopt";

    public static final String EXTENDED_SHADER = "net.irisshaders.iris.pipeline.programs.ExtendedShader";
    public static final String PROGRAM_UNIFORMS = "net.irisshaders.iris.gl.program.ProgramUniforms";

    private static final String EXTENDED_INTERNAL = EXTENDED_SHADER.replace('.', '/');
    private static final String UNIFORMS_INTERNAL = PROGRAM_UNIFORMS.replace('.', '/');
    private static final String OVERRIDE_INTERNAL = "net/irisshaders/iris/gl/blending/BufferBlendOverride";
    private static final String OVERRIDE_ARRAY_DESC = "[L" + OVERRIDE_INTERNAL + ";";
    private static final String COMPAT_INTERNAL = "io/github/stannummc/stannum/compat/oculus/OculusShaderCompat";
    private static final String IMMUTABLE_LIST_DESC = "Lcom/google/common/collect/ImmutableList;";
    private static final String FRAME_COUNTER_INTERNAL =
            "net/irisshaders/iris/uniforms/SystemTimeUniforms$FrameCounter";
    private static final String SYSTEM_TIME_INTERNAL =
            "net/irisshaders/iris/uniforms/SystemTimeUniforms";

    private static final String OVERRIDES_ARRAY_FIELD = "stannum$overridesArray";
    private static final String UPDATE_TICK_FRAME_METHOD = "stannum$updateTickAndFrame";

    private OculusShaderDeoptPatcher() {}

    public static boolean matchesExtendedShader(BytecodeProbe probe) {
        return probe.hasField(EXTENDED_SHADER, "hasOverrides", "Z")
                && probe.hasField(EXTENDED_SHADER, "bufferBlendOverrides", "Ljava/util/List;")
                && probe.hasMethod("net.irisshaders.iris.gl.blending.BufferBlendOverride", "apply", "()V")
                && (probe.resolveMethod(EXTENDED_SHADER, "m_173363_", "()V",
                        method -> findBufferBlendOverridesBlock(method) >= 0) != null
                || probe.resolveMethod(EXTENDED_SHADER, "apply", "()V",
                        method -> findBufferBlendOverridesBlock(method) >= 0) != null);
    }

    public static boolean matchesProgramUniforms(BytecodeProbe probe) {
        return probe.hasField(PROGRAM_UNIFORMS, "lastTick", "J")
                && probe.hasField(PROGRAM_UNIFORMS, "lastFrame", "I")
                && probe.hasField(PROGRAM_UNIFORMS, "perTick", IMMUTABLE_LIST_DESC)
                && probe.hasField(PROGRAM_UNIFORMS, "perFrame", IMMUTABLE_LIST_DESC)
                && probe.hasMethod(PROGRAM_UNIFORMS, "getCurrentTick", "()J")
                && probe.hasMethod(PROGRAM_UNIFORMS, "updateStage", "(" + IMMUTABLE_LIST_DESC + ")V")
                && probe.resolveMethod(PROGRAM_UNIFORMS, "update", "()V",
                        method -> findUniformsTickFrameTail(method) >= 0) != null;
    }

    public static boolean patchExtendedShader(ClassNode target) {
        try {
            if (target == null
                    || !EXTENDED_INTERNAL.equals(target.name)
                    || !Boolean.parseBoolean(System.getProperty(EXTENDED_SHADER_PROPERTY, "true"))
                    || !hasField(target, OVERRIDES_ARRAY_FIELD, OVERRIDE_ARRAY_DESC)) {
                return false;
            }
            for (MethodNode method : target.methods) {
                if (!("m_173363_".equals(method.name) || "apply".equals(method.name)) || !"()V".equals(method.desc)) {
                    continue;
                }
                var body = BytecodeInstructions.of(method);
                int start = findBufferBlendOverridesBlock(body);
                if (start < 0) {
                    continue;
                }
                AbstractInsnNode[] code = body.code();
                InsnList replacement = new InsnList();
                replacement.add(new VarInsnNode(ALOAD, 0));
                replacement.add(new FieldInsnNode(GETFIELD, EXTENDED_INTERNAL, OVERRIDES_ARRAY_FIELD, OVERRIDE_ARRAY_DESC));
                replacement.add(new VarInsnNode(ALOAD, 0));
                replacement.add(new FieldInsnNode(GETFIELD, EXTENDED_INTERNAL, "bufferBlendOverrides", "Ljava/util/List;"));
                replacement.add(new MethodInsnNode(INVOKESTATIC, COMPAT_INTERNAL, "applyBufferBlendOverrides",
                        "(" + OVERRIDE_ARRAY_DESC + "Ljava/util/List;)V", false));
                replaceRange(method, code[start], code[start + 6], replacement);
                method.maxStack = Math.max(method.maxStack, 3);
                return true;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("oculus:ExtendedShaderDeoptPatcher",
                    target == null ? EXTENDED_SHADER : target.name, failure);
            return false;
        }
    }

    public static boolean patchProgramUniforms(ClassNode target) {
        try {
            if (target == null
                    || !UNIFORMS_INTERNAL.equals(target.name)
                    || !Boolean.parseBoolean(System.getProperty(PROGRAM_UNIFORMS_PROPERTY, "true"))
                    || !hasMethod(target, UPDATE_TICK_FRAME_METHOD, "(JI)V")) {
                return false;
            }
            for (MethodNode method : target.methods) {
                if (!"update".equals(method.name) || !"()V".equals(method.desc)) {
                    continue;
                }
                var body = BytecodeInstructions.of(method);
                int start = findUniformsTickFrameTail(body);
                if (start < 0) {
                    continue;
                }
                AbstractInsnNode[] code = body.code();
                InsnList replacement = new InsnList();
                replacement.add(new VarInsnNode(ALOAD, 0));
                replacement.add(new MethodInsnNode(INVOKESTATIC, UNIFORMS_INTERNAL, "getCurrentTick", "()J", false));
                replacement.add(new FieldInsnNode(GETSTATIC, SYSTEM_TIME_INTERNAL, "COUNTER",
                        "L" + FRAME_COUNTER_INTERNAL + ";"));
                replacement.add(new MethodInsnNode(INVOKEVIRTUAL, FRAME_COUNTER_INTERNAL, "getAsInt", "()I", false));
                replacement.add(new MethodInsnNode(INVOKEVIRTUAL, UNIFORMS_INTERNAL, UPDATE_TICK_FRAME_METHOD,
                        "(JI)V", false));
                // Keep the final RETURN instruction (code[start + 28]) intact.
                replaceRange(method, code[start], code[start + 27], replacement);
                method.maxStack = Math.max(method.maxStack, 4);
                return true;
            }
            return false;
        } catch (Throwable failure) {
            OptimizationWarnings.fallback("oculus:ProgramUniformsDeoptPatcher",
                    target == null ? PROGRAM_UNIFORMS : target.name, failure);
            return false;
        }
    }

    private static int findBufferBlendOverridesBlock(MethodNode method) {
        if (!("m_173363_".equals(method.name) || "apply".equals(method.name)) || !"()V".equals(method.desc)) {
            return -1;
        }
        return findBufferBlendOverridesBlock(BytecodeInstructions.of(method));
    }

    private static int findBufferBlendOverridesBlock(BytecodeInstructions body) {
        AbstractInsnNode[] code = body.code();
        int match = -1;
        for (int i = 0; i + 6 < code.length; i++) {
            if (!body.matches(i, List.of(
                    local(ALOAD, 0),
                    member(GETFIELD, EXTENDED_INTERNAL, "hasOverrides", "Z"),
                    opcode(IFEQ)))
                    || !body.jumpsTo(i + 2, i + 7)
                    || !body.matches(i + 3, List.of(
                    local(ALOAD, 0),
                    member(GETFIELD, EXTENDED_INTERNAL, "bufferBlendOverrides", "Ljava/util/List;"),
                    OculusShaderDeoptPatcher::isOverrideApplyConsumer,
                    member(INVOKEINTERFACE, "java/util/List", "forEach", "(Ljava/util/function/Consumer;)V")))) {
                continue;
            }
            if (match >= 0) {
                return -1;
            }
            match = i;
        }
        return match;
    }

    private static boolean isOverrideApplyConsumer(AbstractInsnNode node) {
        if (!(node instanceof InvokeDynamicInsnNode indy)
                || !"accept".equals(indy.name)
                || !"()Ljava/util/function/Consumer;".equals(indy.desc)
                || indy.bsmArgs == null) {
            return false;
        }
        for (Object arg : indy.bsmArgs) {
            if (arg instanceof Handle handle
                    && OVERRIDE_INTERNAL.equals(handle.getOwner())
                    && "apply".equals(handle.getName())
                    && "()V".equals(handle.getDesc())) {
                return true;
            }
        }
        return false;
    }

    private static int findUniformsTickFrameTail(MethodNode method) {
        if (!"update".equals(method.name) || !"()V".equals(method.desc)) {
            return -1;
        }
        return findUniformsTickFrameTail(BytecodeInstructions.of(method));
    }

    private static int findUniformsTickFrameTail(BytecodeInstructions body) {
        AbstractInsnNode[] code = body.code();
        if (code.length < 29) {
            return -1;
        }
        int start = code.length - 29;
        if (!(code[start + 1] instanceof VarInsnNode tickStore) || tickStore.getOpcode() != LSTORE
                || !(code[start + 16] instanceof VarInsnNode frameStore) || frameStore.getOpcode() != ISTORE) {
            return -1;
        }
        int tickSlot = tickStore.var;
        int frameSlot = frameStore.var;
        if (!body.matches(start, List.of(
                member(INVOKESTATIC, UNIFORMS_INTERNAL, "getCurrentTick", "()J"),
                local(LSTORE, tickSlot),
                local(ALOAD, 0),
                member(GETFIELD, UNIFORMS_INTERNAL, "lastTick", "J"),
                local(LLOAD, tickSlot),
                opcode(LCMP),
                opcode(IFEQ)))
                || !body.jumpsTo(start + 6, start + 14)
                || !body.matches(start + 7, List.of(
                local(ALOAD, 0),
                local(LLOAD, tickSlot),
                member(PUTFIELD, UNIFORMS_INTERNAL, "lastTick", "J"),
                local(ALOAD, 0),
                local(ALOAD, 0),
                member(GETFIELD, UNIFORMS_INTERNAL, "perTick", IMMUTABLE_LIST_DESC),
                member(INVOKEVIRTUAL, UNIFORMS_INTERNAL, "updateStage", "(" + IMMUTABLE_LIST_DESC + ")V")))
                || !body.matches(start + 14, List.of(
                member(GETSTATIC, SYSTEM_TIME_INTERNAL, "COUNTER", "L" + FRAME_COUNTER_INTERNAL + ";"),
                member(INVOKEVIRTUAL, FRAME_COUNTER_INTERNAL, "getAsInt", "()I"),
                local(ISTORE, frameSlot),
                local(ALOAD, 0),
                member(GETFIELD, UNIFORMS_INTERNAL, "lastFrame", "I"),
                local(ILOAD, frameSlot),
                opcode(IF_ICMPEQ)))
                || !body.jumpsTo(start + 20, start + 28)
                || !body.matches(start + 21, List.of(
                local(ALOAD, 0),
                local(ILOAD, frameSlot),
                member(PUTFIELD, UNIFORMS_INTERNAL, "lastFrame", "I"),
                local(ALOAD, 0),
                local(ALOAD, 0),
                member(GETFIELD, UNIFORMS_INTERNAL, "perFrame", IMMUTABLE_LIST_DESC),
                member(INVOKEVIRTUAL, UNIFORMS_INTERNAL, "updateStage", "(" + IMMUTABLE_LIST_DESC + ")V")))
                || !body.matches(start + 28, List.of(opcode(RETURN)))) {
            return -1;
        }
        return start;
    }

    private static void replaceRange(MethodNode method, AbstractInsnNode first, AbstractInsnNode last,
                                     InsnList replacement) {
        method.instructions.insertBefore(first, replacement);
        for (AbstractInsnNode node = first; ; ) {
            AbstractInsnNode next = node.getNext();
            if (node.getOpcode() >= 0 || node instanceof FrameNode) {
                method.instructions.remove(node);
            }
            if (node == last) {
                return;
            }
            node = next;
        }
    }

    private static boolean hasField(ClassNode node, String name, String desc) {
        if (node.fields == null) {
            return false;
        }
        for (FieldNode field : node.fields) {
            if (name.equals(field.name) && desc.equals(field.desc)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMethod(ClassNode node, String name, String desc) {
        if (node.methods == null) {
            return false;
        }
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return true;
            }
        }
        return false;
    }

    private static Predicate<AbstractInsnNode> local(int opcode, int slot) {
        return node -> node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }
}
