package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;

import static org.objectweb.asm.Opcodes.*;

/** Register only known caches as they initialize, without loading optional mods on shutdown. */
final class ServerCachePatcher {
    private static final String ALEX = "com.github.alexthe666.alexsmobs.";
    private static final String MAP = "Ljava/util/Map;";
    private static final String TRACKER = "io/github/stannummc/stannum/compat/StoppedServerCaches";

    static final RenderTarget CITADEL = new RenderTarget("com.github.alexthe666.citadel.server.world.CitadelServerData",
            c -> resolve(c, "dataMap", "edfcbccc4a311490ffdb1748", "get",
                    "(Lnet/minecraft/server/MinecraftServer;)L" + c.name + ";", "edfa300425392fd42aa33340"));
    static final RenderTarget WORLD = new RenderTarget(ALEX + "world.AMWorldData",
            c -> resolve(c, "dataMap", "7061f71c562639214adb0eeb", "get",
                    "(Lnet/minecraft/world/level/Level;)L" + c.name + ";", "e97d7514d6138ac759f6ccf8"));
    static final RenderTarget WHALES = new RenderTarget(ALEX + "event.ServerEvents",
            c -> resolve(c, "BEACHED_CACHALOT_WHALE_SPAWNER_MAP", "11a03e198a3d852e1d4c69d2", "onServerTick",
                    "(Lnet/minecraftforge/event/TickEvent$LevelTickEvent;)V", "eed8c57e77f493e65cd5fb44"));

    private ServerCachePatcher() {}

    private static Runnable resolve(ClassNode owner, String field, String initializer,
                                    String name, String desc, String consumer) {
        var init = BytecodeMatch.method(owner, "<clinit>", "()V");
        if (!BytecodeMatch.original(init, initializer)
                || !BytecodeMatch.original(BytecodeMatch.method(owner, name, desc), consumer)
                || owner.fields.stream().noneMatch(f -> field.equals(f.name) && MAP.equals(f.desc)
                && (f.access & (ACC_PRIVATE | ACC_STATIC)) == (ACC_PRIVATE | ACC_STATIC))) return null;
        var code = BytecodeInstructions.of(init).code();
        var end = code[code.length - 1];
        if (end.getOpcode() != RETURN) return null;
        return () -> {
            var track = new InsnList();
            track.add(new FieldInsnNode(GETSTATIC, owner.name, field, MAP));
            track.add(new MethodInsnNode(INVOKESTATIC, TRACKER, "track", "(" + MAP + ")V", false));
            init.instructions.insertBefore(end, track);
        };
    }
}
