package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class JadeBatchPatcher {
    static final String OVERLAY = "snownee.jade.overlay.OverlayRenderer";
    private static final String HELPER = "snownee.jade.overlay.DisplayHelper";
    private static final String GUI = "Lnet/minecraft/client/gui/GuiGraphics;";
    private static final String BATCH = "io/github/stannummc/stannum/compat/JadeBatch";
    private static final String OBJECT = "L" + BATCH + ";";
    private static final String PAINTER = BATCH + "$Painter";
    private static final String DRAW = "stannum$gradient";
    private static final String ARGS = "(" + GUI + "FFFFII";

    private JadeBatchPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        return p.findClass("net.irisshaders.iris.Iris") == null && p.findClass("net.coderbot.iris.Iris") == null
                && p.findClass("net.optifine.Config") == null && p.findClass("net.optifine.shaders.Shaders") == null
                && helper(p.findClass(HELPER), false) && overlay(p.findClass(OVERLAY), false);
    }

    static boolean helper(ClassNode node, boolean apply) {
        var draw = method(node, "drawGradientRect", ARGS + "Z)V");
        if (!original(draw, "d7a8f6820139a2049a6341a1")
                || !original(method(node, "drawGradientRect", ARGS + ")V"), "8f81cfd3cad292bfbed2148c")
                || node.interfaces.contains(PAINTER) || method(node, DRAW, ARGS + OBJECT + ")V") != null) return false;
        if (!apply) return true;
        var code = of(draw).code();
        var append = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, DRAW, ARGS + OBJECT + ")V", null, null);
        // The original seven-argument overload fixes horizontal=false. Use that parameter's
        // slot for this call's batch. Retain both transparent sentinels and all original color math.
        var drawRect = new Label();
        for (int i = 0; i < 7; i++) {
            if (i == 2 || i == 5) append.visitJumpInsn(IF_ICMPNE, drawRect);
            else append.instructions.add(code[i].clone(null));
        }
        append.visitLabel(drawRect);
        for (int i = 7; i < 86; i++) append.instructions.add(code[i].clone(null));
        append.visitVarInsn(ALOAD, 8);
        append.visitMethodInsn(INVOKEVIRTUAL, BATCH, "buffer", "()Lcom/mojang/blaze3d/vertex/BufferBuilder;", false);
        append.visitVarInsn(ASTORE, 20);
        for (int i = 158; i < 214; i++) append.instructions.add(code[i].clone(null));
        append.visitInsn(RETURN);
        append.visitMaxs(draw.maxStack, draw.maxLocals);
        node.interfaces.add(PAINTER);
        node.methods.add(append);
        return true;
    }

    static boolean overlay(ClassNode node, boolean apply) {
        var box = method(node, "drawTooltipBox", "(" + GUI + "IIIIFZLsnownee/jade/overlay/TooltipRenderer;)V");
        if (!original(box, "5aa48e006ad5fea1db63ef21")) return false;
        if (!apply) return true;
        var code = of(box).code();
        int batch = box.maxLocals++;
        var begin = new MethodNode();
        var start = new LabelNode();
        begin.instructions.add(code[81].clone(null));
        begin.visitVarInsn(ALOAD, 0);
        begin.visitVarInsn(ALOAD, 8);
        begin.instructions.add(code[171].clone(null));
        begin.visitMethodInsn(INVOKESTATIC, BATCH, "open", "(Ljava/lang/Object;" + GUI + "[I)" + OBJECT, false);
        begin.visitVarInsn(ASTORE, batch);
        begin.instructions.add(start);
        box.instructions.insertBefore(code[67], begin.instructions);
        // The textured branch jumps directly to 259, outside the guarded range.
        var finish = new MethodNode();
        var end = new LabelNode();
        var error = new LabelNode();
        var done = new LabelNode();
        finish.instructions.add(end);
        finish.visitVarInsn(ALOAD, batch);
        finish.visitMethodInsn(INVOKESTATIC, BATCH, "finish", "(" + OBJECT + ")V", false);
        finish.instructions.add(new JumpInsnNode(GOTO, done));
        finish.instructions.add(error);
        finish.visitVarInsn(ALOAD, batch);
        finish.visitMethodInsn(INVOKESTATIC, BATCH, "release", "(" + OBJECT + ")V", false);
        finish.visitInsn(ATHROW);
        finish.instructions.add(done);
        box.instructions.insert(code[258], finish.instructions);
        box.tryCatchBlocks.add(new TryCatchBlockNode(start, end, error, null));
        for (int i : new int[]{101, 117, 131, 145, 159, 198, 222, 238, 258}) {
            var route = new MethodNode();
            Label normal = new Label(), next = new Label();
            route.visitVarInsn(ALOAD, batch);
            route.visitJumpInsn(IFNULL, normal);
            route.visitVarInsn(ALOAD, batch);
            route.visitMethodInsn(INVOKEINTERFACE, PAINTER, DRAW, ARGS + OBJECT + ")V", true);
            route.visitJumpInsn(GOTO, next);
            route.visitLabel(normal);
            route.instructions.add(code[i].clone(null));
            route.visitLabel(next);
            box.instructions.insertBefore(code[i], route.instructions);
            box.instructions.remove(code[i]);
        }
        box.maxStack++;
        return true;
    }
}
