package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageApotheosisPatch {
    private StorageApotheosisPatch() {}

    private static final String OWNER = "dev.shadowsoffire.apotheosis.adventure.client.AdventureModuleClient";
    private static final String BUFFER = "net.minecraft.client.renderer.MultiBufferSource";
    private static final String BUILDER = "Lcom/mojang/blaze3d/vertex/BufferBuilder;";
    private static final String SOURCE = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;";

    static MixinModule module() {
        return MixinModule.forMod("apotheosis_bosses", "apotheosis", "Apotheosis Bosses", "apotheosis")
                .anchors(OWNER)
                .optInPatch("BossSpawnsMixin", "stannum.apotheosisBossSpawns", p ->
                        SPAWNS.matches(p, OWNER)
                                && original(method(p.findClass(BUFFER), "m_109898_", "(" + BUILDER + ")" + SOURCE),
                                        "ece15bb6b9cbfbd3d589655a")
                                && original(method(p.findClass(BUFFER), "m_109900_",
                                        "(Ljava/util/Map;" + BUILDER + ")" + SOURCE), "179981ad64c19517688bfea3")
                                && original(method(p.findClass(BUFFER + "$BufferSource"), "<init>",
                                        "(" + BUILDER + "Ljava/util/Map;)V"), "26f1a4a241285b9d1e05e135")
                                && original(method(p.findClass(BUFFER + "$BufferSource"), "m_109911_", "()V"),
                                        "051fe9ff8e2626257e779435")
                                && p.hasMethod("com.mojang.blaze3d.systems.RenderSystem", "isOnRenderThread", "()Z"),
                        n -> SPAWNS.edit(n, true)).build();
    }

    static final Edit SPAWNS = (target, apply) -> {
        var render = method(target, "render", "(Lnet/minecraftforge/client/event/RenderLevelStageEvent;)V");
        if (!original(render, "517fa0a070aecc95b22d9149")) return false;
        if (apply) {
            var code = BytecodeInstructions.of(render).code();
            var normal = new LabelNode();
            var empty = new InsnList();
            empty.add(new MethodInsnNode(INVOKESTATIC, "com/mojang/blaze3d/systems/RenderSystem",
                    "isOnRenderThread", "()Z", false));
            empty.add(new JumpInsnNode(IFEQ, normal));
            empty.add(code[18].clone(null));
            empty.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/storage/StorageCollections",
                    "knownEmpty", "(Ljava/util/List;)Z", false));
            empty.add(new JumpInsnNode(IFEQ, normal));
            // Keep the concrete tessellator lookup and Minecraft/player access. Only the original
            // empty local immediate buffer and its matching endBatch are unnecessary.
            empty.add(new InsnNode(POP));
            for (int i = 12; i < 15; i++) empty.add(code[i].clone(null));
            empty.add(new InsnNode(RETURN));
            empty.add(normal);
            render.instructions.insertBefore(code[10], empty);
        }
        return true;
    };
}
