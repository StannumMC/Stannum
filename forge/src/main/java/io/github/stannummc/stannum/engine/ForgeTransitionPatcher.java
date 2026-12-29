package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ForgeTransitionPatcher {
    static final String CONTROLLER = "software.bernie.geckolib.core.animation.AnimationController";
    private static final String CORE = "software/bernie/geckolib/core/";
    private static final String QUEUED = CORE + "animation/AnimationProcessor$QueuedAnimation";
    private static final String SNAPSHOT = CORE + "state/BoneSnapshot";
    private static final String TRACK = CORE + "keyframe/BoneAnimation";
    private static final String ARGS = "(L" + QUEUED + ";Ljava/util/Map;";

    private ForgeTransitionPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!edit(p.findClass(CONTROLLER), false)) return false;
        var tracks = p.findClass(TRACK);
        var snapshot = p.findClass(SNAPSHOT);
        return tracks != null && (tracks.access & ACC_FINAL) != 0
                && original(method(tracks, "boneName", "()Ljava/lang/String;"), "8f7de9a5c671643156a55405")
                && original(method(p.findClass(QUEUED), "animation", "()L" + CORE + "animation/Animation;"),
                "831000e1d6183f8ae3e380a2")
                && original(method(p.findClass(CORE + "animation/Animation"), "boneAnimations", "()[L" + TRACK + ";"),
                "26336901b279f6c794740ab5")
                && original(method(snapshot, "copy", "(L" + SNAPSHOT + ";)L" + SNAPSHOT + ";"), "86680a3b2a39d9643aa54cc9")
                && original(method(snapshot, "getBone", "()L" + CORE + "animatable/model/CoreGeoBone;"), "bd7143aca3d0c715199ec707")
                && original(method(p.findClass("software.bernie.geckolib.cache.object.GeoBone"), "getName",
                "()Ljava/lang/String;"), "5eed237dd40add8fb5d2252a");
    }

    static boolean edit(ClassNode node, boolean apply) {
        var m = method(node, "saveSnapshotsForAnimation", ARGS + ")V");
        if (!original(m, "3ac07d95f8487cfef49c739f")) return false;
        if (!apply) return true;
        var fast = new MethodNode();
        var fallback = new Label();
        fast.visitVarInsn(ALOAD, 1);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitFieldInsn(GETFIELD, node.name, "boneSnapshots", "Ljava/util/Map;");
        fast.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/ForgeTransitionTracks", "save",
                ARGS + "Ljava/util/Map;)Z", false);
        fast.visitJumpInsn(IFEQ, fallback);
        fast.visitInsn(RETURN);
        fast.visitLabel(fallback);
        m.instructions.insert(fast.instructions);
        return true;
    }
}
