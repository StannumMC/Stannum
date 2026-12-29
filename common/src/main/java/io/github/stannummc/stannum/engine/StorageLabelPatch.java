package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageLabelPatch {
    private StorageLabelPatch() {}

    private static final String ROOT = "com/jaquadro/minecraft/storagedrawers/";
    private static final String DRAWER = ROOT + "api/storage/IDrawer";
    private static final String FORMATTER = ROOT + "util/CountFormatter";
    private static final String FORMAT = "(Lnet/minecraft/client/gui/Font;L" + DRAWER + ";)Ljava/lang/String;";
    private static final String RENDER = "com/mojang/blaze3d/systems/RenderSystem";
    static final String RENDERER = (ROOT + "client/renderer/BlockEntityDrawersRenderer").replace('/', '.');
    private static final String CACHE = "io/github/stannummc/stannum/compat/storage/DrawerLabels";
    private static final String FIELD = "stannum$labels";
    private static final String TYPE = "L" + CACHE + ";";

    static boolean supported(BytecodeProbe p) {
        var formatter = p.findClass(FORMATTER.replace('/', '.'));
        if (!original(method(formatter, "format", FORMAT), "069a18a3d8762cf9a264bdb0")
                || method(formatter, "<clinit>", "()V") != null
                || !p.hasMethod(RENDER.replace('/', '.'), "isOnRenderThread", "()Z")
                || !p.hasMethod(DRAWER.replace('/', '.'), "getStoredItemCount", "()I")
                || !p.hasMethod(DRAWER.replace('/', '.'), "isEmpty", "()Z")) return false;
        var approx = method(formatter, "formatApprox", FORMAT);
        boolean valid = original(approx, "01f40dc74e98a031d72b40b5")
                || original(approx, "02fe927ba19886e997460b5d")
                && original(method(formatter, "formatApprox", "(Lnet/minecraft/client/gui/Font;I)Ljava/lang/String;"),
                        "e14570d04e7ba4f651100019");
        return valid && LABELS.matches(p, RENDERER);
    }

    static final Edit LABELS = (target, apply) -> {
        var draw = method(target, "renderFastItemSet", "(L" + ROOT + "block/tile/BlockEntityDrawers;"
                + "Lnet/minecraft/world/level/block/state/BlockState;Lcom/mojang/blaze3d/vertex/PoseStack;"
                + "Lnet/minecraft/client/renderer/MultiBufferSource;IILnet/minecraft/core/Direction;FF)V");
        var site = uniqueCall(draw, INVOKESTATIC, FORMATTER, "format", FORMAT);
        String desc = FORMAT.replace(")Ljava/lang/String;", "L" + target.name + ";)Ljava/lang/String;");
        String name = "stannum$formatDrawerLabel";
        if (site == null || !original(draw, "0c89517680c83392d02c99c3", "475ef52bb19988d3a7bdf72c")
                || target.fields.stream().anyMatch(f -> FIELD.equals(f.name))
                || method(target, name, desc) != null) return false;
        if (apply) {
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_SYNTHETIC, FIELD, TYPE, null, null));
            var helper = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, name, desc, null, null);
            formatLabel(helper, target.name);
            target.methods.add(helper);
            draw.instructions.insertBefore(site, new VarInsnNode(ALOAD, 0));
            draw.instructions.set(site, new MethodInsnNode(INVOKESTATIC, target.name, name, desc, false));
            draw.maxStack++;
        }
        return true;
    };

    private static void formatLabel(MethodNode helper, String renderer) {
        var render = new Label();
        var empty = new Label();
        var ready = new Label();
        var large = new Label();
        helper.visitMethodInsn(INVOKESTATIC, RENDER, "isOnRenderThread", "()Z", false);
        helper.visitJumpInsn(IFNE, render);
        helper.visitVarInsn(ALOAD, 0);
        helper.visitVarInsn(ALOAD, 1);
        helper.visitMethodInsn(INVOKESTATIC, FORMATTER, "format", FORMAT, false);
        helper.visitInsn(ARETURN);
        helper.visitLabel(render);
        helper.visitVarInsn(ALOAD, 1);
        helper.visitJumpInsn(IFNULL, empty);
        helper.visitVarInsn(ALOAD, 1);
        helper.visitMethodInsn(INVOKEINTERFACE, DRAWER, "isEmpty", "()Z", true);
        helper.visitJumpInsn(IFNE, empty);
        helper.visitVarInsn(ALOAD, 1);
        helper.visitMethodInsn(INVOKEINTERFACE, DRAWER, "getStoredItemCount", "()I", true);
        helper.visitVarInsn(ISTORE, 3);
        helper.visitVarInsn(ILOAD, 3);
        helper.visitIntInsn(SIPUSH, 10_000);
        helper.visitJumpInsn(IF_ICMPGE, large);
        helper.visitVarInsn(ILOAD, 3);
        helper.visitMethodInsn(INVOKESTATIC, "java/lang/String", "valueOf", "(I)Ljava/lang/String;", false);
        helper.visitInsn(ARETURN);
        helper.visitLabel(large);
        helper.visitVarInsn(ALOAD, 2);
        helper.visitFieldInsn(GETFIELD, renderer, FIELD, TYPE);
        helper.visitJumpInsn(IFNONNULL, ready);
        helper.visitVarInsn(ALOAD, 2);
        helper.visitTypeInsn(NEW, CACHE);
        helper.visitInsn(DUP);
        helper.visitMethodInsn(INVOKESPECIAL, CACHE, "<init>", "()V", false);
        helper.visitFieldInsn(PUTFIELD, renderer, FIELD, TYPE);
        helper.visitLabel(ready);
        helper.visitVarInsn(ALOAD, 2);
        helper.visitFieldInsn(GETFIELD, renderer, FIELD, TYPE);
        helper.visitVarInsn(ILOAD, 3);
        helper.visitMethodInsn(INVOKEVIRTUAL, CACHE, "format", "(I)Ljava/lang/String;", false);
        helper.visitInsn(ARETURN);
        helper.visitLabel(empty);
        helper.visitLdcInsn("");
        helper.visitInsn(ARETURN);
        helper.visitMaxs(3, 4);
    }
}
