package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageDrawerPatches {
    private StorageDrawerPatches() {}

    private static final String PACKAGE = "com.buuz135.functionalstorage.inventory.";
    static final String CONTROLLER = PACKAGE + "ControllerInventoryHandler";
    static final String SELECTOR = PACKAGE + "HandlerSlotSelector";
    private static final String HANDLERS = "io/github/stannummc/stannum/compat/storage/DrawerHandlers";
    private static final String STACK = "Lnet/minecraft/world/item/ItemStack;";

    static boolean controllerSupported(BytecodeProbe p) {
        var selector = p.findClass(SELECTOR);
        boolean neo = original(method(selector, "<init>", "(Lnet/neoforged/neoforge/items/IItemHandler;I)V"),
                "b7f7d66ad712b76a58f7ede7");
        if (!neo && !original(method(selector, "<init>", "(Lnet/minecraftforge/items/IItemHandler;I)V"),
                "cd937f9dbbce8b1d7a05f9ea")) return false;
        return p.hasField(SELECTOR, "handler", neo ? "Lnet/neoforged/neoforge/items/IItemHandler;"
                : "Lnet/minecraftforge/items/IItemHandler;")
                && original(method(p.findClass(CONTROLLER), "invalidateSlots", "()V"),
                        neo ? "905beb1816826add9b67af1e" : "164ab2c219d1367226d37ea1")
                && SLOT_INDEX.matches(p, CONTROLLER);
    }

    static final Edit SLOT_INDEX = (target, apply) -> {
        var rebuild = method(target, "invalidateSlots", "()V");
        boolean neo = original(rebuild, "905beb1816826add9b67af1e");
        if (!neo && !original(rebuild, "164ab2c219d1367226d37ea1")) return false;
        var read = method(target, "getStackInSlot", "(I)" + STACK);
        var extract = method(target, "extractItem", "(IIZ)" + STACK);
        var insert = method(target, "insertItem", "(I" + STACK + "Z)" + STACK);
        if (!original(read, neo ? "7dd9a6578bcf797e357e9df0" : "0b5666ff05fc23e29585ff69")
                || !original(extract, neo ? "9f8b09957989caca79db4596" : "ca1ca89812ebce44416e9b5e")
                || (neo && !original(insert, "9a7918cd6db0c40619ec2035"))) return false;
        if (apply) {
            // Count every outer next(), including nested controllers and zero-slot handlers.
            var code = BytecodeInstructions.of(rebuild).code();
            int position = rebuild.maxLocals++;
            var zero = new InsnList();
            zero.add(new InsnNode(ICONST_0));
            zero.add(new VarInsnNode(ISTORE, position));
            rebuild.instructions.insert(code[11], zero);
            rebuild.instructions.insert(code[18], new IincInsnNode(position, 1));
            var remember = new InsnList();
            remember.add(new InsnNode(DUP));
            remember.add(new VarInsnNode(ILOAD, position));
            remember.add(new MethodInsnNode(INVOKESTATIC, HANDLERS, "remember", "(Ljava/lang/Object;I)V", false));
            rebuild.instructions.insert(code[36], remember);
            usePosition(read);
            usePosition(extract);
            if (neo) usePosition(insert); // Forge has no membership check here.
        }
        return true;
    };

    private static void usePosition(MethodNode method) {
        var code = BytecodeInstructions.of(method).code();
        // getItemHandlers may recursively replace the selector array. Use this call's selector.
        method.instructions.insertBefore(code[14], code[12].clone(null));
        method.instructions.set(code[14], new MethodInsnNode(INVOKESTATIC, HANDLERS, "contains",
                "(Ljava/util/List;Ljava/lang/Object;Ljava/lang/Object;)Z", false));
        method.maxStack = Math.max(method.maxStack, 3);
    }
}
