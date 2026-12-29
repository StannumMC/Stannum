package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageCompassPatch {
    private StorageCompassPatch() {}

    private static final String UTILS = "com.chaosthedude.explorerscompass.util.StructureUtils";
    private static final String GROUP = "net/minecraft/world/level/levelgen/structure/StructureSet";
    private static final String LEVEL = "Lnet/minecraft/server/level/ServerLevel;";
    private static final String ARGS = "(" + LEVEL + "Lnet/minecraft/world/level/levelgen/structure/Structure;";
    private static final String KEY = ")Lnet/minecraft/resources/ResourceLocation;";
    private static final String INDEX = "io/github/stannummc/stannum/compat/storage/StructureGroups";
    private static final String LOOKUP = "stannum$firstStructureGroup";
    private static final String DESC = ARGS + "L" + INDEX + ";" + KEY;

    static MixinModule module() {
        return MixinModule.forMod("explorerscompass", "explorerscompass", "Explorer's Compass", "explorerscompass")
                .anchors(UTILS)
                .optInServerPatch("StructureGroupsMixin", "stannum.structureGroups",
                        StorageCompassPatch::supported, n -> TABLES.edit(n, true)).build();
    }

    private static boolean supported(BytecodeProbe p) {
        if (!TABLES.matches(p, UTILS)) return false;
        boolean neo = p.findClass(UTILS).version >= V21;
        String value = neo ? "value" : "m_203334_";
        String registry = "net.minecraft.core.MappedRegistry";
        return p.hasField(registry, neo ? "frozen" : "f_205845_", "Z")
                && original(method(p.findClass(registry), "iterator", "()Ljava/util/Iterator;"),
                        neo ? "36f28fbbd3e7f63f1319c7fe" : "f00eb6e107413565840bd3a6")
                && original(method(p.findClass(registry), neo ? "getKey" : "m_7981_",
                        "(Ljava/lang/Object;" + KEY), neo ? "fa5501d83690b351f2c7f896" : "19a413bc8fd55c080e2d97be")
                && original(method(p.findClass(GROUP.replace('/', '.')), neo ? "structures" : "f_210003_",
                        "()Ljava/util/List;"), neo ? "377c537cd6fdd69f0dd2e147" : "270279d5f807fbb81fb186d5")
                && original(method(p.findClass(GROUP.replace('/', '.') + "$StructureSelectionEntry"),
                        neo ? "structure" : "f_210026_", "()Lnet/minecraft/core/Holder;"),
                        neo ? "3b6b88710bf7bfd631d47193" : "d57ed7c670f3940fd227df68")
                && (neo || original(method(p.findClass("net.minecraft.core.Holder"), "get", "()Ljava/lang/Object;"),
                        "8cf9f39008abba8cc36b87fc"))
                && original(method(p.findClass("net.minecraft.core.Holder$Direct"), value, "()Ljava/lang/Object;"),
                        neo ? "08c02fad05405409bd989935" : "6e09f4704f619bd513368e48")
                && original(method(p.findClass("net.minecraft.core.Holder$Reference"), value, "()Ljava/lang/Object;"),
                        neo ? "fb090426fa90b38b84676f4f" : "ab89cc90ac677b72e3fa0480")
                && p.hasMethod("net.minecraft.util.thread.BlockableEventLoop", neo ? "isSameThread" : "m_18695_", "()Z")
                && p.hasMethod(StorageColonyPatches.hooks(neo).replace('/', '.'), "getCurrentServer",
                        "()Lnet/minecraft/server/MinecraftServer;");
    }

    static final Edit TABLES = (target, apply) -> {
        boolean neo = target.version >= V21;
        var forward = method(target, "getStructureKeysToTypeKeys", "(" + LEVEL + ")Ljava/util/Map;");
        var reverse = method(target, "getTypeKeysToStructureKeys", "(" + LEVEL + ")Lcom/google/common/collect/ListMultimap;");
        var group = method(target, "getTypeForStructure", ARGS + KEY);
        if (method(target, LOOKUP, DESC) != null || !original(forward, "37e2d721026742f86c81cd7c")
                || ((neo || target.methods.stream().anyMatch(m -> m.name.equals("getTypeKeysToStructureKeys")))
                && !original(reverse, "15d1d201257e4a84fc2e24b5"))
                || !original(group, neo ? "38f5de09e0a8dda16eb9bfd0" : "67b4b7c2051234653b7f69f2")
                || !original(method(target, "getStructureSetRegistry", "(" + LEVEL + ")Lnet/minecraft/core/Registry;"),
                        neo ? "ee0dd9b19e35e8d95e4e2f6f" : "15df9c786da9bc8d0b3064a0")) return false;
        if (apply) {
            var indexed = new MethodNode(ACC_PRIVATE | ACC_STATIC | ACC_SYNTHETIC, LOOKUP, DESC, null, null);
            group.accept(indexed);
            prepareLookup(indexed);
            target.methods.add(indexed);
            redirect(forward, 21, neo);
            if (reverse != null) redirect(reverse, 16, neo);
        }
        return true;
    };

    private static void redirect(MethodNode builder, int index, boolean neo) {
        var call = (MethodInsnNode) BytecodeInstructions.of(builder).code()[index];
        int local = builder.maxLocals++;
        var init = new InsnList();
        var ready = new LabelNode();
        init.add(new InsnNode(ACONST_NULL));
        init.add(new VarInsnNode(ASTORE, local));
        init.add(new MethodInsnNode(INVOKESTATIC, StorageColonyPatches.hooks(neo), "getCurrentServer",
                "()Lnet/minecraft/server/MinecraftServer;", false));
        init.add(new VarInsnNode(ASTORE, 1));
        init.add(new VarInsnNode(ALOAD, 1));
        init.add(new JumpInsnNode(IFNULL, ready));
        init.add(new VarInsnNode(ALOAD, 1));
        init.add(new MethodInsnNode(INVOKEVIRTUAL, "net/minecraft/server/MinecraftServer",
                neo ? "isSameThread" : "m_18695_", "()Z", false));
        init.add(new JumpInsnNode(IFEQ, ready));
        init.add(new TypeInsnNode(NEW, INDEX));
        init.add(new InsnNode(DUP));
        init.add(new MethodInsnNode(INVOKESPECIAL, INDEX, "<init>", "()V", false));
        init.add(new VarInsnNode(ASTORE, local));
        init.add(ready);
        builder.instructions.insert(init);

        var invoke = new InsnList();
        var original = new LabelNode();
        var done = new LabelNode();
        invoke.add(new VarInsnNode(ALOAD, local));
        invoke.add(new JumpInsnNode(IFNULL, original));
        invoke.add(new VarInsnNode(ALOAD, local));
        invoke.add(new MethodInsnNode(INVOKESTATIC, call.owner, LOOKUP, DESC, false));
        invoke.add(new JumpInsnNode(GOTO, done));
        invoke.add(original);
        builder.instructions.insertBefore(call, invoke);
        builder.instructions.insert(call, done);
        builder.maxStack++;
    }

    private static void prepareLookup(MethodNode lookup) {
        var code = BytecodeInstructions.of(lookup).code();
        for (var op : code) if (op instanceof VarInsnNode v && v.var >= 2) v.var++;
        lookup.localVariables = null;
        lookup.parameters = null;
        int holder = ++lookup.maxLocals;
        lookup.maxLocals++;
        lookup.maxStack = Math.max(5, lookup.maxStack);
        // Keep getStructureSetRegistry on each lookup. Never call equals or resolve a holder
        // early. Until all groups have been examined, an unknown structure takes the full scan.
        var hit = new InsnList();
        var miss = new LabelNode();
        var group = new LabelNode();
        var none = new LabelNode();
        hit.add(new VarInsnNode(ALOAD, 2));
        hit.add(new VarInsnNode(ALOAD, 3));
        hit.add(new VarInsnNode(ALOAD, 1));
        hit.add(new MethodInsnNode(INVOKEVIRTUAL, INDEX, "lookup",
                "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
        hit.add(new TypeInsnNode(CHECKCAST, GROUP));
        hit.add(new VarInsnNode(ASTORE, 5));
        hit.add(new VarInsnNode(ALOAD, 5));
        hit.add(new JumpInsnNode(IFNONNULL, group));
        hit.add(new VarInsnNode(ALOAD, 2));
        hit.add(new MethodInsnNode(INVOKEVIRTUAL, INDEX, "complete", "()Z", false));
        hit.add(new JumpInsnNode(IFEQ, miss));
        hit.add(new JumpInsnNode(GOTO, none));
        hit.add(miss);
        lookup.instructions.insert(code[2], hit);
        lookup.instructions.insertBefore(code[31], group);
        var list = new InsnList();
        list.add(new InsnNode(DUP));
        list.add(new VarInsnNode(ALOAD, 2));
        list.add(new InsnNode(SWAP));
        list.add(new MethodInsnNode(INVOKEVIRTUAL, INDEX, "checkMembers", "(Ljava/lang/Object;)V", false));
        lookup.instructions.insert(code[14], list);
        var save = new InsnList();
        save.add(new InsnNode(DUP));
        save.add(new VarInsnNode(ASTORE, holder));
        lookup.instructions.insert(code[25], save);
        var record = new InsnList();
        record.add(new InsnNode(DUP));
        record.add(new VarInsnNode(ALOAD, 2));
        record.add(new InsnNode(SWAP));
        record.add(new VarInsnNode(ALOAD, holder));
        record.add(new VarInsnNode(ALOAD, 5));
        record.add(new MethodInsnNode(INVOKEVIRTUAL, INDEX, "record",
                "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V", false));
        lookup.instructions.insert(code[27], record);
        var finish = new InsnList();
        finish.add(new VarInsnNode(ALOAD, 2));
        finish.add(new MethodInsnNode(INVOKEVIRTUAL, INDEX, "finished", "()V", false));
        finish.add(none);
        lookup.instructions.insertBefore(code[37], finish);
    }
}
