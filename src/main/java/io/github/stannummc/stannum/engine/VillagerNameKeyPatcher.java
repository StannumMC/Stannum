package io.github.stannummc.stannum.engine;

import java.util.List;
import org.objectweb.asm.tree.*;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class VillagerNameKeyPatcher {
    private static final String VILLAGER = "net.minecraft.world.entity.npc.Villager";
    private static final String ID = "net/minecraft/resources/ResourceLocation";
    private static final String TEXT = "Ljava/lang/String;";

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(VILLAGER, "m_5677_", "()Lnet/minecraft/network/chat/Component;",
                m -> findKey(m) >= 0) != null;
    }

    static boolean patch(ClassNode target) {
        for (MethodNode m : target.methods) {
            int start = findKey(m);
            if (start < 0) continue;
            var code = BytecodeInstructions.of(m).code();
            var list = new InsnList();
            list.add(new VarInsnNode(ALOAD, 1));
            list.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/compat/VillagerNameKeys",
                    "resolve", "(" + TEXT + "L" + ID + ";)" + TEXT, false));
            m.instructions.insertBefore(code[start], list);
            var current = code[start];
            var stop = code[start + 12].getNext();
            while (current != stop) {
                var next = current.getNext();
                m.instructions.remove(current);
                current = next;
            }
            return true;
        }
        return false;
    }

    private static int findKey(MethodNode m) {
        if (!m.name.equals("m_5677_") || !m.desc.equals("()Lnet/minecraft/network/chat/Component;")
                || (m.tryCatchBlocks != null && !m.tryCatchBlocks.isEmpty())) return -1;
        var b = BytecodeInstructions.of(m);
        if (b.code().length != 24) return -1;
        return b.matches(0, List.of(member(GETSTATIC, "net/minecraftforge/registries/ForgeRegistries", "VILLAGER_PROFESSIONS",
                        "Lnet/minecraftforge/registries/IForgeRegistry;"), variable(ALOAD, 0),
                member(INVOKEVIRTUAL, VILLAGER, "m_7141_", "()Lnet/minecraft/world/entity/npc/VillagerData;"),
                member(INVOKEVIRTUAL, "net/minecraft/world/entity/npc/VillagerData", "m_35571_",
                        "()Lnet/minecraft/world/entity/npc/VillagerProfession;"),
                member(INVOKEINTERFACE, "net/minecraftforge/registries/IForgeRegistry", "getKey",
                        "(Ljava/lang/Object;)L" + ID + ";"), variable(ASTORE, 1), variable(ALOAD, 0),
                member(INVOKEVIRTUAL, VILLAGER, "m_6095_", "()Lnet/minecraft/world/entity/EntityType;"),
                member(INVOKEVIRTUAL, "net/minecraft/world/entity/EntityType", "m_20675_", "()" + TEXT),
                n -> n instanceof LdcInsnNode ldc && "minecraft".equals(ldc.cst), variable(ALOAD, 1),
                member(INVOKEVIRTUAL, ID, "m_135827_", "()" + TEXT),
                member(INVOKEVIRTUAL, "java/lang/String", "equals", "(Ljava/lang/Object;)Z"), opcode(IFNE)))
                && b.jumpsTo(13, 18) && b.matches(14, List.of(variable(ALOAD, 1),
                member(INVOKEVIRTUAL, ID, "m_135827_", "()" + TEXT), n -> concat(n, "(" + TEXT + ")" + TEXT, "\u0001."), opcode(GOTO)))
                && b.jumpsTo(17, 19) && b.code()[18] instanceof LdcInsnNode empty && "".equals(empty.cst)
                && b.matches(19, List.of(variable(ALOAD, 1), member(INVOKEVIRTUAL, ID, "m_135815_", "()" + TEXT),
                n -> concat(n, "(" + TEXT + TEXT + TEXT + ")" + TEXT, "\u0001.\u0001\u0001"),
                member(INVOKESTATIC, "net/minecraft/network/chat/Component", "m_237115_",
                        "(" + TEXT + ")Lnet/minecraft/network/chat/MutableComponent;"), opcode(ARETURN))) ? 9 : -1;
    }

    private static boolean concat(AbstractInsnNode n, String desc, String recipe) {
        return n instanceof InvokeDynamicInsnNode call && call.desc.equals(desc) && call.bsmArgs.length == 1
                && call.bsm.getOwner().equals("java/lang/invoke/StringConcatFactory")
                && call.bsm.getName().equals("makeConcatWithConstants") && recipe.equals(call.bsmArgs[0]);
    }
}
