package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageTransferPatches {
    private StorageTransferPatches() {}

    private static final String PIPE = "de.maxhenkel.pipez.blocks.tileentity.types.ItemPipeType";
    private static final String FLUX = "sonar.fluxnetworks.common.connection.TransferIterator";

    static List<MixinModule> all() {
        return List.of(MixinModule.forMod("pipez", "pipez", "Pipez", "pipez")
                .anchors(PIPE)
                .optInServerPatch("EmptyPipeFiltersMixin", "stannum.emptyPipeFilters",
                        p -> FILTER.matches(p, PIPE), n -> FILTER.edit(n, true))
                .build(),
                MixinModule.forMod("fluxnetworks", "fluxnetworks", "Flux Networks", "fluxnetworks")
                        .anchors(FLUX)
                        .optInServerPatch("TransferLoopMixin", "stannum.fluxTransferLoop",
                                p -> ADVANCE.matches(p, FLUX), n -> ADVANCE.edit(n, true))
                        .build());
    }

    private static final Edit FILTER = (target, apply) -> {
        boolean neo = target.version >= V21;
        var test = method(target, "canInsert", "(" + (neo ? "Lnet/minecraft/core/HolderLookup$Provider;" : "")
                + "Lde/maxhenkel/pipez/blocks/tileentity/PipeTileEntity$Connection;"
                + "Lnet/minecraft/world/item/ItemStack;Ljava/util/List;)Z");
        if (!original(test, neo ? "4cb92d42a1a6d7cf9f307726" : "e49cd232f4c493fa71639d48")) return false;
        if (apply) {
            // Only answer the filter question. The caller still checks blacklist mode and does I/O.
            var slot = BytecodeInstructions.of(test).code()[0];
            var fallback = new LabelNode();
            var prefix = new InsnList();
            prefix.add(slot.clone(null));
            prefix.add(new JumpInsnNode(IFNULL, fallback));
            prefix.add(slot.clone(null));
            prefix.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            prefix.add(new LdcInsnNode(Type.getType("Ljava/util/ArrayList;")));
            prefix.add(new JumpInsnNode(IF_ACMPNE, fallback));
            prefix.add(slot.clone(null));
            prefix.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/List", "isEmpty", "()Z", true));
            prefix.add(new JumpInsnNode(IFEQ, fallback));
            prefix.add(new InsnNode(ICONST_1));
            prefix.add(new InsnNode(IRETURN));
            prefix.add(fallback);
            test.instructions.insert(prefix);
        }
        return true;
    };

    private static final Edit ADVANCE = (target, apply) -> {
        var step = method(target, "increment", "()Z");
        if (!original(step, "071ab40a9244043320089c03")
                || !original(method(target, "needTransfer", "()Z"), "a41a4a41b54ad7c3d088180a")
                || !original(method(target, "reset", "(Ljava/util/List;)L" + target.name + ";"),
                        "d7cd6c1be9d0eedea2786092")) return false;
        if (apply) {
            // Only replace a tail call on the exact native class. A subclass can override
            // increment; keep its virtual dispatch. Re-read mIterator and mNext each time.
            var code = BytecodeInstructions.of(step).code();
            var start = new LabelNode();
            step.instructions.insertBefore(code[0], start);
            var check = new InsnList();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            check.add(new LdcInsnNode(Type.getObjectType(target.name)));
            check.add(new JumpInsnNode(IF_ACMPEQ, start));
            step.instructions.insertBefore(code[13], check);
        }
        return true;
    };
}
