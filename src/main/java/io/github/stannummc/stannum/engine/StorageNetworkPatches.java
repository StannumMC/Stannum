package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageNetworkPatches {
    private StorageNetworkPatches() {}

    static final String CORE = "net.p3pp3rf1y.sophisticatedcore.controller.ControllerBlockEntityBase";
    static final String STORAGE = "net.p3pp3rf1y.sophisticatedstorage.block.ControllerBlockEntity";
    static final String FLUID_HANDLER = "net.p3pp3rf1y.sophisticatedstorage.block.ControllerFluidHandler";
    static final String VARIABLE = "org.cyclops.integrateddynamics.api.evaluate.expression.VariableAdapter";

    private static final String HELPERS = "io/github/stannummc/stannum/compat/storage/StorageCollections";

    static final Edit REPRESENTATIVES = (target, apply) -> flatten(
            method(target, "getLoadedStorageRepresentatives", "()Ljava/util/List;"), apply,
            "44a6cc1764ff17f83b4803a8");

    static final Edit HANDLERS = (target, apply) -> flatten(
            method(target, "lambda$getExternalFluidHandler$0", "()Ljava/util/List;"), apply,
            "57b0a73f0e82e6526093a12b", "01107b0adfef63d4402a696e");

    private static boolean flatten(MethodNode method, boolean apply, String... signatures) {
        if (!original(method, signatures)) return false;
        // Only the verified Optional::stream site. Keep the supplier, both maps and both toList calls.
        var call = uniqueCall(method, INVOKEINTERFACE, "java/util/stream/Stream", "flatMap",
                "(Ljava/util/function/Function;)Ljava/util/stream/Stream;");
        if (call == null) return false;
        if (apply) method.instructions.set(call, new MethodInsnNode(INVOKESTATIC, HELPERS, "present",
                "(Ljava/util/stream/Stream;Ljava/util/function/Function;)Ljava/util/stream/Stream;", false));
        return true;
    }

    static final Edit SINGLE_TANK = (target, apply) -> {
        var tanks = method(target, "getTanks", "()I");
        boolean neo = original(tanks, "9fc068207a3f584e014e25ee");
        if (!neo && !original(tanks, "26269f7fc0876b32066afb92")) return false;
        if (apply) {
            // Always keep this call's freshly supplied list below the candidate. Unknown shapes
            // return to the original stream without asking the supplier again.
            String handler = (neo ? "net/neoforged/neoforge" : "net/minecraftforge") + "/fluids/capability/IFluidHandler";
            var fallback = new LabelNode();
            var guard = new InsnList();
            guard.add(new InsnNode(DUP));
            guard.add(new MethodInsnNode(INVOKESTATIC, HELPERS, "singleDelegate", "(Ljava/util/List;)Ljava/lang/Object;", false));
            guard.add(new InsnNode(DUP));
            guard.add(new TypeInsnNode(INSTANCEOF, handler));
            guard.add(new JumpInsnNode(IFEQ, fallback));
            guard.add(new InsnNode(SWAP));
            guard.add(new InsnNode(POP));
            guard.add(new TypeInsnNode(CHECKCAST, handler));
            guard.add(new MethodInsnNode(INVOKEINTERFACE, handler, "getTanks", "()I", true));
            guard.add(new InsnNode(IRETURN));
            guard.add(fallback);
            guard.add(new InsnNode(POP));
            tanks.instructions.insertBefore(BytecodeInstructions.of(tanks).code()[4], guard);
            tanks.maxStack = Math.max(3, tanks.maxStack);
        }
        return true;
    };

    static final Edit VARIABLES = (target, apply) ->
            original(method(target, "<init>", "()V"), "ce9255eef1b559a1b84d5e47")
                    && snapshot(method(target, "invalidate", "()V"), apply, "36b0a39c07714fb8d87316da");

    static boolean snapshot(MethodNode method, boolean apply, String signature) {
        if (!original(method, signature)) return false;
        var copy = uniqueCall(method, INVOKESTATIC, "com/google/common/collect/Lists",
                "newArrayList", "(Ljava/lang/Iterable;)Ljava/util/ArrayList;");
        var iter = uniqueCall(method, INVOKEVIRTUAL, "java/util/ArrayList", "iterator", "()Ljava/util/Iterator;");
        if (copy == null || iter == null) return false;
        if (apply) {
            method.instructions.set(copy, new MethodInsnNode(INVOKESTATIC, HELPERS, "snapshot",
                    "(Ljava/util/Collection;)Ljava/util/Iterator;", false));
            method.instructions.remove(iter);
        }
        return true;
    }
}
