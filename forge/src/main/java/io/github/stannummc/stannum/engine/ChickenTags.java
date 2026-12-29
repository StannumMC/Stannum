package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class ChickenTags {
    private static final String OWNER = "com/github/alexthe666/iceandfire/event/ServerEvents";
    private static final String REGISTRY = "net/minecraftforge/registries/ForgeRegistry";
    private static final String MANAGER = "net/minecraftforge/registries/tags/ITagManager";
    private static final String CREATE = "(Lnet/minecraft/resources/ResourceLocation;)Lnet/minecraft/tags/TagKey;";

    private ChickenTags() {}

    static MixinModule module() {
        return MixinModule.forMod("iceandfire_tags", "iceandfire", "Ice and Fire tags", "iceandfire")
                .anchors(OWNER.replace('/', '.'))
                .optInServerPatch("ChickenTagMixin", "stannum.chickenTagKey", ChickenTags::matches,
                        c -> edit(c, true)).build();
    }

    private static boolean matches(BytecodeProbe p) {
        var registry = p.findClass(REGISTRY);
        return original(method(registry, "tags", "()L" + MANAGER + ";"), "46244f72076190c2f6450832")
                && original(method(registry, "getRegistryKey", "()Lnet/minecraft/resources/ResourceKey;"),
                        "81c3792b12ee913ece37607f")
                && original(method(p.findClass(REGISTRY + "TagManager"), "createTagKey", CREATE),
                        "b5d5850b131201cc27fd2e6f") && edit(p.findClass(OWNER), false);
    }

    private static boolean edit(ClassNode c, boolean apply) {
        if (c == null || !OWNER.equals(c.name)) return false;
        var m = method(c, "isInEntityTag", "(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/world/entity/EntityType;)Z");
        if (!original(m, "8aa728628ed5d6361e97d4e2")
                || !original(method(c, "isChicken", "(Lnet/minecraft/world/entity/Entity;)Z"),
                            "be1bdc4b016a55e964ee0859")) return false;
        var call = uniqueCall(m, INVOKEINTERFACE, MANAGER, "createTagKey", CREATE);
        if (call == null) return false;
        if (apply) {
            m.instructions.set(call, new MethodInsnNode(INVOKESTATIC,
                    "io/github/stannummc/stannum/compat/ChickenTagKey", "get", "(L" + MANAGER + ";" + CREATE.substring(1), false));
        }
        return true;
    }
}
