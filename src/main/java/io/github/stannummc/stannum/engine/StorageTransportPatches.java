package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageTransportPatches {
    private StorageTransportPatches() {}

    static final String TERMINAL = "com.tom.storagemod.util.TerminalSyncManager";
    static final String BELT = "com.simibubi.create.content.kinetics.belt.transport.BeltInventory";
    static final String LOGISTICS = "com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour";
    static final String AIR = "me.desht.pneumaticcraft.common.capabilities.MachineAirHandler";
    static final String HEAT = "me.desht.pneumaticcraft.common.heat.HeatExchangerLogicTicking";

    private static final String HELPERS = "io/github/stannummc/stannum/compat/storage/StorageCollections";
    private static final String INTS = "it/unimi/dsi/fastutil/ints/Int2Object";
    private static final String IDS = "L" + INTS + "Map;";
    static final String HASH_MAP = INTS + "OpenHashMap";

    static final Edit TERMINAL_IDS = (target, apply) -> {
        if (target.fields.stream().noneMatch(f -> "idMap2".equals(f.name) && IDS.equals(f.desc)
                && (f.access & (ACC_PRIVATE | ACC_STATIC)) == ACC_PRIVATE)) return false;
        var init = method(target, "<init>", "()V");
        boolean neo = init == null;
        if (neo) init = method(target, "<init>", "(Lnet/minecraft/core/RegistryAccess;)V");
        if (init == null) return false;

        // idMap2 is private. Reject any new reader (including iteration or an escape to a callback).
        var read = method(target, "read", neo
                ? "(Lnet/minecraft/network/RegistryFriendlyByteBuf;)Lcom/tom/storagemod/inventory/TerminalItemStack;"
                : "(Lnet/minecraft/network/FriendlyByteBuf;)Lcom/tom/storagemod/util/StoredItemStack;");
        var interact = method(target, "receiveInteract",
                "(Lnet/minecraft/nbt/CompoundTag;Lcom/tom/storagemod/util/TerminalSyncManager$InteractHandler;)V");
        var write = method(target, "lambda$write$0", "(Ljava/lang/Object;)I");
        if (!original(read, neo ? "d132e39c7feec589b04163b6" : "9dddddf0d743e7776913de38")
                || !original(interact, neo ? "e79bb16cd4211ef91017c2cc" : "2ab9085b40f1f58488b97fcb")
                || !original(write, neo ? "736013938d2b8df86b888c48" : "bf9891a6fc1b9997a30751e3")) return false;
        int accesses = 0;
        for (var m : target.methods) {
            for (var insn : m.instructions) {
                if (insn instanceof FieldInsnNode f && target.name.equals(f.owner) && "idMap2".equals(f.name)) {
                    if (!IDS.equals(f.desc)) return false;
                    accesses++;
                }
            }
        }
        var body = BytecodeInstructions.of(init);
        if (accesses != 5 || !body.matches(7, List.of(variable(ALOAD, 0),
                n -> n instanceof TypeInsnNode type && type.getOpcode() == NEW && (INTS + "ArrayMap").equals(type.desc),
                opcode(DUP), member(INVOKESPECIAL, INTS + "ArrayMap", "<init>", "()V"),
                member(PUTFIELD, target.name, "idMap2", IDS)))) return false;
        if (apply) {
            ((TypeInsnNode) body.code()[8]).desc = HASH_MAP;
            var constructor = (MethodInsnNode) body.code()[10];
            constructor.owner = HASH_MAP;
            constructor.desc = "(I)V";
            // Start with four buckets rather than fastutil's default 32 on tiny or empty menus.
            init.instructions.insertBefore(constructor, new InsnNode(ICONST_2));
            init.maxStack = Math.max(init.maxStack, 4);
        }
        return true;
    };

    static final Edit BELT_REMOVAL = (target, apply) -> {
        var tick = method(target, "tick", "()V");
        var remove = uniqueCall(tick, INVOKEINTERFACE, "java/util/List", "removeAll", "(Ljava/util/Collection;)Z");
        if (remove == null) return false;
        var body = BytecodeInstructions.of(tick);
        int offset = index(body.code(), remove);
        if (!body.matches(offset - 5, List.of(member(INVOKEINTERFACE, "java/util/List", "clear", "()V"),
                variable(ALOAD, 0), member(GETFIELD, target.name, "items", "Ljava/util/List;"),
                variable(ALOAD, 0), member(GETFIELD, target.name, "toRemove", "Ljava/util/List;"),
                node -> node == remove, opcode(POP), variable(ALOAD, 0),
                member(GETFIELD, target.name, "toRemove", "Ljava/util/List;"),
                member(INVOKEINTERFACE, "java/util/List", "clear", "()V")))) return false;
        if (apply) tick.instructions.set(remove, new MethodInsnNode(INVOKESTATIC, HELPERS, "removeBeltItems",
                "(Ljava/util/List;Ljava/util/Collection;)Z", false));
        return true;
    };

    private static final String TRANSPORTED = "com/simibubi/create/content/kinetics/belt/transport/TransportedItemStack";

    static boolean canInsert(BytecodeProbe probe) {
        return original(method(probe.findClass(TRANSPORTED.replace('/', '.')), "compareTo", "(L" + TRANSPORTED + ";)I"),
                "bfdd7d1de583addd5480eb48") && INSERT.matches(probe, BELT);
    }

    static final Edit INSERT = (target, apply) -> {
        var insert = method(target, "insert", "(L" + TRANSPORTED + ";)V");
        if (!original(insert, "42d58c6677a6c0c63750af17")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(insert).code();
            int nativeList = insert.maxLocals++;
            var start = new InsnList();
            start.add(new InsnNode(ICONST_0));
            start.add(new VarInsnNode(ISTORE, nativeList));
            start.add(code[12].clone(null));
            start.add(code[13].clone(null));
            start.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            start.add(new LdcInsnNode(org.objectweb.asm.Type.getType("Ljava/util/LinkedList;")));
            var ready = new LabelNode();
            start.add(new JumpInsnNode(IF_ACMPNE, ready));
            start.add(new InsnNode(ICONST_1));
            start.add(new VarInsnNode(ISTORE, nativeList));
            start.add(ready);
            insert.instructions.insertBefore(code[10], start);
            // A custom compareTo may structurally change the list. Keep the existing index and
            // iterator for the original add in that case; no comparisons are replayed.
            var checked = new LabelNode();
            var check = new InsnList();
            check.add(new VarInsnNode(ALOAD, 4));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            check.add(new LdcInsnNode(org.objectweb.asm.Type.getObjectType(TRANSPORTED)));
            check.add(new JumpInsnNode(IF_ACMPEQ, checked));
            check.add(new InsnNode(ICONST_0));
            check.add(new VarInsnNode(ISTORE, nativeList));
            check.add(checked);
            insert.instructions.insertBefore(code[23], check);
            var fast = new InsnList();
            var fallback = ((JumpInsnNode) code[33]).label;
            fast.add(new VarInsnNode(ILOAD, nativeList));
            fast.add(new JumpInsnNode(IFEQ, fallback));
            fast.add(new VarInsnNode(ALOAD, 3));
            fast.add(new TypeInsnNode(INSTANCEOF, "java/util/ListIterator"));
            fast.add(new JumpInsnNode(IFEQ, fallback));
            fast.add(new VarInsnNode(ALOAD, 3));
            fast.add(new TypeInsnNode(CHECKCAST, "java/util/ListIterator"));
            fast.add(new InsnNode(DUP));
            fast.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/ListIterator", "previous", "()Ljava/lang/Object;", true));
            fast.add(new InsnNode(POP));
            fast.add(new VarInsnNode(ALOAD, 1));
            fast.add(new MethodInsnNode(INVOKEINTERFACE, "java/util/ListIterator", "add", "(Ljava/lang/Object;)V", true));
            fast.add(new InsnNode(RETURN));
            insert.instructions.insertBefore(code[33], fast);
        }
        return true;
    };

    static final Edit LINK_SNAPSHOT = (target, apply) -> {
        var links = method(target, "getAllPresent", "(Ljava/util/UUID;ZZ)Ljava/util/Collection;");
        if (!original(links, "5198c9101ec80ce00d191f0a")) return false;
        if (apply) {
            // The original LinkedList(Collection) also takes exactly one toArray snapshot of
            // Cache.asMap().values(). Keep the cache cleanup, weak reads and stable sort in place.
            var code = BytecodeInstructions.of(links).code();
            links.instructions.remove(code[13]);
            links.instructions.remove(code[14]);
            links.instructions.set(code[18], new MethodInsnNode(INVOKEINTERFACE, "java/util/Collection",
                    "toArray", "()[Ljava/lang/Object;", true));
            links.instructions.set(code[19], new MethodInsnNode(INVOKESTATIC, "java/util/Arrays", "stream",
                    "([Ljava/lang/Object;)Ljava/util/stream/Stream;", false));
        }
        return true;
    };

    static final Edit EXTRA_AIR = (target, apply) -> {
        var connections = method(target, "getConnectedAirHandlers",
                "(Lnet/minecraft/world/level/block/entity/BlockEntity;Z)Ljava/util/List;");
        if (!original(connections, "26ea163192332a819b5a52b5", "9dab61cd061ad01d0bf357a7")) return false;
        var stream = uniqueCall(connections, INVOKEINTERFACE, "java/util/List", "stream", "()Ljava/util/stream/Stream;");
        var addAll = uniqueCall(connections, INVOKEINTERFACE, "java/util/List", "addAll", "(Ljava/util/Collection;)Z");
        if (stream == null || addAll == null) return false;
        if (apply) {
            // The extension has already run. Even on the empty path ArrayList.addAll must still
            // execute (it changes modCount), with the six real neighbours already present.
            var merge = new LabelNode();
            var test = new InsnList();
            test.add(new InsnNode(DUP));
            test.add(new MethodInsnNode(INVOKESTATIC, HELPERS, "knownEmpty", "(Ljava/util/List;)Z", false));
            test.add(new JumpInsnNode(IFNE, merge));
            connections.instructions.insertBefore(stream, test);
            connections.instructions.insertBefore(addAll, merge);
        }
        return true;
    };

    static final Edit EXCHANGE_COUNT = (target, apply) -> {
        var tick = method(target, "tick", "()V");
        // Private identity set. Its outer iterator must advance (and check modCount) before
        // each reuse. A recursive tick has its own local. Keep the first count after next().
        if (!original(method(target, "<init>", "()V"), "a1b97a2b3156e5be46d8740e")
                || !original(method(target, "getTickingHeatExchangers", "()I"), "4fe3a31676b0d149bdf4e16c")
                || !original(tick, "6247f8716c0515ea498e8f35")
                || target.fields.stream().noneMatch(f -> "connectedExchangers".equals(f.name)
                && "Ljava/util/Set;".equals(f.desc) && (f.access & (ACC_FINAL | ACC_PRIVATE | ACC_STATIC))
                == (ACC_FINAL | ACC_PRIVATE))) return false;
        if (apply) {
            var code = BytecodeInstructions.of(tick).code();
            int count = tick.maxLocals++;
            var init = new InsnList();
            init.add(new InsnNode(ICONST_0));
            init.add(new VarInsnNode(ISTORE, count));
            tick.instructions.insert(code[80], init);
            var haveCount = new LabelNode();
            var test = new InsnList();
            test.add(new VarInsnNode(ILOAD, count));
            test.add(new JumpInsnNode(IFNE, haveCount));
            tick.instructions.insertBefore(code[90], test);
            var save = new InsnList();
            save.add(new VarInsnNode(ISTORE, count));
            save.add(haveCount);
            save.add(new VarInsnNode(ILOAD, count));
            tick.instructions.insert(code[91], save);
        }
        return true;
    };
}
