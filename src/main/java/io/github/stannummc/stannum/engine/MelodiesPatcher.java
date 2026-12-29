package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Label;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.method;
import static io.github.stannummc.stannum.engine.GameplayMixinModules.type;
import static org.objectweb.asm.Opcodes.*;

final class MelodiesPatcher {
    static final String ANIMATOR = "immersive_melodies.client.animation.EntityModelAnimator";
    private static final String HANDS = "io/github/stannummc/stannum/compat/StandardPlayerHands";
    private static final String PLAYER = "net/minecraft/world/entity/player/Player";
    private static final String ENTITY = "net/minecraft/world/entity/Entity";
    private static final String STACK = "net/minecraft/world/item/ItemStack";
    private static final String INSTRUMENT = "immersive_melodies/item/InstrumentItem";
    private static final String HAND_SLOTS = "()Ljava/lang/Iterable;";
    private static final String HAND = "()L" + STACK + ";";
    private static final String ITEM = "()Lnet/minecraft/world/item/Item;";
    private static final String PLAYING = "(L" + STACK + ";)Z";
    private static final String LOOKUP = "(L" + ENTITY + ";)Lnet/minecraft/world/item/Item;";

    private MelodiesPatcher() {}

    static boolean compatible(BytecodeProbe probe) {
        MethodNode lookup = lookup(probe.findClass(ANIMATOR));
        return lookup != null && standard(probe.findClass(PLAYER))
                && probe.hasClass(INSTRUMENT) && (of(lookup).code().length == 21
                || probe.hasMethod(INSTRUMENT, "isPlaying", PLAYING));
    }

    private static boolean standard(ClassNode node) {
        MethodNode slots = method(node, "m_6167_", HAND_SLOTS);
        if (slots == null || !PLAYER.equals(node.name) || node.interfaces.contains(HANDS)
                || (slots.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != 0 || !slots.tryCatchBlocks.isEmpty()) return false;
        var body = of(slots);
        return body.code().length == 14 && body.matches(0, List.of(
                opcode(ICONST_2), type(ANEWARRAY, STACK), opcode(DUP), opcode(ICONST_0), variable(ALOAD, 0),
                member(INVOKEVIRTUAL, PLAYER, "m_21205_", HAND), opcode(AASTORE), opcode(DUP), opcode(ICONST_1),
                variable(ALOAD, 0), member(INVOKEVIRTUAL, PLAYER, "m_21206_", HAND), opcode(AASTORE),
                member(INVOKESTATIC, "com/google/common/collect/Lists", "newArrayList",
                        "([Ljava/lang/Object;)Ljava/util/ArrayList;"), opcode(ARETURN)));
    }

    static boolean markPlayer(ClassNode node) {
        return standard(node) && node.interfaces.add(HANDS);
    }

    private static MethodNode lookup(ClassNode node) {
        var m = method(node, "getInstrument", LOOKUP);
        if (m == null || !ANIMATOR.equals(node.name.replace('/', '.')) || (m.access & ACC_STATIC) == 0
                || !m.tryCatchBlocks.isEmpty()) return null;
        var b = of(m);
        int tail = b.code().length - 2;
        if (tail != 19 && tail != 47) return null;
        return loop(b, tail - 19, false) && (tail == 19 || loop(b, 0, true))
                && b.matches(tail, List.of(opcode(ACONST_NULL), opcode(ARETURN))) ? m : null;
    }

    private static boolean loop(BytecodeInstructions b, int at, boolean playing) {
        int exit = at + (playing ? 28 : 19);
        if (!b.matches(at, List.of(variable(ALOAD, 0), member(INVOKEVIRTUAL, ENTITY, "m_6167_", HAND_SLOTS),
                member(INVOKEINTERFACE, "java/lang/Iterable", "iterator", "()Ljava/util/Iterator;"), variable(ASTORE, 1)))
                || !b.matches(at + 4, List.of(variable(ALOAD, 1),
                member(INVOKEINTERFACE, "java/util/Iterator", "hasNext", "()Z"), opcode(IFEQ)))
                || !b.jumpsTo(at + 6, exit)
                || !b.matches(at + 7, List.of(variable(ALOAD, 1),
                member(INVOKEINTERFACE, "java/util/Iterator", "next", "()Ljava/lang/Object;"),
                type(CHECKCAST, STACK), variable(ASTORE, 2), variable(ALOAD, 2),
                member(INVOKEVIRTUAL, STACK, "m_41720_", ITEM)))) return false;
        if (playing) {
            if (!b.matches(at + 13, List.of(variable(ASTORE, 4), variable(ALOAD, 4),
                    type(INSTANCEOF, INSTRUMENT), opcode(IFEQ))) || !b.jumpsTo(at + 16, exit - 1)
                    || !b.matches(at + 17, List.of(variable(ALOAD, 4), type(CHECKCAST, INSTRUMENT),
                    variable(ASTORE, 3), variable(ALOAD, 3), variable(ALOAD, 2),
                    member(INVOKEVIRTUAL, INSTRUMENT, "isPlaying", PLAYING), opcode(IFEQ)))) return false;
        } else if (!b.matches(at + 13, List.of(type(INSTANCEOF, INSTRUMENT), opcode(IFEQ)))) return false;
        return b.jumpsTo(exit - 5, exit - 1)
                && b.matches(exit - 4, List.of(variable(ALOAD, 2), member(INVOKEVIRTUAL, STACK, "m_41720_", ITEM),
                opcode(ARETURN))) && b.code()[exit - 1].getOpcode() == GOTO && b.jumpsTo(exit - 1, at + 4);
    }

    static boolean patch(ClassNode node) {
        var original = lookup(node);
        if (original == null) return false;
        var fast = new MethodNode();
        var fallback = new Label();
        fast.visitVarInsn(ALOAD, 0);
        fast.visitMethodInsn(INVOKESTATIC, HANDS, "eligible", "(L" + ENTITY + ";)Z", true);
        fast.visitJumpInsn(IFEQ, fallback);
        fast.visitVarInsn(ALOAD, 0);
        fast.visitTypeInsn(CHECKCAST, PLAYER);
        fast.visitVarInsn(ASTORE, 1);
        if (of(original).code().length > 21) snapshot(fast, true);
        snapshot(fast, false);
        fast.visitInsn(ACONST_NULL);
        fast.visitInsn(ARETURN);
        fast.visitLabel(fallback);
        fast.visitFrame(F_FULL, 1, new Object[]{ENTITY}, 0, null);
        original.instructions.insert(fast.instructions);
        original.maxLocals = Math.max(original.maxLocals, 5);
        original.maxStack = Math.max(original.maxStack, 2);
        return true;
    }

    // Both getters precede the first test. The second loop in 0.8.6 gets a completely new pair.
    private static void snapshot(MethodNode m, boolean playing) {
        for (int hand = 2; hand <= 3; hand++) {
            m.visitVarInsn(ALOAD, 1);
            m.visitMethodInsn(INVOKEVIRTUAL, PLAYER, hand == 2 ? "m_21205_" : "m_21206_", HAND, false);
            m.visitVarInsn(ASTORE, hand);
        }
        for (int hand = 2; hand <= 3; hand++) {
            Label next = new Label();
            m.visitVarInsn(ALOAD, hand);
            m.visitMethodInsn(INVOKEVIRTUAL, STACK, "m_41720_", ITEM, false);
            if (playing) {
                m.visitInsn(DUP);
                m.visitVarInsn(ASTORE, 4);
            }
            m.visitTypeInsn(INSTANCEOF, INSTRUMENT);
            m.visitJumpInsn(IFEQ, next);
            if (playing) {
                m.visitVarInsn(ALOAD, 4);
                m.visitTypeInsn(CHECKCAST, INSTRUMENT);
                m.visitVarInsn(ALOAD, hand);
                m.visitMethodInsn(INVOKEVIRTUAL, INSTRUMENT, "isPlaying", PLAYING, false);
                m.visitJumpInsn(IFEQ, next);
            }
            m.visitVarInsn(ALOAD, hand);
            m.visitMethodInsn(INVOKEVIRTUAL, STACK, "m_41720_", ITEM, false);
            m.visitInsn(ARETURN);
            m.visitLabel(next);
            m.visitFrame(F_FULL, 4, new Object[]{ENTITY, PLAYER, STACK, STACK}, 0, null);
        }
    }
}
