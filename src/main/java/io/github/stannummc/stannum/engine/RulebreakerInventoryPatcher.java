package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.HashSet;
import java.util.List;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.*;
import static org.objectweb.asm.Opcodes.*;

final class RulebreakerInventoryPatcher {
    static final String TARGET = "com.yongye.tacztest.event.ImmortalHandler";
    static final String MIXIN = "io.github.stannummc.stannum.mixin.tacztest.RulebreakerImmortalInventoryMixin";

    private static final String PLAYER = "net/minecraft/world/entity/player/Player";
    private static final String INVENTORY = "net/minecraft/world/entity/player/Inventory";
    private static final String ITEM_STACK = "net/minecraft/world/item/ItemStack";
    private static final String NON_NULL_LIST = "net/minecraft/core/NonNullList";
    private static final String ITERABLE = "java/lang/Iterable";
    private static final String ITERATOR = "java/util/Iterator";
    private static final String ITERATOR_GETTER = "()L" + ITERATOR + ";";
    private static final String HELPER = "stannum$containsImmortalItem";
    private static final String HELPER_DESC = "(L" + ITERABLE + ";)Z";
    private static final String ITEM_CHECK = "(L" + ITEM_STACK + ";)Z";
    private static final int LOOP_LENGTH = 15;

    private record SlotLoop(AbstractInsnNode first, LabelNode end) {}
    private record SlotScans(MethodNode method, SlotLoop armor, SlotLoop backpack) {}

    private RulebreakerInventoryPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return scans(probe.findClass(TARGET)) != null;
    }

    static boolean patch(ClassNode owner) {
        SlotScans scans = scans(owner);
        if (scans == null) return false;
        MethodNode checkSlots = null;
        for (MethodNode method : owner.methods) {
            if (HELPER_DESC.equals(method.desc) && method.name.endsWith(HELPER) && (method.access & ACC_STATIC) != 0
                    && MIXIN.equals(mergedOwner(method))) {
                if (checkSlots != null) return false;
                checkSlots = method;
            }
        }
        if (checkSlots == null) return false;
        replaceLoop(owner.name, scans.method, scans.armor, checkSlots.name);
        replaceLoop(owner.name, scans.method, scans.backpack, checkSlots.name);
        return true;
    }

    private static SlotScans scans(ClassNode owner) {
        if (owner == null) return null;
        MethodNode scan = null;
        boolean hasItemCheck = false;
        for (MethodNode method : owner.methods) {
            if ((method.access & ACC_STATIC) == 0) continue;
            if ("hasImmortalItem".equals(method.name) && ("(L" + PLAYER + ";)Z").equals(method.desc)) scan = method;
            if ("isImmortalStack".equals(method.name) && ITEM_CHECK.equals(method.desc)) hasItemCheck = true;
        }
        if (scan == null || !hasItemCheck || !scan.tryCatchBlocks.isEmpty()
                || scan.visibleLocalVariableAnnotations != null || scan.invisibleLocalVariableAnnotations != null) return null;

        var body = BytecodeInstructions.of(scan);
        int tail = body.code().length - 2;
        int backpack = tail - LOOP_LENGTH;
        int armor = backpack - 3 - LOOP_LENGTH;
        if (!body.matches(armor - 2, List.of(variable(ALOAD, 0),
                member(INVOKEVIRTUAL, PLAYER, "m_6168_", "()L" + ITERABLE + ";")))
                || !body.matches(backpack - 3, List.of(variable(ALOAD, 0),
                member(INVOKEVIRTUAL, PLAYER, "m_150109_", "()L" + INVENTORY + ";"),
                member(GETFIELD, INVENTORY, "f_35974_", "L" + NON_NULL_LIST + ";")))
                || !body.matches(tail, List.of(opcode(ICONST_0), opcode(IRETURN)))) return null;

        SlotLoop armorLoop = slotLoop(body, armor, owner.name, INVOKEINTERFACE, ITERABLE);
        SlotLoop backpackLoop = slotLoop(body, backpack, owner.name, INVOKEVIRTUAL, NON_NULL_LIST);
        return armorLoop != null && backpackLoop != null ? new SlotScans(scan, armorLoop, backpackLoop) : null;
    }

    private static SlotLoop slotLoop(BytecodeInstructions body, int start, String owner, int kind, String listType) {
        if (!body.matches(start, List.of(member(kind, listType, "iterator", ITERATOR_GETTER), variable(ASTORE, 1)))
                || !body.matches(start + 2, List.of(variable(ALOAD, 1),
                member(INVOKEINTERFACE, ITERATOR, "hasNext", "()Z"), opcode(IFEQ)))
                || !body.matches(start + 5, List.of(variable(ALOAD, 1),
                member(INVOKEINTERFACE, ITERATOR, "next", "()Ljava/lang/Object;"),
                n -> n instanceof TypeInsnNode cast && cast.getOpcode() == CHECKCAST && cast.desc.equals(ITEM_STACK),
                variable(ASTORE, 2), variable(ALOAD, 2),
                member(INVOKESTATIC, owner, "isImmortalStack", ITEM_CHECK), opcode(IFEQ)))
                || !body.matches(start + 12, List.of(opcode(ICONST_1), opcode(IRETURN)))
                || body.code()[start + 14].getOpcode() != GOTO
                || !body.jumpsTo(start + 4, start + LOOP_LENGTH)
                || !body.jumpsTo(start + 11, start + 14) || !body.jumpsTo(start + 14, start + 2)) return null;

        for (int i = 0; i < body.code().length; i++) {
            if (i >= start && i < start + LOOP_LENGTH) continue;
            AbstractInsnNode instruction = body.code()[i];
            if (instruction instanceof JumpInsnNode branch) {
                int destination = body.labels().get(branch.label);
                if (destination >= start && destination < start + LOOP_LENGTH) return null;
            }
            if (instruction instanceof TableSwitchInsnNode || instruction instanceof LookupSwitchInsnNode) return null;
        }
        return new SlotLoop(body.code()[start], ((JumpInsnNode) body.code()[start + 4]).label);
    }

    private static void replaceLoop(String owner, MethodNode method, SlotLoop loop, String helper) {
        var replacement = new InsnList();
        replacement.add(new MethodInsnNode(INVOKESTATIC, owner, helper, HELPER_DESC, false));
        replacement.add(new JumpInsnNode(IFEQ, loop.end));
        replacement.add(new InsnNode(ICONST_1));
        replacement.add(new InsnNode(IRETURN));
        method.instructions.insertBefore(loop.first, replacement);

        var removedLabels = new HashSet<LabelNode>();
        for (AbstractInsnNode node = loop.first; node != loop.end; ) {
            AbstractInsnNode next = node.getNext();
            if (node instanceof LabelNode label) removedLabels.add(label);
            method.instructions.remove(node);
            node = next;
        }
        if (method.localVariables != null) {
            method.localVariables.removeIf(local -> removedLabels.contains(local.start) || removedLabels.contains(local.end));
        }
        // The original exit chops the iterator local. The replacement never creates that local.
        for (AbstractInsnNode node = loop.end.getNext(); node != null && node.getOpcode() < 0; node = node.getNext()) {
            if (node instanceof FrameNode frame && frame.type == F_CHOP) {
                method.instructions.set(frame, new FrameNode(F_FULL, 1, new Object[]{PLAYER}, 0, null));
                break;
            }
        }
    }
}
