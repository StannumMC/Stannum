package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

/** Occultism's empty search copies the inventory before deciding whether to rebuild its page. */
final class StorageDisplayPatch {
    private StorageDisplayPatch() {}

    private static final String PREFIX = "com.klikli_dev.occultism.client.gui.storage.";
    static final String SCREEN = PREFIX + "StorageControllerGuiBase";
    private static final String CACHE = PREFIX + "ClientStorageCache";
    private static final List<String> SCREENS = List.of("StorageControllerGui", "StableWormholeGui", "StorageRemoteGui");
    private static final String CACHE_DESC = "()L" + CACHE.replace('.', '/') + ";";
    private static final String LIST = "()Ljava/util/List;";
    private static final String SEARCH = "stannum$searchForDraw";
    private static final String RENDER = "com/mojang/blaze3d/systems/RenderSystem";

    static boolean supported(BytecodeProbe p) {
        if (!p.hasMethod(RENDER.replace('/', '.'), "isOnRenderThread", "()Z")
                || !original(method(p.findClass(CACHE), "stacks", LIST), "bbea02e29447539387da8ce1")) return false;
        for (var simple : SCREENS) {
            var sub = p.findClass(PREFIX + simple);
            if (sub == null || !SCREEN.replace('.', '/').equals(sub.superName)
                    || method(sub, "applySearchToItems", LIST) != null
                    || method(sub, "getClientStorageCache", CACHE_DESC) != null) return false;
        }
        return DISPLAY.matches(p, SCREEN);
    }

    static final Edit DISPLAY = (target, apply) -> {
        var draw = method(target, "drawItems", "(Lnet/minecraft/client/gui/GuiGraphics;FII)V");
        var search = method(target, "applySearchToItems", LIST);
        if (method(target, SEARCH, LIST) != null
                || !original(method(target, "getClientStorageCache", CACHE_DESC), "a6973413d6c3848a3eb14329")
                || !original(draw, "5fc68dc8e001741eb5835e9c")
                || !original(search, "8b40abd22a33462464454d2f", "677f145644fb8ec2cc8a5010")) return false;
        if (apply) {
            // Keep the public method (and its independently sortable result) completely untouched.
            var internal = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, SEARCH, LIST, null, null);
            search.accept(internal);
            guardCopy(target.name, internal);
            redirectDraw(target.name, draw);
            target.methods.add(internal);
        }
        return true;
    };

    private static void redirectDraw(String owner, MethodNode draw) {
        var code = BytecodeInstructions.of(draw).code();
        var slow = new LabelNode();
        var known = new LabelNode();
        var result = new LabelNode();
        var drawSlots = new LabelNode();
        var select = new InsnList();
        select.add(new MethodInsnNode(INVOKESTATIC, RENDER, "isOnRenderThread", "()Z", false));
        select.add(new JumpInsnNode(IFEQ, slow));
        select.add(new VarInsnNode(ALOAD, 0));
        select.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        for (String name : SCREENS) {
            select.add(new InsnNode(DUP));
            select.add(new LdcInsnNode(Type.getObjectType((PREFIX + name).replace('.', '/'))));
            select.add(new JumpInsnNode(IF_ACMPEQ, known));
        }
        select.add(new InsnNode(POP));
        select.add(new JumpInsnNode(GOTO, slow));
        select.add(known);
        select.add(new InsnNode(POP));
        select.add(new VarInsnNode(ALOAD, 0));
        select.add(new MethodInsnNode(INVOKESPECIAL, owner, SEARCH, LIST, false));
        select.add(new InsnNode(DUP));
        select.add(new JumpInsnNode(IFNONNULL, result));
        select.add(new InsnNode(POP));
        select.add(new JumpInsnNode(GOTO, drawSlots));
        select.add(slow);
        draw.instructions.insertBefore(code[0], select);
        draw.instructions.insertBefore(code[2], result);
        draw.instructions.insertBefore(code[61], drawSlots);
    }

    private static void guardCopy(String owner, MethodNode search) {
        // Only the original empty-string branch reaches this point. The input widget and current
        // cache may have changed during getValue(), so do not replay either access.
        var code = BytecodeInstructions.of(search).code();
        var copy = new LabelNode();
        var test = new InsnList();
        test.add(code[57].clone(null));
        test.add(code[58].clone(null));
        test.add(new InsnNode(DUP));
        test.add(code[59].clone(null));
        test.add(new InsnNode(SWAP));
        test.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        test.add(new LdcInsnNode(Type.getObjectType(CACHE.replace('.', '/'))));
        test.add(new JumpInsnNode(IF_ACMPNE, copy));
        test.add(new InsnNode(DUP));
        test.add(new JumpInsnNode(IFNULL, copy));
        test.add(new InsnNode(DUP));
        test.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        test.add(new LdcInsnNode(Type.getObjectType("java/util/ArrayList")));
        test.add(new JumpInsnNode(IF_ACMPNE, copy));
        for (String field : List.of("previousPage", "currentPage")) {
            test.add(new VarInsnNode(ALOAD, 0));
            test.add(new FieldInsnNode(GETFIELD, owner, field, "I"));
        }
        test.add(new JumpInsnNode(IF_ICMPNE, copy));
        for (String field : List.of("lastStacksCount", "lastCachedStacksToDisplayCount")) {
            test.add(new InsnNode(DUP));
            test.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "size", "()I", true));
            test.add(new VarInsnNode(ALOAD, 0));
            test.add(new FieldInsnNode(GETFIELD, owner, field, "I"));
            test.add(new JumpInsnNode(IF_ICMPNE, copy));
        }
        test.add(new InsnNode(POP));
        test.add(new InsnNode(ACONST_NULL));
        test.add(new InsnNode(ARETURN));
        test.add(copy);
        test.add(new TypeInsnNode(NEW, "java/util/ArrayList"));
        test.add(new InsnNode(DUP_X1));
        test.add(new InsnNode(SWAP));
        search.instructions.insertBefore(code[55], test);
        for (int i = 55; i < 60; i++) search.instructions.remove(code[i]);
        search.maxStack = Math.max(search.maxStack, 3);
    }
}
