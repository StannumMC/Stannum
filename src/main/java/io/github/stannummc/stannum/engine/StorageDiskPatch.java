package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageDiskPatch {
    private StorageDiskPatch() {}

    private static final String DISK = "com.refinedmods.refinedstorage.apiimpl.network.node.diskmanipulator.DiskManipulatorNetworkNode";
    private static final String DESC = "(Lcom/refinedmods/refinedstorage/api/storage/disk/IStorageDisk;I)V";

    static MixinModule module() {
        return MixinModule.forMod("refinedstorage_disks", "refinedstorage", "Refined Storage Disks", "refinedstorage")
                .anchors(DISK)
                .optInServerPatch("DiskStackSnapshotMixin", "stannum.diskStackSnapshot",
                        p -> SNAPSHOTS.matches(p, DISK), n -> SNAPSHOTS.edit(n, true)).build();
    }

    static final Edit SNAPSHOTS = (target, apply) -> {
        var items = method(target, "extractItemFromNetwork", DESC);
        var fluids = method(target, "extractFluidFromNetwork", DESC);
        if (!original(items, "a20f29c42ffb3e57cda524be") || !original(fluids, "2c685d717e4c11b391e01e3e")) return false;
        if (apply) {
            snapshot(items);
            snapshot(fluids);
        }
        return true;
    };

    private static void snapshot(MethodNode method) {
        // Short-circuiting the mapping itself can suppress a later getter failure or change
        // encounter order. Keep every read and only remove incremental ArrayList growth.
        var code = BytecodeInstructions.of(method).code();
        var make = new InsnList();
        var original = new LabelNode();
        var consume = new LabelNode();
        make.add(new InsnNode(DUP));
        make.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        make.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Class", "getName", "()Ljava/lang/String;", false));
        make.add(new LdcInsnNode("com.google.common.collect.AbstractMultimap$Values"));
        make.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z", false));
        make.add(new JumpInsnNode(IFEQ, original));
        for (int i = 15; i <= 17; i++) make.add(code[i].clone(null));
        make.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/stream/Stream", "toList", "()Ljava/util/List;", true));
        make.add(new JumpInsnNode(GOTO, consume));
        make.add(original);
        method.instructions.insertBefore(code[15], make);
        method.instructions.insertBefore(code[21], consume);
        method.maxStack = Math.max(3, method.maxStack);
    }
}
