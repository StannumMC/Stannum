package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class RenderProgramWork {
    private static final String LIST = "com/google/common/collect/ImmutableList";
    private static final String SLOT = "Ljava/lang/ThreadLocal;";
    private static final String ORIGINAL = "stannum$originalLodSlot";

    private RenderProgramWork() {}

    static MixinModule uniforms(String modId) {
        var target = new RenderTarget("net.irisshaders.iris.gl.program.ProgramUniforms", RenderProgramWork::uniforms);
        return MixinModule.forMod(modId + "_uniforms", "oculus", "Shader uniforms", modId)
                .anchors(target.owner())
                .patch("UniformListMixin", "stannum.uniformListAccess", target::matches, target::patch)
                .build();
    }

    private static Runnable uniforms(ClassNode node) {
        var update = method(node, "updateStage", "(L" + LIST + ";)V",
                "42a21741e7d1340e987defe561885bce685fcecf9ba8eefef71821abb0c8d970");
        var remove = method(node, "removeListeners", "()V",
                "70cc97371c6f183279679bd9198e2840163ae2aacbb5e61eac4067ec95df0ae4");
        if (update == null && remove == null) return null;
        return () -> {
            if (update != null) indexLoop(node, update, false);
            if (remove != null) indexLoop(node, remove, true);
        };
    }

    private static void indexLoop(ClassNode node, MethodNode method, boolean reset) {
        var code = BytecodeInstructions.of(method).code();
        var out = new InsnList();
        if (reset) {
            // Clear active first, then snapshot the list reference before any reentrant callback.
            for (int i = 0; i < 4; i++) out.add(code[i].clone(null));
            out.add(new VarInsnNode(ASTORE, 1));
        }
        var next = new LabelNode();
        var end = new LabelNode();
        out.add(new InsnNode(ICONST_0));
        out.add(new VarInsnNode(ISTORE, 2));
        out.add(next);
        out.add(new FrameNode(F_FULL, 3, new Object[]{node.name, LIST, INTEGER}, 0, null));
        out.add(new VarInsnNode(ILOAD, 2));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, LIST, "size", "()I", false));
        out.add(new JumpInsnNode(IF_ICMPGE, end));
        out.add(new VarInsnNode(ALOAD, 1));
        out.add(new VarInsnNode(ILOAD, 2));
        out.add(new MethodInsnNode(INVOKEVIRTUAL, LIST, "get", "(I)Ljava/lang/Object;", false));
        out.add(code[reset ? 11 : 8].clone(null)); // cast to the original notifier or uniform
        if (reset) out.add(new InsnNode(ACONST_NULL));
        out.add(code[reset ? 15 : 11].clone(null));
        out.add(new IincInsnNode(2, 1));
        out.add(new JumpInsnNode(GOTO, next));
        out.add(end);
        out.add(new FrameNode(F_SAME, 0, null, 0, null));
        out.add(new InsnNode(RETURN));
        method.instructions = out;
        method.localVariables = null;
        method.maxStack = 2;
        method.maxLocals = 3;
    }

    static MixinModule animation() {
        var target = new RenderTarget("traben.entity_model_features.utils.EMFLODHandler", RenderProgramWork::animation);
        return MixinModule.forMod("emf_lod", "emf", "EMF animation LOD", "entity_model_features")
                .anchors(target.owner())
                .patch("AnimationLodSlotMixin", "stannum.animationLodSlot", p ->
                        p.hasClass("traben.entity_texture_features.ETFApi")
                                && p.methodCallsOnce("traben.entity_model_features.models.animation.state.EMFEntityRenderState",
                                "activate", "(Z)V", target.owner(), "setNullLodFrameSkipping", "()V")
                                && target.matches(p), target::patch)
                .build();
    }

    private static Runnable animation(ClassNode node) {
        if (node.fields.stream().anyMatch(f -> ORIGINAL.equals(f.name))
                || node.fields.stream().noneMatch(f -> "lodFrameSkipping".equals(f.name) && SLOT.equals(f.desc)
                && (f.access & (ACC_PRIVATE | ACC_STATIC)) == (ACC_PRIVATE | ACC_STATIC))) return null;
        var reset = method(node, "setNullLodFrameSkipping", "()V",
                "208f323028950595542f693e7d64db9c29da8f8c88e525dca64f1416701df3b3");
        var init = node.methods.stream().filter(m -> "<clinit>".equals(m.name) && "()V".equals(m.desc)).findFirst().orElse(null);
        if (reset == null || init == null || !init.tryCatchBlocks.isEmpty()) return null;
        var code = BytecodeInstructions.of(init).code();
        if (code.length != 10 || !(code[4] instanceof InvokeDynamicInsnNode lambda)
                || !BytecodeInstructions.LAMBDA_METAFACTORY.equals(lambda.bsm)
                || !lambda.desc.equals("()Ljava/util/function/Supplier;") || lambda.bsmArgs.length != 3
                || !(lambda.bsmArgs[1] instanceof Handle supplier) || supplier.getTag() != H_INVOKESTATIC
                || !node.name.equals(supplier.getOwner()) || !supplier.getDesc().equals("()Ljava/lang/Boolean;")
                || method(node, supplier.getName(), supplier.getDesc(),
                "bcd61b4952800069bd15c012654c9c4f80d861605dfb1a7f692f9e2f3cbdd5a6") == null
                || !member(INVOKESTATIC, "java/lang/ThreadLocal", "withInitial",
                "(Ljava/util/function/Supplier;)" + SLOT).test(code[5])
                || !member(PUTSTATIC, node.name, "lodFrameSkipping", SLOT).test(code[6])) return null;
        return () -> {
            // The upstream field is replaceable. Only the verified pure-null slot may retain an entry.
            node.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_FINAL | ACC_SYNTHETIC, ORIGINAL, SLOT, null, null));
            init.instructions.insertBefore(code[6], new InsnNode(DUP));
            init.instructions.insertBefore(code[6], new FieldInsnNode(PUTSTATIC, node.name, ORIGINAL, SLOT));
            var remove = BytecodeInstructions.of(reset).code()[1];
            reset.instructions.insertBefore(remove, new FieldInsnNode(GETSTATIC, node.name, ORIGINAL, SLOT));
            reset.instructions.set(remove, new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/AnimationLodSlot", "reset", "(" + SLOT + SLOT + ")V", false));
            reset.maxStack = 2;
        };
    }
}
