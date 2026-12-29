package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static org.objectweb.asm.Opcodes.*;

final class KeyframeModules {
    private static final String ROOT = "dev.kosmx.playerAnim.";
    private static final String MATH = "io/github/stannummc/stannum/compat/KeyframeMath";
    private static final String FRAME = "Ldev/kosmx/playerAnim/core/data/KeyframeAnimation$KeyFrame;";
    private static final String INVOKE = "stannum$keyframeEase";

    private KeyframeModules() {}

    static MixinModule module() {
        var axes = new RenderTarget(ROOT + "api.layered.KeyframeAnimationPlayer$Axis", KeyframeModules::ease);
        var math = new RenderTarget(ROOT + "core.util.MathHelper", KeyframeModules::radians);
        return MixinModule.forMod("playeranimator_keys", "playeranimator", "Player Animator keyframes", "playeranimator")
                .anchors(axes.owner(), math.owner())
                .optInPatch("FlatKeyframeMixin", "stannum.flatKeyframes", p -> axes.matches(p)
                        && MixinModules.matchesBody(p, ROOT + "core.util.Ease", "<clinit>,invoke",
                        "99847356d85a77635356ffb10055d9fb5e07a1b8d9ee9fde7ef4b157c300b615")
                        && MixinModules.matchesBody(p, ROOT + "core.data.KeyframeAnimation$KeyFrame", "<init>",
                        "899d9de7dd107f3f62cc608236477f4a4c02900301b0dd6e04f004a0ad7995c2"), axes::patch)
                .optInPatch("AngleRemainderMixin", "stannum.keyframeRemainder", math::matches, math::patch)
                .build();
    }

    private static Runnable radians(ClassNode node) {
        var wrap = RenderTarget.method(node, "clampToRadian", "(F)F",
                "d24a16a40d5b762b58764ef6c6cf9fb2d4bf2c4c8fb569fb06f3de5d7cb4e4a9");
        if (wrap == null) return null;
        for (var op : wrap.instructions) if (op.getOpcode() == DREM) {
            return () -> wrap.instructions.set(op, new MethodInsnNode(INVOKESTATIC, MATH, "remainder", "(DD)D", false));
        }
        return null;
    }

    private static Runnable ease(ClassNode node) {
        var axis = RenderTarget.method(node, "getValueFromKeyframes", "(" + FRAME + FRAME + ")F",
                "32d959b5a2833eb91d754d5d779b3253f1cb1ac3e4f6c5687d6ed86b77464110");
        if (axis == null || node.methods.stream().anyMatch(m -> m.name.equals(INVOKE))) return null;
        return () -> {
            var code = BytecodeInstructions.of(axis).code();
            var call = (MethodInsnNode) code[80];
            var guard = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, INVOKE,
                    "(L" + call.owner + ";FLjava/lang/Float;FF)F", null, null);
            var out = guard.instructions;
            var original = new LabelNode();
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new VarInsnNode(FLOAD, 1));
            out.add(new VarInsnNode(ALOAD, 2));
            out.add(new VarInsnNode(FLOAD, 3));
            out.add(new VarInsnNode(FLOAD, 4));
            out.add(new MethodInsnNode(INVOKESTATIC, MATH, "flat", "(Ljava/lang/Enum;FLjava/lang/Float;FF)Z", false));
            out.add(new JumpInsnNode(IFEQ, original));
            out.add(new InsnNode(FCONST_0));
            out.add(new InsnNode(FRETURN));
            out.add(original);
            out.add(new FrameNode(F_SAME, 0, null, 0, null));
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new VarInsnNode(FLOAD, 1));
            out.add(new VarInsnNode(ALOAD, 2));
            out.add(call.clone(null));
            out.add(new InsnNode(FRETURN));
            guard.maxStack = guard.maxLocals = 5;
            node.methods.add(guard);
            for (int i = 81; i <= 84; i++) axis.instructions.insertBefore(call, code[i].clone(null));
            axis.instructions.set(call, new MethodInsnNode(INVOKESTATIC, node.name, INVOKE, guard.desc, false));
            axis.maxStack = Math.max(5, axis.maxStack);
        };
    }
}
