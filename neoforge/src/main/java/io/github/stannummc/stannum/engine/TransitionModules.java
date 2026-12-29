package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.RenderTarget.method;
import static org.objectweb.asm.Opcodes.*;

final class TransitionModules {
    private static final String ROOT = "software.bernie.geckolib.";
    private static final String ANIMATION = ROOT + "animation.";
    private static final String QUEUED = "software/bernie/geckolib/animation/AnimationProcessor$QueuedAnimation";
    private static final String SNAPSHOT = "Lsoftware/bernie/geckolib/animation/state/BoneSnapshot;";
    private static final String STEP = "journeymap/client/render/draw/DrawEntityStep";
    private static final String PASS = "journeymap/client/render/draw/DrawStep$Pass";
    private static final String POINT = "Ljava/awt/geom/Point2D$Double;";
    private static final String ARGS = "(" + POINT + "Ljava/awt/geom/Point2D;D";
    private static final String PROJECT = "stannum$offscreenPoint";

    private TransitionModules() {}

    static MixinModule gecko() {
        var controller = new RenderTarget(ANIMATION + "AnimationController", TransitionModules::transition);
        return MixinModule.forMod("geckolib_transition", "geckolib", "GeckoLib animation transitions", "geckolib")
                .anchors(controller.owner())
                .optInPatch("TransitionBoneNamesMixin", "stannum.transitionBoneNames",
                        p -> controller.matches(p) && accessors(p), controller::patch)
                .build();
    }

    private static boolean accessors(BytecodeProbe p) {
        var queued = p.findClass(QUEUED.replace('/', '.'));
        var animation = p.findClass(ANIMATION + "Animation");
        var track = p.findClass(ANIMATION + "keyframe.BoneAnimation");
        var snapshot = p.findClass(ANIMATION + "state.BoneSnapshot");
        var bone = p.findClass(ROOT + "cache.object.GeoBone");
        return queued != null && animation != null && track != null && snapshot != null && bone != null
                && (track.access & ACC_FINAL) != 0
                && method(queued, "animation", "()Lsoftware/bernie/geckolib/animation/Animation;",
                "dd3ebb6d8da8fe3e1efd86eab39d9392803864a2d6a3abec57a26430c7335c2e") != null
                && method(animation, "boneAnimations", "()[Lsoftware/bernie/geckolib/animation/keyframe/BoneAnimation;",
                "7a5b7f3962f27fe7a2a47be20d1fa247d25bee4518c2905a64c298ee245a2dc9") != null
                && method(track, "boneName", "()Ljava/lang/String;",
                "c929e8adbda6451a1e292f00cbc3b8b9a32244108adfad4711cec06443e8929b") != null
                && method(snapshot, "copy", "(" + SNAPSHOT + ")" + SNAPSHOT,
                "e4c4f2c7ae5ea9904acb98c0b7b2d22b5714f24f58a7862b4e520610ee6e5351") != null
                && method(snapshot, "getBone", "()Lsoftware/bernie/geckolib/cache/object/GeoBone;",
                "3da76fd2a260247496b97180d70e257af01e8c3e2f77e916e227b6863b351f19") != null
                && method(bone, "getName", "()Ljava/lang/String;",
                "129fbff61f395a035996cd7da306e48d7f2906a45a006fe869542a72063ff01b") != null;
    }

    private static Runnable transition(ClassNode node) {
        var method = method(node, "saveSnapshotsForAnimation", "(L" + QUEUED + ";Ljava/util/Map;)V",
                "a17dfec7975709cea627ab86b4bd8eb26bf28662f3be90118caa12bd29f0a77a");
        if (method == null) return null;
        return () -> {
            var original = new LabelNode();
            var code = new InsnList();
            code.add(new VarInsnNode(ALOAD, 1));
            code.add(new VarInsnNode(ALOAD, 2));
            code.add(new VarInsnNode(ALOAD, 0));
            code.add(new FieldInsnNode(GETFIELD, node.name, "boneSnapshots", "Ljava/util/Map;"));
            code.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/TransitionBoneNames",
                    "save", "(L" + QUEUED + ";Ljava/util/Map;Ljava/util/Map;)Z", false));
            code.add(new JumpInsnNode(IFEQ, original));
            code.add(new InsnNode(RETURN));
            code.add(original);
            code.add(RenderTarget.frame(method, node.name, QUEUED, "java/util/Map"));
            method.instructions.insert(code);
        };
    }

    static MixinModule journeyMap() {
        var minimap = new RenderTarget("journeymap.client.ui.minimap.MiniMap", TransitionModules::draw);
        return MixinModule.forMod("journeymap_tooltip", "journeymap", "JourneyMap tooltip projection", "journeymap")
                .anchors(minimap.owner())
                .optInPatch("TooltipProjectionMixin", "stannum.minimapTooltipPoint",
                        p -> minimap.matches(p) && tooltip(p), minimap::patch)
                .build();
    }

    private static boolean tooltip(BytecodeProbe p) {
        var draw = p.findClass(STEP.replace('/', '.'));
        var pass = p.findClass(PASS.replace('/', '.'));
        String params = "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/renderer/MultiBufferSource;L"
                + PASS + ";Ljava/awt/geom/Point2D;Ljourneymap/client/render/map/Renderer;D";
        return draw != null && pass != null && method(pass, "<clinit>", "()V",
                "a71d3fef9ff16b0c5789114c2c937d51c56704dac266b7a63fe7d6c917e74e7a") != null
                && method(draw, "drawOffscreen", params + ")V",
                "809d6739969e93612c7fa809c638a736ebb467a4ff6a4c4ad9466b8e41053b31") != null
                && method(draw, "drawOffscreen", params + "Z)V",
                "2f90cae99339e4e79f5dd083d3ab39472bcd22ea3838190123dd71fb10c2efd5") != null;
    }

    private static Runnable draw(ClassNode node) {
        var draw = method(node, "drawOnMapEntities",
                "(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/renderer/MultiBufferSource;D)V",
                "aa27535fc13adc8f0f2fab4390b3a3a563ffdc1da5a23c16cc413db8a86bccad");
        var frame = method(node, "getPointOnFrame", ARGS + ")" + POINT,
                "e531813a0f0ef5d987910b39c3a68433e6ff25dd07fbba644fb0a5baa8c70b89");
        if (draw == null || frame == null || node.methods.stream().anyMatch(m -> m.name.equals(PROJECT))) return null;
        return () -> {
            var call = (MethodInsnNode) BytecodeInstructions.of(draw).code()[87];
            var project = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, PROJECT, ARGS + "L" + PASS + ";L" + STEP + ";)" + POINT, null, null);
            var out = project.instructions;
            var original = new LabelNode();
            out.add(new VarInsnNode(ALOAD, 5));
            out.add(new FieldInsnNode(GETSTATIC, PASS, "Tooltip", "L" + PASS + ";"));
            out.add(new JumpInsnNode(IF_ACMPNE, original));
            var types = new String[]{node.name, "java/awt/geom/Point2D$Double", "java/awt/geom/Point2D$Double", STEP};
            int index = 0;
            for (int slot : new int[]{0, 1, 2, 6}) {
                out.add(new VarInsnNode(ALOAD, slot));
                out.add(new JumpInsnNode(IFNULL, original));
                out.add(new VarInsnNode(ALOAD, slot));
                out.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
                out.add(new LdcInsnNode(Type.getObjectType(types[index++])));
                out.add(new JumpInsnNode(IF_ACMPNE, original));
            }
            var geometry = BytecodeInstructions.of(frame).code();
            for (int i = 0; i < 4; i++) out.add(geometry[i].clone(null));
            out.add(new JumpInsnNode(IF_ACMPNE, original));
            out.add(new VarInsnNode(ALOAD, 1));
            out.add(new InsnNode(ARETURN));
            out.add(original);
            out.add(new FrameNode(F_SAME, 0, null, 0, null));
            out.add(new VarInsnNode(ALOAD, 0));
            out.add(new VarInsnNode(ALOAD, 1));
            out.add(new VarInsnNode(ALOAD, 2));
            out.add(new VarInsnNode(DLOAD, 3));
            out.add(call.clone(null));
            out.add(new InsnNode(ARETURN));
            project.maxStack = 5;
            project.maxLocals = 7;
            node.methods.add(project);
            draw.instructions.insertBefore(call, new VarInsnNode(ALOAD, 8));
            draw.instructions.insertBefore(call, new VarInsnNode(ALOAD, 13));
            call.name = PROJECT;
            call.desc = project.desc;
            draw.maxStack = Math.max(7, draw.maxStack);
        };
    }
}
