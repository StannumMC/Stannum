package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ShoulderEntityPatcher {
    static final String HANDLER = "fuzs.mutantmonsters.handler.PlayerEventsHandler";
    static final String LAYER = "fuzs.mutantmonsters.client.renderer.entity.layers.CreeperMinionShoulderLayer";
    private static final String ID = "net/minecraft/resources/ResourceLocation";
    private static final String PARSER = "io/github/stannummc/stannum/compat/VerifiedShoulderId";
    private static final String PLAYER = "Lnet/minecraft/world/entity/player/Player;";
    private static final String LOOKUP = "(Ljava/lang/String;)Ljava/util/Optional;";

    private ShoulderEntityPatcher() {}

    static boolean compatible(BytecodeProbe p, boolean client) {
        if (!consumer(p.findClass(client ? LAYER : HANDLER), client, false) || !parser(p.findClass(ID), false)) return false;
        String registries = "net/minecraftforge/registries/";
        return original(method(p.findClass("net.minecraft.world.entity.EntityType"), "m_20632_", LOOKUP), "2eec1007dcb47fd3cfc0a5b4")
                && original(method(p.findClass(registries + "NamespacedWrapper"), "m_6612_", "(L" + ID + ";)Ljava/util/Optional;"),
                "205d60efbe42766a506dd908")
                && original(method(p.findClass(registries + "ForgeRegistry"), "getRaw", "(L" + ID + ";)Ljava/lang/Object;"),
                "cf8f5a66a38eacd4d5f63b71");
    }

    static boolean parser(ClassNode node, boolean apply) {
        String pair = "(Ljava/lang/String;Ljava/lang/String;)";
        if (node == null || !ID.equals(node.name) || node.interfaces.contains(PARSER)
                || !original(method(node, "m_135820_", "(Ljava/lang/String;)L" + ID + ";"), "6cd6d6a2926ef68a7679dbdc")
                || !original(method(node, "<init>", "(Ljava/lang/String;)V"), "260c6f0b847d28e8bda93bd1")
                || !original(method(node, "<init>", "([Ljava/lang/String;)V"), "49b0731a1266e54620654c27")
                || !original(method(node, "<init>", pair + "V"), "f327ec7eebbdc410a3877ed8")
                || !original(method(node, "m_135832_", "(Ljava/lang/String;C)[Ljava/lang/String;"), "25a26f353c4a2b8a92b3005a")
                || !original(method(node, "m_245413_", pair + "Ljava/lang/String;"), "9e06f5adfb3b4b6b0d774524")
                || !original(method(node, "m_245185_", pair + "Ljava/lang/String;"), "39ecb4be2e9c4bd0fb520e37")
                || !original(method(node, "m_135841_", "(Ljava/lang/String;)Z"), "80ad2dfa23fdc2545981ede9")
                || !original(method(node, "m_135843_", "(Ljava/lang/String;)Z"), "38e39375cbbd38f2af579b14")) return false;
        return !apply || node.interfaces.add(PARSER);
    }

    static boolean consumer(ClassNode node, boolean client, boolean apply) {
        var m = client ? method(node, "renderCreeperMinion",
                "(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I" + PLAYER + "FFFFFFZ)V")
                : method(node, "playShoulderEntitySound", "(" + PLAYER + "Lnet/minecraft/nbt/CompoundTag;)V");
        if (!original(m, client ? "44b50f28e2f858825dc51933" : "36a5b343d3bd2cb11f4199a9")) return false;
        var call = uniqueCall(m, INVOKESTATIC, "net/minecraft/world/entity/EntityType", "m_20632_", LOOKUP);
        if (call == null) return false;
        if (apply) m.instructions.set(call, new MethodInsnNode(INVOKESTATIC, PARSER, "lookup", LOOKUP, true));
        return true;
    }
}
