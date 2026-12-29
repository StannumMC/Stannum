package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageMachinePatches {
    private StorageMachinePatches() {}

    private static final String IE = "blusunrize.immersiveengineering.";
    static final String WIRE = IE + "api.wires.localhandlers.EnergyTransferHandler";
    static final String FERMENTER = IE + "common.blocks.multiblocks.logic.FermenterLogic";
    static final String SQUEEZER = IE + "common.blocks.multiblocks.logic.SqueezerLogic";
    static final String FACTORY = "ironfurnaces.tileentity.furnaces.BlockIronFurnaceTileBase";
    private static final String HELPERS = "io/github/stannummc/stannum/compat/storage/MachineLists";

    static final Edit DIRECTIONS = (target, apply) -> {
        boolean neo = target.version >= V21;
        String array = "[Lnet/minecraft/core/Direction;";
        String name = "stannum$factoryDirections";
        var init = method(target, "<clinit>", "()V");
        if (init == null || target.fields.stream().anyMatch(f -> f.name.equals(name))) return false;
        var calls = new java.util.ArrayList<MethodNode>();
        // Neo's autoIO variants and length-only reads are already handled by EnumIteration.
        if (!neo) {
            for (var entry : java.util.Map.of("autoIO", "a7cd102002fca54c672565e1",
                    "autoFactoryIO", "4c9385a1a9aa0826fdbada7b", "autoIOGenerator", "c4199b9808d601bdf1c59387").entrySet()) {
                var loop = method(target, entry.getKey(), "()V");
                if (original(loop, entry.getValue())) calls.add(loop);
            }
        }
        var energy = method(target, "energyOut", "()V");
        if (original(energy, neo ? "cb35e364b7087857899848f3" : "0aef4961f42817aecc0f1d7f")) calls.add(energy);
        var rainbow = method(target, "rainbowEnergyOut", "()V");
        if (original(rainbow, neo ? "ab60e3494f257702825d7fb4" : "3ec7a4b174656408f65cfcea")) calls.add(rainbow);
        if (calls.isEmpty()) return false;
        if (apply) {
            target.fields.add(new FieldNode(ACC_PRIVATE | ACC_STATIC | ACC_FINAL | ACC_SYNTHETIC, name, array, null, null));
            var initialize = new InsnList();
            initialize.add(new MethodInsnNode(INVOKESTATIC, "net/minecraft/core/Direction", "values", "()" + array, false));
            initialize.add(new FieldInsnNode(PUTSTATIC, target.name, name, array));
            init.instructions.insert(initialize);
            init.maxStack = Math.max(init.maxStack, 1);
            for (var loop : calls) {
                var site = uniqueCall(loop, INVOKESTATIC, "net/minecraft/core/Direction", "values", "()" + array);
                loop.instructions.set(site, new FieldInsnNode(GETSTATIC, target.name, name, array));
            }
        }
        return true;
    };

    static final Edit FACTORY_SLOTS = (target, apply) -> {
        var split = method(target, "split", "(ZII)V");
        if ((Runtime.version().feature() != 17 && Runtime.version().feature() != 21)
                || !original(split, "cf790ced03f8e7b4c5054c84", "990dc1272ed6f15df6384d85")) return false;
        if (apply) {
            String slots = "io/github/stannummc/stannum/compat/storage/FactorySlotCounts";
            var code = BytecodeInstructions.of(split).code();
            var insns = split.instructions;
            var construct = new InsnList();
            construct.add(new TypeInsnNode(NEW, slots));
            construct.add(new InsnNode(DUP));
            construct.add(new MethodInsnNode(INVOKESPECIAL, slots, "<init>", "()V", false));
            insns.insertBefore(code[54], construct);
            // The second empty HashMap is overwritten by getSplitCounts before any read.
            for (int index : new int[]{54, 56, 57, 83, 90, 92}) insns.remove(code[index]);
            insns.set(code[91], new MethodInsnNode(INVOKEVIRTUAL, slots, "put", "(II)V", false));
            insns.set(code[96], new MethodInsnNode(INVOKEVIRTUAL, slots, "isEmpty", "()Z", false));
            insns.set(code[100], new MethodInsnNode(INVOKEVIRTUAL, slots, "slots", "()[I", false));
            insns.remove(code[101]);
            insns.set(code[104], new MethodInsnNode(INVOKEVIRTUAL, slots, "counts", "()[I", false));
            insns.remove(code[105]);
            for (int i = 107; i <= 135; i++) insns.remove(code[i]);
            split.localVariables = null;
        }
        return true;
    };

    static final Edit OUTPUTS = (target, apply) -> {
        var transfer = method(target, "transferPower", "()V");
        boolean neo = original(transfer, "3d3e0038f60cce6bf6b9cf72");
        if (!neo && !original(transfer, "3678a151cdafad0bba67a653")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(transfer).code();
            int capacity = transfer.maxLocals++;
            int scratch = transfer.maxLocals++;
            int allocate = neo ? 29 : 27;
            int firstOutput = neo ? 145 : 66;
            // The reusable list belongs to this invocation, not to a world or a source.
            var start = new InsnList();
            start.add(new InsnNode(ACONST_NULL));
            start.add(new VarInsnNode(ASTORE, scratch));
            transfer.instructions.insert(start);
            transfer.instructions.remove(code[allocate]);
            transfer.instructions.remove(code[allocate + 1]);
            var init = code[allocate + 5];
            transfer.instructions.insertBefore(init, new MethodInsnNode(INVOKESTATIC, HELPERS, "capacity", "(I)I", false));
            transfer.instructions.insertBefore(init, new VarInsnNode(ISTORE, capacity));
            transfer.instructions.set(init, new InsnNode(ACONST_NULL));
            // Keep paths().size() per source. Only clear and prepare a list on its first positive demand.
            var ready = new LabelNode();
            var before = new InsnList();
            before.add(new VarInsnNode(ALOAD, 8));
            before.add(new JumpInsnNode(IFNONNULL, ready));
            before.add(new VarInsnNode(ALOAD, scratch));
            before.add(new VarInsnNode(ILOAD, capacity));
            before.add(new MethodInsnNode(INVOKESTATIC, HELPERS, "outputs",
                    "(Ljava/util/ArrayList;I)Ljava/util/ArrayList;", false));
            before.add(new InsnNode(DUP));
            before.add(new VarInsnNode(ASTORE, scratch));
            before.add(new VarInsnNode(ASTORE, 8));
            before.add(ready);
            transfer.instructions.insertBefore(code[firstOutput], before);
        }
        return true;
    };

    static final Edit OVERLOAD = (target, apply) -> {
        var burn = method(target, "burnOverloaded", "(Lnet/minecraft/world/level/Level;)V");
        if (!original(burn, "058f28aa112ed4a9fdacdb5f")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(burn).code();
            burn.instructions.set(code[10], new MethodInsnNode(INVOKESTATIC, HELPERS, "wires",
                    "(Lit/unimi/dsi/fastutil/objects/Object2DoubleMap;)Lit/unimi/dsi/fastutil/objects/ObjectIterator;", false));
            burn.instructions.remove(code[11]);
        }
        return true;
    };

    static final Edit FERMENT = (target, apply) -> sortSlots(target, apply, true);
    static final Edit SQUEEZE = (target, apply) -> sortSlots(target, apply, false);

    private static boolean sortSlots(ClassNode target, boolean apply, boolean ferment) {
        var process = ferment
                ? method(target, "enqueueNewProcesses",
                        "(Lblusunrize/immersiveengineering/api/multiblocks/blocks/env/IMultiblockContext;)Z")
                : method(target, "enqueueProcesses", "(L" + target.name + "$State;Lnet/minecraft/world/level/Level;)V");
        var priority = method(target, ferment ? "lambda$enqueueNewProcesses$1" : "lambda$enqueueProcesses$0",
                "([ILjava/lang/Integer;)I");
        if (!original(priority, ferment ? "b988b141c3cdaac9dccd1c0f" : "8c67c799303b522761937c0a")
                || !(ferment ? original(process, "1fa7e54a9e0a71b0712de8e1", "d4ea6cba9642e23a10db9674")
                : original(process, "d60fe7824be0e4db944b4db0", "979574951f0c2d42702a557b"))) return false;
        if (apply) {
            var code = BytecodeInstructions.of(process).code();
            // Only replace the final ordering of the already-counted slots. Preserve getQueue(),
            // all repeated indices, bounds exceptions, recipe reads and processor submissions.
            int sort = ferment ? 103 : 105;
            for (int i : new int[]{sort - 5, sort - 4, sort - 2, sort - 1}) process.instructions.remove(code[i]);
            process.instructions.set(code[sort], new MethodInsnNode(INVOKESTATIC, HELPERS, "sortSlots",
                    "([Ljava/lang/Integer;[I)V", false));
        }
        return true;
    }
}
