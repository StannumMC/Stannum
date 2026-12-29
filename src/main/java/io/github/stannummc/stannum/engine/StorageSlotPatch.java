package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageSlotPatch {
    private StorageSlotPatch() {}

    private static final String MENU = "net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase";
    private static final String BACKPACK = "net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer";
    private static final String STACK = "Lnet/minecraft/world/item/ItemStack;";
    private static final String LIST = "Lnet/minecraft/core/NonNullList;";
    private static final String SUPPLIER = "Ljava/util/function/Supplier;";
    private static final String COMMON = "(I" + STACK + SUPPLIER + LIST + "I";
    private static final String LISTENERS = COMMON + "Lnet/minecraft/world/inventory/Slot;)V";

    static MixinModule module() {
        return MixinModule.forMod("sophisticatedbackpacks", "sophisticatedbackpacks",
                        "Sophisticated Backpacks", "sophisticatedbackpacks")
                .anchors(BACKPACK)
                .serverPatch("BackpackSlotCopyMixin", "stannum.backpackSlotCopy", p -> {
                    var container = p.findClass(BACKPACK);
                    return container != null && MENU.replace('.', '/').equals(container.superName)
                            && method(container, "triggerSlotListeners", LISTENERS) == null
                            && SLOTS.matches(p, MENU);
                }, n -> SLOTS.edit(n, true))
                .build();
    }

    static final Edit SLOTS = (target, apply) -> {
        var send = method(target, "broadcastChangesIn", "(" + LIST + LIST + "Ljava/util/List;I)V");
        if (!original(send, "01236b3543e406566ca5969e", "cea495741b2648094b5daafe")
                || !original(method(target, "triggerSlotListeners", LISTENERS),
                        "6174449b017e2fbe08796c3a", "24b5bb7f7e24313aaf4c2bfb")
                || !original(method(target, "synchronizeSlotToRemote", COMMON + ")V"),
                        "73aa84f2c7c971df8cb82e3b", "322ff61748712da603104069", "a4e547c4630bf415efaca515")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(send).code();
            var bound = (InvokeDynamicInsnNode) code[18];
            // Turn stack::copy into the stateless ItemStack::copy. Keep requireNonNull and
            // both original consumer calls in place. Subclasses still see the Guava supplier.
            var fallback = new LabelNode();
            var consume = new LabelNode();
            var make = new InsnList();
            make.add(new VarInsnNode(ALOAD, 0));
            make.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            make.add(new LdcInsnNode(Type.getObjectType(BACKPACK.replace('.', '/'))));
            make.add(new JumpInsnNode(IF_ACMPNE, fallback));
            make.add(new InvokeDynamicInsnNode("apply", "()Ljava/util/function/Function;", bound.bsm,
                    Type.getMethodType("(Ljava/lang/Object;)Ljava/lang/Object;"), bound.bsmArgs[1],
                    Type.getMethodType("(" + STACK + ")" + STACK)));
            make.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/SlotCopy",
                    "of", "(Ljava/lang/Object;Ljava/util/function/Function;)" + SUPPLIER, false));
            make.add(new JumpInsnNode(GOTO, consume));
            make.add(fallback);
            send.instructions.insertBefore(bound, make);
            send.instructions.insertBefore(code[20], consume);
        }
        return true;
    };
}
