package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.MethodInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageAugmentSlot {
    private StorageAugmentSlot() {}

    private static final String UTILS = "com.blakebr0.mysticalagriculture.api.util.AugmentUtils";
    private static final String COMPONENT = "com.blakebr0.mysticalagriculture.api.components.AugmentComponent";

    static MixinModule module() {
        return MixinModule.forMod("mysticalagriculture_slots", "mysticalagriculture",
                        "Mystical Agriculture Slots", "mysticalagriculture")
                .anchors(UTILS)
                .serverPatch("AugmentSlotMixin", "stannum.augmentSlot", p -> {
                    var component = p.findClass(COMPONENT);
                    return component != null && (component.access & ACC_RECORD) != 0
                            && original(method(component, "slot", "()I"), "abb4115ac71a085f8cdb2698")
                            && SLOT.matches(p, UTILS);
                }, n -> SLOT.edit(n, true))
                .build();
    }

    static final Edit SLOT = (target, apply) -> {
        var get = method(target, "getAugment", "(Lnet/minecraft/world/item/ItemStack;I)"
                + "Lcom/blakebr0/mysticalagriculture/api/tinkering/Augment;");
        if (!original(get, "744cba019d69752ec0388b45")
                || !original(method(target, "lambda$getAugment$2", "(IL" + COMPONENT.replace('.', '/') + ";)Z"),
                        "ff98c56637c9fd88fe7cd041")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(get).code();
            for (int i : new int[]{19, 22, 23, 24}) get.instructions.remove(code[i]);
            get.instructions.set(code[25], new MethodInsnNode(INVOKESTATIC, StorageAgriculturePatches.HELPER,
                    "firstSlot", "(Ljava/util/List;Ljava/util/function/Predicate;)Ljava/lang/Object;", false));
        }
        return true;
    };
}
