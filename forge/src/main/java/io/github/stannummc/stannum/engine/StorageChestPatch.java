package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageChestPatch {
    private StorageChestPatch() {}

    private static final String CHEST = "tech.thatgravyboat.ironchests.client.ChestRenderer";
    private static final String POSE = "Lcom/mojang/blaze3d/vertex/PoseStack;";
    private static final String ROTATION = "Lorg/joml/Quaternionf;";
    private static final String TAIL = "FLnet/minecraft/client/renderer/MultiBufferSource;I";
    private static final String ITEM = "(DDDLnet/minecraft/world/item/ItemStack;" + POSE + TAIL;
    private static final String REUSE = ITEM + "F" + ROTATION + ")" + ROTATION;

    static MixinModule module() {
        return MixinModule.forMod("ironchests_items", "ironchests", "Iron Chests: Restocked", "ironchests")
                .anchors(CHEST)
                .optInPatch("ChestItemRotationMixin", "stannum.chestItemRotation", p ->
                        original(method(p.findClass("com.mojang.math.Axis"), "m_252977_", "(F)" + ROTATION),
                                "6df01d3792722dc952735366")
                                && original(method(p.findClass("com.mojang.blaze3d.vertex.PoseStack"), "m_252781_",
                                        "(" + ROTATION + ")V"), "8b0feebc67e05544818e5811")
                                && ROTATE.matches(p, CHEST), n -> ROTATE.edit(n, true))
                .build();
    }

    static final Edit ROTATE = (target, apply) -> {
        var loop = method(target, "renderItems", "(" + POSE
                + "Ltech/thatgravyboat/ironchests/common/blocks/GenericChestBlockEntity;" + TAIL + ")V");
        var item = method(target, "renderItem", ITEM + ")V");
        String name = "stannum$renderRotated";
        if (method(target, name, REUSE) != null || !original(loop, "a0a54f57b4f458aaf5a84c9a")
                || !original(item, "20a3b00bdaf7a2068216c488")) return false;
        if (apply) {
            var copy = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, name, REUSE, null, null);
            item.accept(copy);
            copy.parameters = null;
            var body = BytecodeInstructions.of(copy).code();
            for (var insn : body) if (insn instanceof VarInsnNode v && v.var == 12) v.var = 14;
            copy.maxLocals = 15;
            copy.localVariables = null;
            var args = new InsnList();
            args.add(new VarInsnNode(ALOAD, 8));
            args.add(new VarInsnNode(FLOAD, 12));
            args.add(new VarInsnNode(ALOAD, 13));
            copy.instructions.insertBefore(body[18], args);
            copy.instructions.set(body[18], new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/storage/ChestRotation", "rotation",
                    "(Lcom/mojang/math/Axis;F" + POSE + "F" + ROTATION + ")" + ROTATION, false));
            copy.instructions.insertBefore(body[19], new InsnNode(DUP));
            copy.instructions.insertBefore(body[19], new VarInsnNode(ASTORE, 13));
            copy.instructions.insertBefore(body[33], new VarInsnNode(ALOAD, 13));
            copy.instructions.set(body[33], new InsnNode(ARETURN));
            copy.maxStack = Math.max(6, copy.maxStack);
            target.methods.add(copy);

            // Call-local state only. Both layers continue reading the clock for every item.
            int previous = loop.maxLocals++;
            int rotation = loop.maxLocals++;
            int current = loop.maxLocals++;
            var code = BytecodeInstructions.of(loop).code();
            var start = new InsnList();
            start.add(new InsnNode(FCONST_0));
            start.add(new VarInsnNode(FSTORE, previous));
            start.add(new InsnNode(ACONST_NULL));
            start.add(new VarInsnNode(ASTORE, rotation));
            loop.instructions.insert(start);
            for (int call : new int[]{54, 86}) {
                var remember = new InsnList();
                remember.add(new InsnNode(DUP));
                remember.add(new VarInsnNode(FSTORE, current));
                loop.instructions.insert(code[call - 3], remember);
                var extra = new InsnList();
                extra.add(new VarInsnNode(FLOAD, previous));
                extra.add(new VarInsnNode(ALOAD, rotation));
                loop.instructions.insertBefore(code[call], extra);
                var invoke = new MethodInsnNode(INVOKESPECIAL, target.name, name, REUSE, false);
                loop.instructions.set(code[call], invoke);
                var update = new InsnList();
                update.add(new VarInsnNode(ASTORE, rotation));
                update.add(new VarInsnNode(FLOAD, current));
                update.add(new VarInsnNode(FSTORE, previous));
                loop.instructions.insert(invoke, update);
            }
            loop.maxStack += 2;
        }
        return true;
    };
}
