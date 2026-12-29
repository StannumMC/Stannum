package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.GameplayGuards.exact;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ArtifactEquipmentPatcher {
    static final String PLATFORM = "artifacts.forge.platform.ForgePlatformHelper";
    static final String EFFECT = "artifacts.item.wearable.MobEffectItem";
    static final String MANAGER = "top.theillusivec4.curios.common.data.CuriosEntityManager";
    private static final String EQUIPMENT = "io/github/stannummc/stannum/compat/ArtifactEquipment";
    private static final String ITEM = "Lnet/minecraft/world/item/Item;";
    private static final String ENTITY = "Lnet/minecraft/world/entity/LivingEntity;";
    private static final String EQUIPPED = "stannum$equipped";
    private static final String FIND = "(" + ENTITY + ITEM + ")";

    private ArtifactEquipmentPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!platform(p.findClass(PLATFORM), false) || !effect(p.findClass(EFFECT), false)) return false;
        var wrapper = p.findClass(GameplayCollectionPatcher.CURIOS);
        return original(method(p.findClass("artifacts.item.wearable.WearableArtifactItem"), "findAllEquippedBy",
                "(" + ENTITY + ")Ljava/util/stream/Stream;"), "f667d92941bdc9b4c98881f9")
                && original(method(wrapper, "findCurios", "(" + ITEM + ")Ljava/util/List;"), "c4835112ca053a3a388cf35e")
                && original(method(wrapper, "findCurios", "(Ljava/util/function/Predicate;)Ljava/util/List;"),
                "7d2782bf4eb9eed2003b23b6");
    }

    static boolean platform(ClassNode node, boolean apply) {
        var find = method(node, "findAllEquippedBy", FIND + "Ljava/util/stream/Stream;");
        if (!original(find, "cbeb7dc70a6b3cb7b2b599a7", "aa385cb9a1fc1874b21983d6")
                || node.interfaces.contains(EQUIPMENT) || node.methods.stream().anyMatch(m -> EQUIPPED.equals(m.name))) return false;
        if (!apply) return true;
        // Clone just the original capability query, complete findCurios and missing-capability handling.
        var list = new MethodNode(ACC_PUBLIC | ACC_SYNTHETIC, EQUIPPED, FIND + "Ljava/util/List;", null, null);
        var code = of(find).code();
        for (int i = 0; i < 9; i++) list.instructions.add(code[i].clone(null));
        list.visitInsn(ARETURN);
        list.visitMaxs(find.maxStack, find.maxLocals);
        node.methods.add(list);
        node.interfaces.add(EQUIPMENT);
        return true;
    }

    static boolean effect(ClassNode node, boolean apply) {
        var m = method(node, "isEffectActive", "(" + ENTITY + ")Z");
        if (!original(m, "e451366134674de826761601")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        var original = new Label();
        fast.visitVarInsn(ALOAD, 0);
        fast.visitMethodInsn(INVOKESTATIC, EQUIPMENT, "inherited", "(Ljava/lang/Object;)Z", true);
        fast.visitJumpInsn(IFEQ, original);
        fast.visitFieldInsn(GETSTATIC, "artifacts/platform/PlatformServices", "platformHelper", "Lartifacts/platform/PlatformHelper;");
        fast.visitVarInsn(ASTORE, 2);
        exact(fast, 2, PLATFORM.replace('.', '/'), original);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitTypeInsn(INSTANCEOF, EQUIPMENT);
        fast.visitJumpInsn(IFEQ, original);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitTypeInsn(CHECKCAST, EQUIPMENT);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitMethodInsn(INVOKEINTERFACE, EQUIPMENT, EQUIPPED, FIND + "Ljava/util/List;", true);
        fast.instructions.add(code[17].clone(null));
        fast.visitMethodInsn(INVOKESTATIC, EQUIPMENT, "any", "(Ljava/util/List;Ljava/util/function/Predicate;)Z", true);
        fast.visitInsn(IRETURN);
        fast.visitLabel(original);
        m.instructions.insertBefore(code[14], fast.instructions);
        m.maxStack = Math.max(m.maxStack, 3);
        m.maxLocals = Math.max(m.maxLocals, 3);
        return true;
    }

    static boolean managerCompatible(BytecodeProbe p) {
        return manager(p.findClass(MANAGER), false)
                && original(method(p.findClass("com.google.common.collect.ImmutableMap"), "containsKey",
                "(Ljava/lang/Object;)Z"), "ea7019858f780a86898bbe85")
                && original(method(p.findClass("com.google.common.collect.RegularImmutableMap"), "get",
                "(Ljava/lang/Object;)Ljava/lang/Object;"), "8acb2d0c7d2cab019485e661");
    }

    static boolean manager(ClassNode node, boolean apply) {
        var m = method(node, "getEntitySlots", "(Lnet/minecraft/world/entity/EntityType;)Ljava/util/Map;");
        if (!original(m, "e2eb1f4ab799162c0052aa07")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        Label original = new Label(), absent = new Label();
        fast.visitVarInsn(ALOAD, 0);
        fast.instructions.add(code[1].clone(null));
        fast.visitVarInsn(ASTORE, 2);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitVarInsn(ALOAD, 1);
        fast.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/GameplayCollections", "standardSlots",
                "(Ljava/util/Map;Ljava/lang/Object;)Z", false);
        fast.visitJumpInsn(IFEQ, original);
        fast.visitVarInsn(ALOAD, 2);
        fast.visitVarInsn(ALOAD, 1);
        fast.instructions.add(code[8].clone(null));
        fast.visitInsn(DUP);
        fast.visitJumpInsn(IFNULL, absent);
        fast.visitTypeInsn(CHECKCAST, "java/util/Map");
        fast.visitInsn(ARETURN);
        fast.visitLabel(absent);
        fast.visitInsn(POP);
        fast.instructions.add(code[11].clone(null));
        fast.visitInsn(ARETURN);
        fast.visitLabel(original);
        m.instructions.insert(fast.instructions);
        m.maxLocals = Math.max(m.maxLocals, 3);
        return true;
    }
}
