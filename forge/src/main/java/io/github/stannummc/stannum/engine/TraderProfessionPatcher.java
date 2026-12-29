package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class TraderProfessionPatcher {
    static final String TARGET = "de.maxhenkel.easyvillagers.blocks.tileentity.TraderTileentityBase";
    private static final String PROFESSION = "Lnet/minecraft/world/entity/npc/VillagerProfession;";
    private static final String FORGE = "net/minecraftforge/registries/";

    private TraderProfessionPatcher() {}

    static boolean compatible(BytecodeProbe p) {
        var registry = p.findClass(FORGE + "ForgeRegistry");
        return edit(p.findClass(TARGET), false)
                && original(method(registry, "getValues", "()Ljava/util/Collection;"), "fb1832b4418c7cbb6ead6d76")
                && original(method(registry, "<init>", "(L" + FORGE + "RegistryManager;Lnet/minecraft/resources/ResourceLocation;L"
                + FORGE + "RegistryBuilder;)V"), "e8633495d8921144a1f09389");
    }

    static boolean edit(ClassNode node, boolean apply) {
        var m = method(node, "lambda$getWorkstationProfession$1", "(Lnet/minecraft/core/Holder;)Ljava/util/Optional;");
        if (!original(m, "dd31d8be8058d966dfd5a145") || !original(method(node, "getWorkstationProfession", "()" + PROFESSION),
                "cb34938bab6655071a4a1a1b") || !original(method(node, "lambda$getWorkstationProfession$0",
                "(Lnet/minecraft/core/Holder;" + PROFESSION + ")Z"), "0a0f239b4b9982cae58bbe51")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var fast = new MethodNode();
        Label slow = new Label();
        fast.visitInsn(DUP);
        fast.visitVarInsn(ASTORE, 1);
        GameplayGuards.exact(fast, 1, FORGE + "ForgeRegistry", slow);
        fast.instructions.add(code[1].clone(null));
        fast.instructions.add(code[3].clone(null));
        fast.instructions.add(code[4].clone(null));
        fast.visitMethodInsn(INVOKESTATIC, "io/github/stannummc/stannum/compat/GameplayCollections", "first",
                "(Ljava/util/Collection;Ljava/util/function/Predicate;)Ljava/util/Optional;", false);
        fast.visitInsn(ARETURN);
        fast.visitLabel(slow);
        m.instructions.insert(code[0], fast.instructions);
        m.maxStack = Math.max(m.maxStack, 3);
        m.maxLocals = Math.max(m.maxLocals, 2);
        return true;
    }
}
