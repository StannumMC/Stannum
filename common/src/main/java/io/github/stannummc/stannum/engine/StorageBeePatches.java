package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageBeePatches {
    private StorageBeePatches() {}

    static final String CENTRIFUGE = "cy.jdkdigital.productivebees.common.block.entity.CentrifugeBlockEntity";
    private static final String HELPER = "io/github/stannummc/stannum/compat/storage/MachinePredicates";
    private static final String QUERY = "(Lnet/minecraft/world/phys/AABB;)Ljava/util/List;";

    static final Edit CAPTURE = (target, apply) -> {
        var capture = method(target, "getCaptureItems", "()Ljava/util/List;");
        boolean neo = original(capture, "0b856e5dcd173eebe443b6df");
        if (!neo && !original(capture, "5a86082a8d83788290ff4d73")) return false;
        var lambda = method(target, "lambda$getCaptureItems$" + (neo ? 0 : 6),
                "(Lnet/minecraft/world/phys/AABB;)Ljava/util/stream/Stream;");
        String name = "stannum$captureItemsInBox";
        if (!original(lambda, neo ? "40dc9d4cd5469f0c0dd8ee82" : "1890ca204f1ae07bc742380f")
                || method(target, name, QUERY) != null) return false;
        if (apply) {
            // Preserve the exact per-box world query. Remove only its final List.stream().
            var query = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, name, QUERY, null, null);
            lambda.accept(query);
            query.instructions.remove(BytecodeInstructions.of(query).code()[19]);
            target.methods.add(query);
            var code = BytecodeInstructions.of(capture).code();
            var factory = (InvokeDynamicInsnNode) code[13].clone(null);
            factory.bsmArgs = factory.bsmArgs.clone();
            factory.bsmArgs[1] = new Handle(H_INVOKEVIRTUAL, target.name, name, QUERY, false);
            factory.bsmArgs[2] = Type.getMethodType(QUERY);
            var loop = new InsnList();
            var fallback = new LabelNode();
            loop.add(new InsnNode(DUP));
            loop.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            loop.add(new LdcInsnNode(Type.getType("Ljava/util/ArrayList;")));
            loop.add(new JumpInsnNode(IF_ACMPNE, fallback));
            loop.add(new VarInsnNode(ALOAD, 0));
            loop.add(factory);
            loop.add(new MethodInsnNode(INVOKESTATIC, HELPER, "capture",
                    "(Ljava/util/List;Ljava/util/function/Function;)Ljava/util/List;", false));
            loop.add(new InsnNode(ARETURN));
            loop.add(fallback);
            capture.instructions.insertBefore(code[11], loop);
            capture.maxStack = Math.max(capture.maxStack, 3);
        }
        return true;
    };
}
