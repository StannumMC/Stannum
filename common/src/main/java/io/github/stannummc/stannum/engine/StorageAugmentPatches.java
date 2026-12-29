package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageAugmentPatches {
    private StorageAugmentPatches() {}

    private static final String ROOT = "com.buuz135.industrial.block.";
    private static final String HELPER = "io/github/stannummc/stannum/compat/storage/MachinePredicates";
    private static final String FILTERS = "(Ljava/util/List;Ljava/util/function/Predicate;Ljava/util/function/Predicate;)";
    private static final String TYPE = "Lcom/hrznstudio/titanium/api/augment/IAugmentType;";
    private static final String LIST = "(" + TYPE + ")Ljava/util/List;";
    private static final String SLOTS = "(Ljava/util/function/Predicate;)Ljava/util/List;";
    static final String TRANSPORTER = ROOT + "transportstorage.tile.TransporterTile";
    static final String CRUSHER = ROOT + "agriculturehusbandry.tile.MobCrusherTile";
    static final String MACHINE = "com.hrznstudio.titanium.block.tile.MachineTile";

    static boolean supported(BytecodeProbe p) {
        // Only verified IF implementations. Leave unrelated Titanium machines and subclasses alone.
        for (String type : new String[]{CRUSHER, ROOT + "core.tile.LatexProcessingUnitTile"}) {
            int depth = 0;
            while (!MACHINE.equals(type)) {
                if (++depth > 6 || !type.startsWith(ROOT)) return false;
                var node = p.findClass(type);
                if (node == null || method(node, "getInstalledAugments", LIST) != null
                        || method(node, "getItemStackAugments", SLOTS) != null
                        || method(node, "getItemStackAugments", "()Ljava/util/List;") != null) return false;
                type = node.superName.replace('/', '.');
            }
        }
        return AUGMENTS.matches(p, MACHINE);
    }

    static final Edit CRUSH = (target, apply) -> {
        var work = method(target, "work", "()Lcom/buuz135/industrial/block/tile/IndustrialWorkingTile$WorkAction;");
        if (!original(work, "1ca0389b500fc936b3bd15e6", "e22d0967fd29f5d02133911a")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(work).code();
            for (int i : new int[]{11, 13, 15, 16, 18}) work.instructions.remove(code[i]);
            work.instructions.set(code[17], new MethodInsnNode(INVOKESTATIC, HELPER, "firstMob",
                    FILTERS + "Ljava/util/List;", false));
            work.maxStack = Math.max(work.maxStack, 3);
        }
        return true;
    };

    static final Edit AUGMENTS = (target, apply) -> {
        var test = method(target, "hasAugmentInstalled", "(" + TYPE + ")Z");
        var list = method(target, "getInstalledAugments", LIST);
        boolean transporter = target.name.equals(TRANSPORTER.replace('.', '/'));
        boolean direct = original(list, "338caf4dc49db67e106fc306");
        if (!original(test, transporter ? "cac8e5a84595fe52b9defa46" : "a4ef7c72dcb17511bb8b1aab")
                || !original(method(target, "lambda$getInstalledAugments$" + (transporter ? 2 : 1),
                        "(" + TYPE + "Lnet/minecraft/world/item/ItemStack;)Z"),
                        transporter ? "cb15ef9474d9b7c58c643aa8" : "8635ece5c54cfac6946e117c")) return false;
        var slots = method(target, "getItemStackAugments", direct ? SLOTS : "()Ljava/util/List;");
        if (direct) {
            if (!original(slots, "3c4d27c39835a3ae436cbefa")
                    || method(target, "stannum$hasAugment", "(Ljava/util/function/Predicate;)Z") != null) return false;
        } else if (!original(list, transporter ? "63b3cbce9b2e06ea43554acb" : "3c2786e5d5e7b940a1b2f1ca")
                || !original(slots, transporter ? "bfff1bded6be6ee5729a2821" : "c0677942394ca84a8b03333b")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(list).code();
            var fallback = new LabelNode();
            var prefix = new InsnList();
            prefix.add(new VarInsnNode(ALOAD, 0));
            if (transporter) {
                prefix.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
                prefix.add(new LdcInsnNode(org.objectweb.asm.Type.getObjectType(target.name)));
                prefix.add(new JumpInsnNode(IF_ACMPNE, fallback));
            } else {
                prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, "knownMachine", "(Ljava/lang/Object;)Z", false));
                prefix.add(new JumpInsnNode(IFEQ, fallback));
            }
            if (direct) {
                var has = directTest(slots);
                target.methods.add(has);
                for (int i = 0; i < 3; i++) prefix.add(code[i].clone(null));
                prefix.add(new MethodInsnNode(INVOKESPECIAL, target.name, has.name, has.desc, false));
            } else {
                // Original snapshot first. Preserve both original predicates, including the later
                // checks after a positive match. Public list-returning methods are unaffected.
                for (int i : new int[]{0, 1, 3, 5, 6}) prefix.add(code[i].clone(null));
                prefix.add(new MethodInsnNode(INVOKESTATIC, HELPER, "installed", FILTERS + "Z", false));
            }
            prefix.add(new InsnNode(IRETURN));
            prefix.add(fallback);
            test.instructions.insert(prefix);
            test.maxStack = Math.max(3, test.maxStack);
        }
        return true;
    };

    private static MethodNode directTest(MethodNode slots) {
        // NeoForge rereads each matching slot before recording a hit. Preserve the second
        // getStackInSlot, even if the predicate changed the inventory or it now throws.
        var test = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, "stannum$hasAugment",
                "(Ljava/util/function/Predicate;)Z", null, null);
        slots.accept(test);
        var code = BytecodeInstructions.of(test).code();
        var insns = test.instructions;
        insns.set(code[0], new InsnNode(ICONST_0));
        insns.remove(code[1]);
        insns.remove(code[2]);
        insns.set(code[3], new VarInsnNode(ISTORE, 2));
        insns.remove(code[20]);
        insns.set(code[25], new InsnNode(POP));
        insns.insertBefore(code[26], new InsnNode(ICONST_1));
        insns.set(code[26], new VarInsnNode(ISTORE, 2));
        insns.set(code[29], new VarInsnNode(ILOAD, 2));
        insns.set(code[30], new InsnNode(IRETURN));
        test.localVariables = null;
        return test;
    }
}
