package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class RibAnimationPatcher {
    static final String MODEL = "fuzs.mutantmonsters.client.model.MutantSkeletonModel";
    private static final String ROOT = "fuzs/mutantmonsters/";
    private static final String ANIMATOR = ROOT + "client/animation/Animator";
    private static final String TRANSFORM = ROOT + "client/animation/Transform";
    private static final String PART = "Lnet/minecraft/client/model/geom/ModelPart;";
    private static final String POOL = "io/github/stannummc/stannum/compat/RibTransforms";
    private static final String DESC = "L" + POOL + ";";
    private static final String OWNER = POOL + "$Owner";
    private static final String ENTRY = POOL + "$Entry";
    private static final String START = "stannum$activateRibs";
    private static final String RESET = "stannum$clearRibs";
    private static final String FIELD = "stannum$ribTransforms";
    private static final String FUNCTION = "Ljava/util/function/Function;";

    private RibAnimationPatcher() {}

    static boolean compatible(BytecodeProbe probe) {
        return model(probe.findClass(MODEL), false)
                && animator(probe.findClass(ANIMATOR.replace('/', '.')), false)
                && transform(probe.findClass(TRANSFORM.replace('/', '.')), false);
    }

    static boolean model(ClassNode node, boolean apply) {
        var attack = method(node, "animateConstrict", "()V");
        if (!original(attack, "faeb041c767f2ac2267ba1ae")
                || !original(method(node, "<init>", "(" + PART + PART + ")V"), "129451c63c825034d47278c8")
                || !original(method(node, "setupAnim", "(L" + ROOT + "world/entity/mutant/MutantSkeleton;FFFFF)V"),
                "ec3be4a28dc89bcb94457ec4")
                || node.fields.stream().noneMatch(f -> f.name.equals("animator") && f.desc.equals("L" + ANIMATOR + ";")
                && f.access == (ACC_PRIVATE | ACC_FINAL))) return false;
        if (!apply) return true;
        var enter = new MethodNode();
        var skip = new Label();
        exact(enter, 0, node.name, skip);
        enter.visitMethodInsn(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem", "isOnRenderThread", "()Z", false);
        enter.visitJumpInsn(IFEQ, skip);
        enter.visitVarInsn(ALOAD, 0);
        enter.visitFieldInsn(GETFIELD, node.name, "animator", "L" + ANIMATOR + ";");
        enter.visitTypeInsn(INSTANCEOF, OWNER);
        enter.visitJumpInsn(IFEQ, skip);
        enter.visitVarInsn(ALOAD, 0);
        enter.visitFieldInsn(GETFIELD, node.name, "animator", "L" + ANIMATOR + ";");
        enter.visitTypeInsn(CHECKCAST, OWNER);
        enter.visitMethodInsn(INVOKEINTERFACE, OWNER, START, "()V", true);
        enter.visitLabel(skip);
        attack.instructions.insert(enter.instructions);
        return true;
    }

    static boolean animator(ClassNode node, boolean apply) {
        String getDesc = "(" + PART + ")L" + TRANSFORM + ";";
        var get = method(node, "getTransform", getDesc);
        var update = method(node, "update", "(L" + ROOT + "animation/AnimatedEntity;F)V");
        if (!original(get, "941492331c5ad8c3dc2d801a") || !original(update, "56bfd15efabbd68e7c7135bb")
                || !original(method(node, "<init>", "()V"), "43bddba8c3634819dfc8809e")
                || !original(method(node, "lambda$getTransform$0", getDesc), "4350839073416012486df8b6")
                || !original(method(node, "rotate", "(" + PART + "FFF)V"), "d6c716449330fd61e2279adb")
                || !original(method(node, "move", "(" + PART + "FFF)V"), "df12e396ead438d781d8adc9")
                || !original(method(node, "endPhase", "(Z)V"), "e2753da50490d7bae0de3a61")
                || node.interfaces.contains(OWNER) || method(node, START, "()V") != null
                || node.fields.stream().anyMatch(f -> f.name.equals(FIELD))) return false;
        if (!apply) return true;
        node.interfaces.add(OWNER);
        node.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, FIELD, DESC, null, null));
        var start = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, START, "()V", null, null);
        start.visitVarInsn(ALOAD, 0);
        load(start);
        start.visitMethodInsn(INVOKESTATIC, POOL, "activate", "(" + DESC + ")" + DESC, false);
        start.visitFieldInsn(PUTFIELD, ANIMATOR, FIELD, DESC);
        start.visitInsn(RETURN);
        start.visitMaxs(2, 1);
        node.methods.add(start);
        var clear = new MethodNode();
        load(clear);
        clear.visitMethodInsn(INVOKESTATIC, POOL, "cleared", "(" + DESC + ")V", false);
        update.instructions.insertBefore(of(update).code()[21], clear.instructions);
        var select = new MethodNode();
        load(select);
        select.visitMethodInsn(INVOKESTATIC, POOL, "choose", "(" + FUNCTION + DESC + ")" + FUNCTION, false);
        get.instructions.insert(of(get).code()[3], select.instructions);
        get.maxStack++;
        return true;
    }

    private static void load(MethodNode method) {
        method.visitVarInsn(ALOAD, 0);
        method.visitFieldInsn(GETFIELD, ANIMATOR, FIELD, DESC);
    }

    static boolean transform(ClassNode node, boolean apply) {
        if (!original(method(node, "<init>", "()V"), "18976907f9bea5a7456b1cb3")
                || !original(method(node, "getRotation", "()Lorg/joml/Vector3f;"), "6fa5139dc90ec385f824194a")
                || !original(method(node, "getOffset", "()Lorg/joml/Vector3f;"), "9439b4aed6c76c1d5d730f6f")
                || !original(method(node, "rotate", "(" + PART + "F)V"), "cfe816de2d1c1db81a351633")
                || !original(method(node, "offset", "(" + PART + "F)V"), "88d26fbcad0962ba30bb4812")
                || node.interfaces.contains(ENTRY) || method(node, RESET, "()V") != null) return false;
        if (!apply) return true;
        node.interfaces.add(ENTRY);
        var reset = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, RESET, "()V", null, null);
        for (String name : new String[]{"getRotation", "getOffset"}) {
            reset.visitVarInsn(ALOAD, 0);
            reset.visitMethodInsn(INVOKEVIRTUAL, node.name, name, "()Lorg/joml/Vector3f;", false);
            reset.visitMethodInsn(INVOKEVIRTUAL, "org/joml/Vector3f", "zero", "()Lorg/joml/Vector3f;", false);
            reset.visitInsn(POP);
        }
        reset.visitInsn(RETURN);
        reset.visitMaxs(1, 1);
        node.methods.add(reset);
        return true;
    }
}
