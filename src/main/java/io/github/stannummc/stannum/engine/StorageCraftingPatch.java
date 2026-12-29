package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageCraftingPatch {
    private StorageCraftingPatch() {}

    private static final String MENU = "appeng.menu.me.common.MEStorageMenu";
    private static final String ITEM = "appeng.api.stacks.AEItemKey";

    static MixinModule module() {
        return MixinModule.forMod("ae2_craftables", "ae2", "AE2 Craftable Snapshot", "ae2")
                .anchors(MENU)
                .optInServerPatch("CraftableSnapshotMixin", "stannum.craftableSnapshot",
                        StorageCraftingPatch::supported, n -> CRAFTABLES.edit(n, true)).build();
    }

    private static boolean supported(BytecodeProbe probe) {
        var key = probe.findClass(ITEM);
        return key != null && original(method(key, "hashCode", "()I"), "76624c67180259e53a0b9690")
                && original(method(key, "equals", "(Ljava/lang/Object;)Z"),
                        key.version >= V21 ? "7a9f9176ce09dabb7a9c202a" : "9b6dafac0e0db691e18632b5")
                && original(method(probe.findClass("appeng.me.service.helpers.NetworkCraftingProviders"),
                        "getCraftables", "(Lappeng/api/storage/AEKeyFilter;)Ljava/util/Set;"), "4f37a549fcfcc7e20876ee16")
                && CRAFTABLES.matches(probe, MENU);
    }

    static final Edit CRAFTABLES = (target, apply) -> {
        boolean neo = target.version >= V21;
        var broadcast = method(target, neo ? "broadcastChanges" : "m_38946_", "()V");
        if (!original(broadcast, neo ? "13bdd34e871fd099037395aa" : "5f167736753c2adad1661093")) return false;
        if (apply) {
            // Only the final copy, outside AE2's send try/catch. Preserve both differences and both
            // commits. Revalidate after callbacks and keep Neo component comparisons on the old path.
            var code = BytecodeInstructions.of(broadcast).code();
            var previous = code[neo ? 79 : 77];
            int copy = neo ? 156 : 151;
            var fresh = new LabelNode();
            var store = new LabelNode();
            var test = new InsnList();
            test.add(new InsnNode(DUP2));
            test.add(new InsnNode(SWAP));
            test.add(previous.clone(null));
            test.add(new LdcInsnNode(Type.getObjectType(ITEM.replace('.', '/'))));
            test.add(new InsnNode(neo ? ICONST_1 : ICONST_0));
            test.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/CraftableSnapshot",
                    "unchanged", "(Ljava/util/Set;Ljava/util/Set;Ljava/lang/Class;Z)Z", false));
            test.add(new JumpInsnNode(IFEQ, fresh));
            test.add(new InsnNode(POP));
            test.add(new InsnNode(DUP));
            test.add(previous.clone(null));
            test.add(new JumpInsnNode(GOTO, store));
            test.add(fresh);
            broadcast.instructions.insertBefore(code[copy], test);
            broadcast.instructions.insertBefore(code[copy + 1], store);
            broadcast.maxStack = Math.max(6, broadcast.maxStack);
        }
        return true;
    };
}
