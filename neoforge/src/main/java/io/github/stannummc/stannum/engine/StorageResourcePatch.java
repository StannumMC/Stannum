package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.MethodInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageResourcePatch {
    private StorageResourcePatch() {}

    private static final String BASE = "com.refinedmods.refinedstorage.api.";
    private static final String NODE = BASE + "network.impl.node.storagetransfer.StorageTransferNetworkNode";
    private static final String STORAGE = "Lcom/refinedmods/refinedstorage/api/storage/Storage;";

    static MixinModule module() {
        return MixinModule.forMod("refinedstorage_resources", "refinedstorage", "Refined Storage Resources", "refinedstorage")
                .anchors(NODE)
                .optInServerPatch("ResourceSnapshotMixin", "stannum.resourceSnapshot",
                        p -> original(method(p.findClass(BASE + "resource.list.MutableResourceListImpl"), "copyState",
                                "()Ljava/util/Collection;"), "82331e7695acbb1bc4975047")
                                && SNAPSHOT.matches(p, NODE), n -> SNAPSHOT.edit(n, true))
                .build();
    }

    static final Edit SNAPSHOT = (target, apply) -> {
        var transfer = method(target, "transfer", "(" + STORAGE + STORAGE + "J)Z");
        if (!original(transfer, "8e3146bf02472879b4b6edc9")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(transfer).code();
            transfer.instructions.remove(code[2]);
            transfer.instructions.remove(code[3]);
            transfer.instructions.set(code[6], new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/storage/ResourceSnapshots",
                    "unique", "(Ljava/util/Collection;)Ljava/util/Collection;", false));
        }
        return true;
    };
}
