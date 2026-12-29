package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class TargetSelectionPatcher {
    static final String AGGRO = "com.aetherteam.aether.entity.ai.goal.MostDamageTargetGoal";
    private static final String AI = "com.github.alexthe666.alexsmobs.entity.ai.";
    static final String SHRIMP = AI + "MantisShrimpAIBreakBlocks";
    static final String CREATURE = AI + "CreatureAITargetItems";
    static final String ENDER = AI + "EndergradeAITargetItems";
    private static final String GIFT = "cn.star.afop.mixin.alexsmobs.";
    private static final String HOOK = "io/github/stannummc/stannum/compat/TargetSelection";
    private static final String MOB = "Lnet/minecraft/world/entity/Entity;";
    private static final String POS = "Lnet/minecraft/core/BlockPos;";
    private static final String OBJECTS = "it/unimi/dsi/fastutil/objects/";
    private static final String MAP = OBJECTS + "Object2DoubleOpenHashMap";
    private static final String ENTRY = "L" + OBJECTS + "Object2DoubleMap$Entry;";
    private static final String BOX = "Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;";

    private TargetSelectionPatcher() {}

    static boolean shrimpCompatible(BytecodeProbe p) {
        if (p.findClass(GIFT + "MantisShrimpSearchMixin") != null || !shrimp(p.findClass(SHRIMP), false)) return false;
        var pos = p.findClass("net.minecraft.core.BlockPos");
        var it = p.findClass("net.minecraft.core.BlockPos$3");
        return original(method(pos, "m_121990_", "(" + POS + POS + ")Ljava/util/stream/Stream;"), "3bc175a38a613aea0833adc1")
                && original(method(pos, "m_121940_", "(" + POS + POS + ")Ljava/lang/Iterable;"), "f0fd2ff2c44cd9bfed6a6408")
                && original(method(pos, "m_121976_", "(IIIIII)Ljava/lang/Iterable;"), "598594cf1da27a25f887a874")
                && original(method(pos, "m_122001_", "(IIIIII)Ljava/util/Iterator;"), "7d3abad64b6a7728d5ded2fd")
                && original(method(it, "computeNext", "()" + POS), "6086f92a6907627e07b570bf")
                && original(method(p.findClass("net.minecraft.core.BlockPos$MutableBlockPos"), "m_7949_", "()" + POS),
                        "39e0c2c1d350edc10a5d6363");
    }

    static boolean shrimp(ClassNode node, boolean apply) {
        var reset = method(node, "resetTarget", "()V");
        if (!original(reset, "dae0439bbb5ea4d7920818e1")
                || !original(method(node, "m_8036_", "()Z"), "23aae71d62da8ad4fd6c0814")) return false;
        if (!apply) return true;
        // Leave the stream's immutable() mapping, every candidate, the sort and visibility loop intact.
        var code = of(reset).code();
        reset.instructions.set(code[26], new MethodInsnNode(INVOKEINTERFACE, "java/util/stream/Stream",
                "iterator", "()Ljava/util/Iterator;", true));
        for (int i = 27; i <= 29; i++) reset.instructions.remove(code[i]);
        return true;
    }

    static boolean dropsCompatible(BytecodeProbe p) {
        return p.findClass(GIFT + "NearestCandidateTargetItemsMixin") == null
                && query(p.findClass("net.minecraft.world.level.Level"), false)
                && distance(p.findClass("net.minecraft.world.entity.Entity"), false)
                && original(method(p.findClass("net.minecraft.world.level.EntityGetter"), "m_6443_", "(Ljava/lang/Class;" + BOX),
                        "e59dc96f972a0e16c1483871")
                && sorter(p.findClass(CREATURE + "$Sorter"), false) && sorter(p.findClass(ENDER + "$Sorter"), false)
                && drops(p.findClass(CREATURE), false) && drops(p.findClass(ENDER), false);
    }

    static boolean query(ClassNode node, boolean apply) {
        return original(method(node, "m_142425_", "(Lnet/minecraft/world/level/entity/EntityTypeTest;" + BOX),
                "447ab22bf22d87475ec41f53") && mark(node, "$LocalQuery", apply);
    }

    static boolean distance(ClassNode node, boolean apply) {
        return original(method(node, "m_20280_", "(" + MOB + ")D"), "eb6e36f04f8dea143be27a2c")
                && original(method(node, "m_20238_", "(Lnet/minecraft/world/phys/Vec3;)D"), "aa1517aa67240e99ef9cc5b5")
                && original(method(node, "m_20182_", "()Lnet/minecraft/world/phys/Vec3;"), "412afa775a31caa9b3ea261a")
                && coordinates(node) && mark(node, "$Distance", apply);
    }

    static boolean coordinates(ClassNode node) {
        return original(method(node, "m_20185_", "()D"), "9003a0118578894c5a63f29b")
                && original(method(node, "m_20186_", "()D"), "5119117488eecb8f9a3b9dc9")
                && original(method(node, "m_20189_", "()D"), "c29b589edc88c81bc0b36099");
    }

    private static boolean mark(ClassNode node, String suffix, boolean apply) {
        if (node.interfaces.contains(HOOK + suffix)) return false;
        if (apply) node.interfaces.add(HOOK + suffix);
        return true;
    }

    static boolean sorter(ClassNode node, boolean apply) {
        return node != null && (node.access & ACC_FINAL) != 0
                && original(method(node, "compare", "(" + MOB + MOB + ")I"), "3b12aab932a35672763c24a4", "3a5f0625987ced29659d79e0")
                && original(method(node, "compare", "(Ljava/lang/Object;Ljava/lang/Object;)I"),
                        "aa0a988105511ac298bc066b", "f7ccb2626f18cc95d9ef4ff5")
                && original(method(node, "theEntity", "()" + MOB), "c143e718e60bfd91b39e79df", "cdc66d92c4c4977d2b78fb61")
                && mark(node, "$DropSorter", apply);
    }

    static boolean drops(ClassNode node, boolean apply) {
        var use = method(node, "m_8036_", "()Z");
        if (!original(use, "b4640738a3a6fd6c704aee84", "c72f50c042841a2a657147e3")) return false;
        if (!apply) return true;
        var code = of(use).code();
        int level = use.maxLocals++;
        var save = new MethodNode();
        save.visitInsn(DUP);
        save.visitVarInsn(ASTORE, level);
        use.instructions.insert(code[58], save.instructions);
        var pick = new MethodNode();
        pick.visitVarInsn(ALOAD, level);
        pick.visitMethodInsn(INVOKESTATIC, HOOK, "firstDrop",
                "(Ljava/util/List;Ljava/util/Comparator;Lnet/minecraft/world/level/Level;)V", false);
        use.instructions.insertBefore(code[76], pick.instructions);
        use.instructions.remove(code[76]);
        use.maxStack++;
        return true;
    }

    static boolean aggroCompatible(BytecodeProbe p) {
        String type = MAP.replace('/', '.');
        return aggro(p.findClass(AGGRO), false)
                && original(method(p.findClass(type + "$MapEntrySet"), "spliterator", "()L" + OBJECTS + "ObjectSpliterator;"),
                        "37915519aab9d29a7b2f68f6")
                && original(method(p.findClass(type + "$EntrySpliterator"), "acceptOnIndex", "(Ljava/util/function/Consumer;I)V"),
                        "b21e82977107c47bedf99f13");
    }

    static boolean aggro(ClassNode node, boolean apply) {
        var m = method(node, "getStrongestAttacker", "()Lnet/minecraft/world/entity/LivingEntity;");
        if (!original(m, "0f455e980a2e7fdeaea7d127")
                || !original(method(node, "lambda$getStrongestAttacker$0", "(" + ENTRY + ")Z"), "8b7ea55ff48b935ce1f0a21c")) return false;
        if (!apply) return true;
        var code = of(m).code();
        var select = new MethodNode();
        Label fallback = new Label(), done = new Label();
        select.visitInsn(DUP);
        select.visitJumpInsn(IFNULL, fallback);
        select.visitInsn(DUP);
        select.visitMethodInsn(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false);
        select.visitLdcInsn(Type.getObjectType(MAP));
        select.visitJumpInsn(IF_ACMPNE, fallback);
        select.visitTypeInsn(CHECKCAST, MAP);
        select.instructions.add(code[4].clone(null));
        select.instructions.add(code[5].clone(null));
        select.visitMethodInsn(INVOKESTATIC, HOOK, "strongest", "(L" + MAP + ";Ljava/util/function/Predicate;)" + ENTRY, false);
        select.visitJumpInsn(GOTO, done);
        select.visitLabel(fallback);
        for (int i = 2; i <= 11; i++) {
            select.instructions.add(code[i].clone(null));
            m.instructions.remove(code[i]);
        }
        select.visitLabel(done);
        m.instructions.insert(code[1], select.instructions);
        m.maxStack = Math.max(3, m.maxStack);
        return true;
    }
}
