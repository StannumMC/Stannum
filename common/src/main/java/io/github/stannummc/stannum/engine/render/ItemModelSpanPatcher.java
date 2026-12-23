package io.github.stannummc.stannum.engine.render;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static org.objectweb.asm.Opcodes.*;

/** Skips the four edge checks for a transparent source pixel in the vanilla item span scan. */
public final class ItemModelSpanPatcher {
    static final String TARGET = "net.minecraft.client.renderer.block.model.ItemModelGenerator";
    private static final String OWNER = TARGET.replace('.', '/');
    private static final String SPRITE = "net/minecraft/client/renderer/texture/SpriteContents";
    private static final String SPRITE_DESC = "L" + SPRITE + ";";
    private static final String FACING = OWNER + "$SpanFacing";
    private static final String FACING_DESC = "L" + FACING + ";";
    private static final String FRAME_SCAN = "m_173439_";
    private static final String FRAME_SCAN_DESC = "(II" + SPRITE_DESC + "Ljava/util/List;I)V";
    private static final String EDGE_CHECK = "m_246249_";
    private static final String EDGE_CHECK_DESC = "(" + FACING_DESC + "Ljava/util/List;" + SPRITE_DESC + "IIIIIZ)V";
    private static final String TRANSPARENT = "m_245924_";
    private static final String TRANSPARENT_DESC = "(" + SPRITE_DESC + "IIIII)Z";
    private static final String[] DIRECTIONS = {"UP", "DOWN", "LEFT", "RIGHT"};

    private ItemModelSpanPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        return probe.hasMethod(TARGET, FRAME_SCAN, FRAME_SCAN_DESC)
                && probe.hasMethod(TARGET, EDGE_CHECK, EDGE_CHECK_DESC)
                && probe.hasMethod(TARGET, TRANSPARENT, TRANSPARENT_DESC);
    }

    public static boolean patch(ClassNode target) {
        MethodNode scan = method(target, FRAME_SCAN, FRAME_SCAN_DESC);
        MethodNode edge = method(target, EDGE_CHECK, EDGE_CHECK_DESC);
        MethodNode transparent = method(target, TRANSPARENT, TRANSPARENT_DESC);
        if (scan == null || edge == null || transparent == null || !checksOpacity(edge, transparent)) return false;

        BytecodeInstructions body = BytecodeInstructions.of(scan);
        var code = body.code();
        if (code.length != 72 || !matchesOpcodes(code, 0, ICONST_0, ISTORE, ILOAD, ILOAD, IF_ICMPGE,
                ICONST_0, ISTORE, ILOAD, ILOAD, IF_ICMPGE, ALOAD, ALOAD, ILOAD, ILOAD, ILOAD, ILOAD, ILOAD,
                INVOKEVIRTUAL, IFNE, ICONST_1, GOTO, ICONST_0, ISTORE)
                || !member(INVOKEVIRTUAL, OWNER, TRANSPARENT, TRANSPARENT_DESC).test(code[17])
                || !var(code[1], 6) || !var(code[6], 7) || !var(code[11], 3) || !var(code[22], 8)
                || !branchesTo(body, 4, 71) || !branchesTo(body, 9, 69)
                || !branchesTo(body, 18, 21) || !branchesTo(body, 20, 22)) return false;

        int start = 23;
        for (String direction : DIRECTIONS) {
            if (!var(code[start], 0) || !member(GETSTATIC, FACING, direction, FACING_DESC).test(code[start + 1])
                    || !var(code[start + 2], 4) || !var(code[start + 3], 3) || !var(code[start + 4], 5)
                    || !var(code[start + 5], 7) || !var(code[start + 6], 6) || !var(code[start + 7], 2)
                    || !var(code[start + 8], 1) || !var(code[start + 9], 8)
                    || !matchesOpcodes(code, start, ALOAD, GETSTATIC, ALOAD, ALOAD, ILOAD, ILOAD, ILOAD, ILOAD,
                            ILOAD, ILOAD, INVOKEVIRTUAL)
                    || !member(INVOKEVIRTUAL, OWNER, EDGE_CHECK, EDGE_CHECK_DESC).test(code[start + 10])) return false;
            start += 11;
        }

        if (!(code[start] instanceof IincInsnNode increment) || increment.var != 7 || increment.incr != 1
                || !(code[start + 1] instanceof JumpInsnNode repeat) || repeat.getOpcode() != GOTO
                || !branchesTo(body, start + 1, 7)) return false;

        LabelNode original = new LabelNode();
        Object[] locals = {OWNER, INTEGER, INTEGER, SPRITE, "java/util/List", INTEGER, INTEGER, INTEGER};
        boolean expanded = false;
        for (AbstractInsnNode node : scan.instructions) {
            if (node instanceof FrameNode frame) {
                expanded = frame.type == F_NEW;
                break;
            }
        }
        InsnList fastPath = new InsnList();
        fastPath.add(new InsnNode(DUP));
        fastPath.add(new JumpInsnNode(IFNE, original));
        // SpriteContents subclasses can override the pixel access used by the existing loop.
        fastPath.add(new VarInsnNode(ALOAD, 3));
        fastPath.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
        fastPath.add(new LdcInsnNode(Type.getObjectType(SPRITE)));
        fastPath.add(new JumpInsnNode(IF_ACMPNE, original));
        fastPath.add(new InsnNode(POP));
        fastPath.add(new IincInsnNode(7, 1));
        fastPath.add(new JumpInsnNode(GOTO, repeat.label));
        fastPath.add(original);
        fastPath.add(new FrameNode(expanded ? F_NEW : F_SAME1, expanded ? locals.length : 0,
                expanded ? locals : null, 1, new Object[]{INTEGER}));
        scan.instructions.insertBefore(code[22], fastPath);
        return true;
    }

    private static boolean checksOpacity(MethodNode edge, MethodNode transparent) {
        BytecodeInstructions body = BytecodeInstructions.of(edge);
        var code = body.code();
        var pixel = BytecodeInstructions.of(transparent).code();
        return pixel.length == 18 && matchesOpcodes(pixel, 0, ILOAD, IFLT, ILOAD, IFLT, ILOAD, ILOAD, IF_ICMPGE,
                ILOAD, ILOAD, IF_ICMPGE, ALOAD, ILOAD, ILOAD, ILOAD, INVOKEVIRTUAL, GOTO, ICONST_1, IRETURN)
                && member(INVOKEVIRTUAL, SPRITE, "m_245970_", "(III)Z").test(pixel[14])
                && code.length == 30 && matchesOpcodes(code, 0, ALOAD, ALOAD, ILOAD, ILOAD, ALOAD, INVOKEVIRTUAL,
                IADD, ILOAD, ALOAD, INVOKEVIRTUAL, IADD, ILOAD, ILOAD, INVOKEVIRTUAL, IFEQ, ILOAD, IFEQ, ICONST_1,
                GOTO, ICONST_0, ISTORE, ILOAD, IFEQ, ALOAD, ALOAD, ALOAD, ILOAD, ILOAD, INVOKEVIRTUAL, RETURN)
                && member(INVOKEVIRTUAL, FACING, "m_111707_", "()I").test(code[5])
                && member(INVOKEVIRTUAL, FACING, "m_111708_", "()I").test(code[9])
                && member(INVOKEVIRTUAL, OWNER, TRANSPARENT, TRANSPARENT_DESC).test(code[13])
                && var(code[15], 9) && var(code[20], 10) && var(code[21], 10)
                && branchesTo(body, 14, 19) && branchesTo(body, 16, 19) && branchesTo(body, 18, 20)
                && branchesTo(body, 22, 29)
                && member(INVOKEVIRTUAL, OWNER, "m_111665_", "(Ljava/util/List;" + FACING_DESC + "II)V").test(code[28]);
    }

    private static MethodNode method(ClassNode owner, String name, String desc) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(desc) && (method.access & (ACC_PRIVATE | ACC_STATIC)) == ACC_PRIVATE
                    && method.tryCatchBlocks.isEmpty() && BytecodeInstructions.mergedOwner(method) == null) return method;
        }
        return null;
    }

    private static boolean matchesOpcodes(AbstractInsnNode[] code, int start, int... opcodes) {
        for (int i = 0; i < opcodes.length; i++) {
            if (code[start + i].getOpcode() != opcodes[i]) return false;
        }
        return true;
    }

    private static boolean var(AbstractInsnNode node, int slot) {
        return node instanceof VarInsnNode variable && variable.var == slot;
    }

    private static boolean branchesTo(BytecodeInstructions body, int source, int destination) {
        return body.code()[source] instanceof JumpInsnNode jump
                && Integer.valueOf(destination).equals(body.labels().get(jump.label));
    }
}
