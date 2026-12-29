package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageHivePatches {
    private StorageHivePatches() {}

    private static final String UPGRADE = "cy.jdkdigital.productivelib.common.block.entity.UpgradeableBlockEntity";
    private static final String OPTIONAL = "net/minecraftforge/common/util/LazyOptional";

    static List<MixinModule> all() {
        return List.of(MixinModule.forMod("productivelib", "productivelib", "Productive Lib", "productivelib")
                .anchors(UPGRADE)
                .serverPatch("UpgradeSlotsMixin", "stannum.beeUpgradeSlots",
                        StorageHivePatches::supported, n -> COUNT.edit(n, true))
                .build());
    }

    private static boolean supported(BytecodeProbe p) {
        if (!p.hasClass(StorageBeePatches.CENTRIFUGE) || !COUNT.matches(p, UPGRADE)) return false;
        var optional = p.findClass(OPTIONAL.replace('/', '.'));
        return original(method(optional, "ifPresent", "(Lnet/minecraftforge/common/util/NonNullConsumer;)V"),
                        "a509cbe96540e19a958f4585")
                && original(method(optional, "isPresent", "()Z"), "fcd7b4ec287e129708ee20d8")
                && original(method(optional, "orElse", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                        "981134bcf7d6e27f59618bd5");
    }

    static final Edit COUNT = (target, apply) -> {
        if ((target.access & ACC_INTERFACE) == 0) return false;
        var count = method(target, "getUpgradeCount", "(Lnet/minecraft/world/item/Item;)I");
        var callback = method(target, "lambda$getUpgradeCount$0", "(Lnet/minecraft/world/item/Item;"
                + "Ljava/util/concurrent/atomic/AtomicInteger;Lnet/minecraftforge/items/IItemHandlerModifiable;)V");
        if (!original(count, "1215ac0ffa1b85c2a61199e5")
                || !original(callback, "9e67f240a0ce2d5701f3d143")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(count).code();
            var fallback = new LabelNode();
            var test = new InsnList();
            test.add(code[4].clone(null));
            test.add(code[5].clone(null));
            test.add(new InsnNode(DUP));
            test.add(new JumpInsnNode(IFNULL, fallback));
            test.add(new InsnNode(DUP));
            test.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            test.add(new LdcInsnNode(Type.getObjectType(OPTIONAL)));
            test.add(new JumpInsnNode(IF_ACMPNE, fallback));
            test.add(new VarInsnNode(ALOAD, 1));
            test.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/BeeUpgrades",
                    "count", "(L" + OPTIONAL + ";Lnet/minecraft/world/item/Item;)I", false));
            test.add(new InsnNode(IRETURN));
            test.add(fallback);
            // Leave the same optional on the stack for the unmodified ifPresent branch.
            count.instructions.remove(code[4]);
            count.instructions.remove(code[5]);
            count.instructions.insert(test);
            count.maxStack = Math.max(3, count.maxStack);
        }
        return true;
    };
}
