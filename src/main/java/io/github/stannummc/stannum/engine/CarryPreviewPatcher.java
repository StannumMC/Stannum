package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Carry On 2.1.2.7 uses SynchedEntityData, 2.1.6 delegates to Forge. Never wrap the public clone method. */
final class CarryPreviewPatcher {
    static final String RENDER = "tschipp.carryon.client.render.CarryRenderHelper";
    static final String MANAGER = "tschipp.carryon.common.carry.CarryOnDataManager";
    static final String DATA = "tschipp.carryon.common.carry.CarryOnData";
    static final String PROVIDER = "tschipp.carryon.platform.ForgePlatformHelper";
    private static final String CAPABILITY = "tschipp/carryon/carry/CarryOnDataCapability";
    private static final String PREVIEW = "io/github/stannummc/stannum/compat/CarryPreview";
    private static final String METHOD = "stannum$preview";
    private static final String PLAYER = "(Lnet/minecraft/world/entity/player/Player;)";
    private static final String COPY = "Ltschipp/carryon/common/carry/CarryOnData;";
    private static final String NBT = "Lnet/minecraft/nbt/CompoundTag;";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final int PUBLIC = ACC_PUBLIC | ACC_SYNTHETIC;

    private CarryPreviewPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!render(p.findClass(RENDER), false) || !data(p.findClass(DATA), false)
                || !manager(p.findClass(MANAGER), false) || p.findMod("modernfix") != null) return false;
        var tag = p.findClass("net.minecraft.nbt.CompoundTag");
        return original(method(tag, "m_6426_", "()" + NBT), "2db0c1ee3ff982bd72637bba")
                && original(method(tag, "<init>", "()V"), "93cc36e68a72ad1659d4720b")
                && original(method(tag, "<init>", "(Ljava/util/Map;)V"), "fdd823b72457d486c3f622fd")
                && original(method(tag, "m_128431_", "()Ljava/util/Set;"), "f3bff3a86ba058da6d85f430")
                && original(method(tag, "m_128423_", "(Ljava/lang/String;)Lnet/minecraft/nbt/Tag;"), "a9c4193e951535e2ec24c0ad")
                && (legacy(p.findClass(MANAGER)) || provider(p.findClass(PROVIDER), false)
                && original(method(p.findClass(CAPABILITY), "getCarryData", "()" + COPY), "75381fdc73282e9bebaaeb9c"));
    }

    private static boolean legacy(ClassNode node) {
        return original(method(node, "getCarryData", PLAYER + COPY), "1e560ab794ec02ab67982462");
    }

    static boolean data(ClassNode node, boolean apply) {
        var ctor = method(node, "<init>", "(" + NBT + ")V");
        var clone = method(node, "clone", "()" + COPY);
        boolean legacy = original(ctor, "f025013ba55cb51fd2fd01bf");
        if (!legacy && !(original(ctor, "0049e48d80ef9dc7c9a07c92") && original(clone, "cdf987fc8360988378ea349c"))) return false;
        if (!original(method(node, "getContentNbt", "()" + NBT), "e0a86326555590274faf7bc9")
                || !original(method(node, "getBlock", "()Lnet/minecraft/world/level/block/state/BlockState;"),
                legacy ? "f945db646a3a8f33a7de01ad" : "f459225118aa9d01d692b250")
                || node.interfaces.contains(PREVIEW + "$Data") || node.methods.stream().anyMatch(m -> m.name.equals(METHOD))) return false;
        if (apply) {
            var helper = new MethodNode(PUBLIC, METHOD, "()" + OBJECT, null, null);
            helper.visitTypeInsn(NEW, node.name);
            helper.visitInsn(DUP);
            helper.visitVarInsn(ALOAD, 0);
            helper.visitFieldInsn(GETFIELD, node.name, "nbt", NBT);
            helper.visitMethodInsn(INVOKESTATIC, PREVIEW, "copy", "(" + NBT + ")" + NBT, false);
            helper.visitMethodInsn(INVOKESPECIAL, node.name, "<init>", "(" + NBT + ")V", false);
            helper.visitInsn(ARETURN);
            helper.visitMaxs(3, 1);
            node.interfaces.add(PREVIEW + "$Data");
            node.methods.add(helper);
        }
        return true;
    }

    static boolean provider(ClassNode node, boolean apply) {
        var load = method(node, "getCarryData", PLAYER + COPY);
        var read = method(node, "lambda$getCarryData$6", "(Ltschipp/carryon/carry/ICarryOnDataCapability;)" + COPY);
        if (!original(load, "f41d4b17a1a508dadbc1e440") || !original(read, "8cf31e62cee883097fa0c0a9")
                || !original(method(node, "lambda$getCarryData$7", "()" + COPY), "ee95ceee8dfec36cbf380948")
                || node.interfaces.contains(PREVIEW + "$Provider") || node.methods.stream().anyMatch(m -> m.name.equals(METHOD))) return false;
        if (!apply) return true;

        var copy = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, METHOD, read.desc, null, null);
        var code = of(read).code();
        copy.visitVarInsn(ALOAD, 0);
        copy.instructions.add(code[1].clone(null)); // query the actual capability once
        copy.visitVarInsn(ASTORE, 1);
        var full = new Label();
        exact(copy, 0, CAPABILITY, full);
        exact(copy, 1, DATA.replace('.', '/'), full);
        copy.visitVarInsn(ALOAD, 1);
        copy.visitTypeInsn(INSTANCEOF, PREVIEW + "$Data");
        copy.visitJumpInsn(IFEQ, full);
        copy.visitVarInsn(ALOAD, 1);
        copy.visitTypeInsn(CHECKCAST, PREVIEW + "$Data");
        copy.visitMethodInsn(INVOKEINTERFACE, PREVIEW + "$Data", METHOD, "()" + OBJECT, true);
        copy.visitTypeInsn(CHECKCAST, DATA.replace('.', '/'));
        copy.visitInsn(ARETURN);
        copy.visitLabel(full);
        copy.visitVarInsn(ALOAD, 1);
        copy.instructions.add(code[2].clone(null));
        copy.visitInsn(ARETURN);
        copy.visitMaxs(2, 2);

        var preview = new MethodNode(PUBLIC, METHOD, PLAYER + OBJECT, null, null);
        for (var insn : of(load).code()) preview.instructions.add(insn.clone(null));
        var mapper = (InvokeDynamicInsnNode) preview.instructions.get(3);
        mapper.bsmArgs = mapper.bsmArgs.clone();
        mapper.bsmArgs[1] = new Handle(H_INVOKESTATIC, node.name, METHOD, read.desc, false);
        preview.visitMaxs(load.maxStack, load.maxLocals);
        node.methods.add(copy);
        node.methods.add(preview);
        node.interfaces.add(PREVIEW + "$Provider");
        return true;
    }

    static boolean manager(ClassNode node, boolean apply) {
        var load = method(node, "getCarryData", PLAYER + COPY);
        boolean old = legacy(node);
        if (!old && !original(load, "b57ef41691d9ee2168cf81ca")) return false;
        if (node.interfaces.contains(PREVIEW + "$Manager") || node.methods.stream().anyMatch(m -> m.name.equals(METHOD))) return false;
        if (!apply) return true;
        var preview = new MethodNode(PUBLIC | ACC_STATIC, METHOD, load.desc, null, null);
        var code = of(load).code();
        if (old) {
            for (var insn : code) preview.instructions.add(insn.clone(null));
            preview.instructions.set(preview.instructions.get(9), new MethodInsnNode(INVOKESTATIC, PREVIEW, "copy", "(" + NBT + ")" + NBT, false));
        } else {
            var other = new Label();
            preview.instructions.add(code[0].clone(null));
            preview.visitVarInsn(ASTORE, 1);
            exact(preview, 1, PROVIDER.replace('.', '/'), other);
            preview.visitVarInsn(ALOAD, 1);
            preview.visitTypeInsn(INSTANCEOF, PREVIEW + "$Provider");
            preview.visitJumpInsn(IFEQ, other);
            preview.visitVarInsn(ALOAD, 1);
            preview.visitTypeInsn(CHECKCAST, PREVIEW + "$Provider");
            preview.visitVarInsn(ALOAD, 0);
            preview.visitMethodInsn(INVOKEINTERFACE, PREVIEW + "$Provider", METHOD, PLAYER + OBJECT, true);
            preview.visitTypeInsn(CHECKCAST, DATA.replace('.', '/'));
            preview.visitInsn(ARETURN);
            preview.visitLabel(other);
            preview.visitVarInsn(ALOAD, 1);
            preview.visitVarInsn(ALOAD, 0);
            preview.instructions.add(code[2].clone(null));
            preview.visitInsn(ARETURN);
        }
        preview.visitMaxs(Math.max(2, load.maxStack), 2);
        node.interfaces.add(PREVIEW + "$Manager");
        node.methods.add(preview);
        return true;
    }

    static boolean render(ClassNode node, boolean apply) {
        var state = method(node, "getRenderState", PLAYER + "Lnet/minecraft/world/level/block/state/BlockState;");
        var block = method(node, "getRenderBlock", PLAYER + "Lnet/minecraft/client/resources/model/BakedModel;");
        var width = method(node, "getRenderWidth", PLAYER + "F");
        var height = method(node, "getRenderHeight", PLAYER + "F");
        boolean old = original(state, "b0c826c57ba1044ff4358fb0");
        if (!old && !original(state, "ff4e39cac7a1849cea4c4a37")
                || !original(block, "a0fdf7cf85c2dd381b8e8277")
                || !original(width, old ? "3079f6deca825e6f09b8cb3f" : "a194cbef6afb74fa299666a2")
                || !original(height, old ? "0159ffd50550ec332dbcdb1d" : "5c24ec03e9762ac7a2dc39b7")) return false;
        if (!apply) return true;
        for (var m : List.of(state, block, width, height)) {
            var call = (MethodInsnNode) of(m).code()[1];
            var tail = new MethodNode();
            Label original = new Label(), done = new Label();
            for (var marker : List.of("Manager", "Data")) {
                tail.visitLdcInsn(Type.getObjectType(PREVIEW + "$" + marker));
                tail.visitLdcInsn(Type.getObjectType((marker.equals("Manager") ? MANAGER : DATA).replace('.', '/')));
                tail.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Class", "isAssignableFrom", "(Ljava/lang/Class;)Z", false);
                tail.visitJumpInsn(IFEQ, original);
            }
            tail.visitMethodInsn(INVOKESTATIC, call.owner, METHOD, call.desc, false);
            tail.visitJumpInsn(GOTO, done);
            tail.visitLabel(original);
            tail.instructions.add(call.clone(null));
            tail.visitLabel(done);
            m.instructions.insertBefore(call, tail.instructions);
            m.instructions.remove(call);
            m.maxStack = Math.max(m.maxStack, 3);
        }
        return true;
    }
}
