package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StoragePreviewPatch {
    private StoragePreviewPatch() {}

    private static final String LINK = "com.simibubi.create.content.logistics.packagerLink.PackagerLinkBlock";
    static final String OWNER = "com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedClientHandler";
    private static final String STATE = "net/minecraft/world/level/block/state/BlockState";

    static boolean supported(BytecodeProbe probe) {
        if (!PREVIEW.matches(probe, OWNER)) return false;
        boolean neo = probe.findClass(OWNER).version >= V21;
        return original(method(probe.findClass(LINK), neo ? "getShape" : "m_5940_",
                        "(L" + STATE + ";Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;"
                                + "Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"),
                        neo ? "8e3c1548ad4e9bb3224c4028" : "58e053119b9e0a05d6d15f16")
                && original(method(probe.findClass("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase"),
                        neo ? "getBlock" : "m_60734_", "()Lnet/minecraft/world/level/block/Block;"),
                        neo ? "2b2335e9c93f9b76e1528bd2" : "b2ba80daf9763bfe2a66d963")
                && original(method(probe.findClass("net.minecraft.world.phys.shapes.VoxelShape"),
                        neo ? "toAabbs" : "m_83299_", "()Ljava/util/List;"),
                        neo ? "cb256cac7a73d85f9fe989ed" : "49b0a97a53b81ac9f8dfe819");
    }

    static final Edit PREVIEW = (target, apply) -> {
        var tick = method(target, "tick", "()V");
        boolean neo = target.version >= V21;
        boolean latest = neo && original(tick, "e179a0c3ee26e4d6207fa2a3");
        if (!latest && !original(tick, neo ? "04579cd2aba048c92a530f7c" : "f03cc71ba2ef7573f12d287e")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(tick).code();
            int state = tick.maxLocals++;
            int boxes = tick.maxLocals++;
            int first = neo ? latest ? 76 : 77 : 75;
            var remember = new InsnList();
            remember.add(new InsnNode(DUP));
            remember.add(new VarInsnNode(ASTORE, state));
            tick.instructions.insert(code[neo ? 54 : 52], remember);
            // Only the stock link's fixed shape, only after vanilla visibility and range checks.
            var reset = new InsnList();
            var unknown = new LabelNode();
            reset.add(new InsnNode(ACONST_NULL));
            reset.add(new VarInsnNode(ASTORE, boxes));
            reset.add(new VarInsnNode(ALOAD, state));
            reset.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            reset.add(new LdcInsnNode(Type.getObjectType(STATE)));
            reset.add(new JumpInsnNode(IF_ACMPNE, unknown));
            reset.add(new VarInsnNode(ALOAD, state));
            reset.add(new MethodInsnNode(INVOKEVIRTUAL, STATE, neo ? "getBlock" : "m_60734_",
                    "()Lnet/minecraft/world/level/block/Block;", false));
            reset.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            reset.add(new LdcInsnNode(Type.getObjectType(LINK.replace('.', '/'))));
            reset.add(new JumpInsnNode(IF_ACMPNE, unknown));
            reset.add(new VarInsnNode(ALOAD, 7));
            reset.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/StorageCollections",
                    "standardShape", "(Ljava/lang/Object;)Z", false));
            reset.add(new JumpInsnNode(IFEQ, unknown));
            reset.add(code[first - 1].clone(null));
            reset.add(code[first].clone(null));
            reset.add(new VarInsnNode(ASTORE, boxes));
            reset.add(unknown);
            tick.instructions.insert(code[first - 3], reset);
            for (int call : new int[]{first, first + 4}) {
                var fallback = new LabelNode();
                var result = new LabelNode();
                var load = new InsnList();
                load.add(new VarInsnNode(ALOAD, boxes));
                load.add(new JumpInsnNode(IFNULL, fallback));
                load.add(new VarInsnNode(ALOAD, boxes));
                load.add(new JumpInsnNode(GOTO, result));
                load.add(fallback);
                tick.instructions.insertBefore(code[call - 1], load);
                tick.instructions.insert(code[call], result);
            }
        }
        return true;
    };
}
