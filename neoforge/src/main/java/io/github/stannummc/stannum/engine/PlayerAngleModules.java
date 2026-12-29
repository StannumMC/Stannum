package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class PlayerAngleModules {
    private static final String ROOT = "dev.tr7zw.notenoughanimations.";
    private static final String MATH = ROOT + "util.AnimationUtil";
    private static final String PART = ROOT + "versionless.animations.BodyPart";
    private static final String ANGLES = "io/github/stannummc/stannum/compat/PlayerAngles";

    private PlayerAngleModules() {}

    static MixinModule module() {
        var update = new RenderTarget(ROOT + "logic.PlayerTransformer", PlayerAngleModules::angles);
        var parts = new RenderTarget(ROOT + "logic.AnimationProvider", PlayerAngleModules::parts);
        return MixinModule.forMod("nea_interpolation", "notenoughanimations", "Not Enough Animations", "notenoughanimations")
                .anchors(update.owner(), parts.owner())
                .optInPatch("PlayerAngleMixin", "stannum.playerAngles", p -> update.matches(p)
                        && MixinModules.matchesBody(p, MATH, "interpolateRotation,wrapDegrees,lerpAngle",
                        "eeca85f51d578a51f25f1f81dc376c46c54afef796f7da6bfbb5a21219d18dc6"), update::patch)
                .optInPatch("BodyPartValuesMixin", "stannum.bodyPartValues", p -> {
                    var part = p.findClass(PART);
                    return part != null && method(part, "<clinit>", "()V",
                            "33957b9c843f1dce148198e7e9e028bce1d89f9a2cea22b8e700416a364af189") != null
                            && method(part, "values", "()[L" + PART.replace('.', '/') + ";",
                            "f04b204834de619eb5ae8384f93135788b7baa65a1a139c0590ecbee29efd611") != null
                            && parts.matches(p);
                }, parts::patch)
                .build();
    }

    private static Runnable parts(ClassNode node) {
        var apply = method(node, "applyAnimations", "(Lnet/minecraft/client/player/AbstractClientPlayer;"
                + "Lnet/minecraft/client/model/PlayerModel;FF)V",
                "552f8a2c6decce89885376a7ab6dae20158b9e1909f4fc24ff19e774a3f937c5");
        if (apply == null) return null;
        return () -> {
            var copy = RenderLocals.expanded(node, apply);
            int slot = copy.maxLocals++;
            RenderLocals.append(copy, 4, 120, slot, "[L" + PART.replace('.', '/') + ";");
            var code = BytecodeInstructions.of(copy).code();
            copy.instructions.insertBefore(code[4], new InsnNode(DUP));
            copy.instructions.insertBefore(code[4], new VarInsnNode(ASTORE, slot));
            copy.instructions.set(code[95], new VarInsnNode(ALOAD, slot));
            node.methods.set(node.methods.indexOf(apply), copy);
        };
    }

    private static Runnable angles(ClassNode node) {
        var interpolate = method(node, "interpolate", "(Lnet/minecraft/client/model/geom/ModelPart;[FIFZFF)V",
                "7a04917b6737cd26b34e7e1c8e43c871e52672a5671c99d797d98f69e3a4226a");
        if (interpolate == null || node.methods.stream().anyMatch(m -> m.name.startsWith("stannum$angle$"))) return null;
        return () -> {
            for (String name : new String[]{"lerpAngle", "interpolateRotation"}) {
                var guarded = guarded(name);
                node.methods.add(guarded);
                for (var op : interpolate.instructions) {
                    if (op instanceof MethodInsnNode call && name.equals(call.name)
                            && MATH.replace('.', '/').equals(call.owner) && guarded.desc.equals(call.desc)) {
                        call.owner = node.name;
                        call.name = guarded.name;
                    }
                }
            }
        };
    }

    private static MethodNode guarded(String name) {
        var m = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, "stannum$angle$" + name, "(FFF)F", null, null);
        var fallback = new LabelNode();
        for (int i : name.equals("lerpAngle") ? new int[]{0, 1, 2} : new int[]{2, 0, 1}) {
            m.instructions.add(new VarInsnNode(FLOAD, i));
        }
        m.instructions.add(new MethodInsnNode(INVOKESTATIC, ANGLES, "normal", "(FFF)Z", false));
        m.instructions.add(new JumpInsnNode(IFEQ, fallback));
        for (String owner : new String[]{ANGLES, MATH.replace('.', '/')}) {
            if (!owner.equals(ANGLES)) {
                m.instructions.add(fallback);
                m.instructions.add(new FrameNode(F_SAME, 0, null, 0, null));
            }
            for (int i = 0; i < 3; i++) m.instructions.add(new VarInsnNode(FLOAD, i));
            m.instructions.add(new MethodInsnNode(INVOKESTATIC, owner, name, m.desc, false));
            m.instructions.add(new InsnNode(FRETURN));
        }
        m.maxStack = m.maxLocals = 3;
        return m;
    }
}
