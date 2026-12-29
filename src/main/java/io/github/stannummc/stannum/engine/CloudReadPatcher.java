package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class CloudReadPatcher {
    private static final String HOOK = "io/github/stannummc/stannum/compat/CloudAir";
    private static final String WORLD = "Lnet/minecraft/client/multiplayer/ClientLevel;";
    private static final String STATE = "Lnet/minecraft/world/level/block/state/BlockState;";
    private static final String READ = "(Lnet/minecraft/core/BlockPos;)" + STATE;
    private static final String CHUNK = "Lnet/minecraft/world/level/chunk/LevelChunk;";
    private static final String[] OWNERS = {"net.minecraft.world.level.Level", "net.minecraft.world.level.chunk.LevelChunk",
            "net.minecraft.client.multiplayer.ClientChunkCache", "net.minecraft.world.level.levelgen.Heightmap$Types",
            "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase",
            "net.minecraft.world.level.material.FluidState", "net.minecraft.world.level.material.EmptyFluid"};

    private CloudReadPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        if (!tick(p.findClass(ClientScanPatcher.CLOUDS), false)) return false;
        for (String owner : OWNERS) if (!mark(p.findClass(owner), false)) return false;
        var client = p.findClass("net.minecraft.client.multiplayer.ClientLevel");
        return original(method(client, "m_7726_", "()Lnet/minecraft/client/multiplayer/ClientChunkCache;"), "680d3e9599c778dcc86b5343")
                && method(client, "m_8055_", READ) == null
                && original(method(p.findClass("net.minecraft.world.level.chunk.EmptyLevelChunk"), "m_8055_", READ),
                "a21c5b6c3ce545055ce1aa7a");
    }

    static boolean mark(ClassNode n, boolean apply) {
        if (n == null || n.interfaces.contains(HOOK + "$Standard")) return false;
        boolean valid = switch (n.name) {
            case "net/minecraft/world/level/Level" -> original(method(n, "m_8055_", READ), "75b700e29f3bdb7e30169833")
                    && original(method(n, "m_6325_", "(II)" + CHUNK), "267a9cf6f2298a7ed6791d3d")
                    && original(method(n, "m_6522_", "(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;"),
                    "2c01d988fc2c16176f413a45");
            case "net/minecraft/world/level/chunk/LevelChunk" -> original(method(n, "m_8055_", READ), "0b9ef764049bab052d1f8bbd");
            case "net/minecraft/client/multiplayer/ClientChunkCache" -> original(method(n, "m_7587_",
                    "(IILnet/minecraft/world/level/chunk/ChunkStatus;Z)" + CHUNK),
                    "cd51cc622ca42609d8cb9fb8", "225ddb0d8f5c4028c8678cfa");
            case "net/minecraft/world/level/levelgen/Heightmap$Types" -> original(method(n, "<clinit>", "()V"), "2a2dfea97e0549252f3fa4b3")
                    && original(method(n, "m_64299_", "()Ljava/util/function/Predicate;"), "e0ed6f755868c2abd5017507")
                    && original(method(n, "m_284116_", "(" + STATE + ")Z"), "5855ebfed4cfa7df5d4f4cdb");
            case "net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase" ->
                    original(method(n, "m_280555_", "()Z"), "643bc9e9d86d294b4d37ed62")
                    && original(method(n, "m_280296_", "()Z"), "d7f32a0c8c0a27cda3268ca7")
                    && original(method(n, "m_60734_", "()Lnet/minecraft/world/level/block/Block;"), "b2ba80daf9763bfe2a66d963")
                    && original(method(n, "m_60819_", "()Lnet/minecraft/world/level/material/FluidState;"), "b1e0cc92182b6a75c9cebb3a");
            case "net/minecraft/world/level/material/FluidState" -> original(method(n, "m_76178_", "()Z"), "0dff5410b43ddaaf7836fc24")
                    && original(method(n, "m_76152_", "()Lnet/minecraft/world/level/material/Fluid;"), "ac78bcf8de3ca5768e372425");
            case "net/minecraft/world/level/material/EmptyFluid" -> original(method(n, "m_6759_", "()Z"), "172c0fedde66bb218475b2c5");
            default -> false;
        };
        return valid && (!apply || n.interfaces.add(HOOK + "$Standard"));
    }

    static boolean tick(ClassNode node, boolean apply) {
        var m = method(node, "clientTick", "(Lnet/minecraftforge/event/TickEvent$ClientTickEvent;)V");
        // The other allowed shape is F13-A, which edits a later particle loop.
        if (!original(m, "26c8cf26bc5b3beb3975188d", "8cfc53926302f52b25b72efc")) return false;
        if (!apply) return true;
        var code = of(m).code();
        int world = m.maxLocals++, air = m.maxLocals++, current = m.maxLocals++;
        var init = new MethodNode();
        init.visitVarInsn(ALOAD, 1);
        init.instructions.add(code[106].clone(null));
        init.visitInsn(DUP);
        init.visitVarInsn(ASTORE, world);
        init.visitMethodInsn(INVOKESTATIC, HOOK, "eligible", "(" + WORLD + ")" + STATE, false);
        init.visitVarInsn(ASTORE, air);
        m.instructions.insertBefore(code[28], init.instructions);
        var capture = new MethodNode();
        capture.visitInsn(DUP);
        capture.visitVarInsn(ASTORE, current);
        m.instructions.insert(code[108], capture.instructions);
        var choose = new MethodNode();
        Label again = new Label(), done = new Label();
        choose.visitVarInsn(ALOAD, air);
        choose.visitJumpInsn(IFNULL, again);
        choose.visitVarInsn(ALOAD, current);
        choose.visitVarInsn(ALOAD, air);
        choose.visitJumpInsn(IF_ACMPNE, again);
        choose.visitVarInsn(ALOAD, 1);
        choose.instructions.add(code[106].clone(null));
        choose.visitVarInsn(ALOAD, world);
        choose.visitJumpInsn(IF_ACMPNE, again);
        choose.visitVarInsn(ALOAD, current);
        choose.visitJumpInsn(GOTO, done);
        choose.visitLabel(again);
        for (int i = 116; i <= 119; i++) choose.instructions.add(code[i].clone(null));
        choose.visitLabel(done);
        m.instructions.insertBefore(code[116], choose.instructions);
        for (int i = 116; i <= 119; i++) m.instructions.remove(code[i]);
        m.maxStack++;
        return true;
    }
}
