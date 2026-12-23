package io.github.stannummc.stannum.compat;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Shared immutable composite {@link VoxelShape} constant and {@link BytecodeProbe} verifier
 * for all six pot blocks in {@code pots_and_mimics} ({@code Realm RPG: Pots & Mimics 1.0.2}).
 *
 * <p>Upstream MCreator-generated pot blocks rebuild {@code Shapes.or(box(2,0,2,14,10,14),
 * box(4,10,4,12,12,12), box(3,12,3,13,16,13))} via {@code Arrays.stream(...).reduce(...)}
 * and {@code BitSetDiscreteVoxelShape} on every {@code getShape} ({@code m_5940_}) call,
 * with zero dependence on {@code this}, {@code BlockState}, {@code BlockGetter},
 * {@code BlockPos}, or {@code CollisionContext}.
 */
public final class PotsAndMimicsShapeCache {
    public static final String PROPERTY = "stannum.potsAndMimicsShapeCache";

    public static final String TREASURE_POT = "net.mcreator.potsandmimics.block.TreasurePotBlock";
    public static final String NETHER_TREASURE_POT = "net.mcreator.potsandmimics.block.NetherTreasurePotBlock";
    public static final String END_TREASURE_POT = "net.mcreator.potsandmimics.block.EndTreasurePotBlock";
    public static final String DECORATIVE_POT = "net.mcreator.potsandmimics.block.DecorativePotBlock";
    public static final String DECORATIVE_NETHER_POT = "net.mcreator.potsandmimics.block.DecorativeNetherPotBlock";
    public static final String DECORATIVE_END_POT = "net.mcreator.potsandmimics.block.DecorativeEndPotBlock";

    public static final List<String> ALL_POT_BLOCKS = List.of(
            TREASURE_POT,
            NETHER_TREASURE_POT,
            END_TREASURE_POT,
            DECORATIVE_POT,
            DECORATIVE_NETHER_POT,
            DECORATIVE_END_POT
    );

    public static final String GET_SHAPE_METHOD = "m_5940_";
    public static final String GET_SHAPE_DESC =
            "(Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/BlockGetter;"
                    + "Lnet/minecraft/core/BlockPos;"
                    + "Lnet/minecraft/world/phys/shapes/CollisionContext;)"
                    + "Lnet/minecraft/world/phys/shapes/VoxelShape;";

    private static final String BLOCK_OWNER = "net/minecraft/world/level/block/Block";
    private static final String SHAPES_OWNER = "net/minecraft/world/phys/shapes/Shapes";
    private static final String SHAPE_OWNER = "net/minecraft/world/phys/shapes/VoxelShape";
    private static final String SHAPE_DESC = "L" + SHAPE_OWNER + ";";
    private static final String BOX_DESC = "(DDDDDD)" + SHAPE_DESC;
    private static final String UNION_DESC = "(" + SHAPE_DESC + "[" + SHAPE_DESC + ")" + SHAPE_DESC;
    private static final double[][] BOXES = {
            {2, 0, 2, 14, 10, 14},
            {4, 10, 4, 12, 12, 12},
            {3, 12, 3, 13, 16, 13}
    };

    private static final boolean ENABLED = Boolean.parseBoolean(
            System.getProperty(PROPERTY, "true"));

    private PotsAndMimicsShapeCache() {}

    private static final class Holder {
        static final VoxelShape POT_SHAPE = buildPotShape();
    }

    public static VoxelShape getPotShape() {
        return ENABLED ? Holder.POT_SHAPE : buildPotShape();
    }

    public static VoxelShape buildPotShape() {
        return Shapes.m_83124_(box(BOXES[0]), box(BOXES[1]), box(BOXES[2]));
    }

    private static VoxelShape box(double[] coordinates) {
        return Shapes.m_83048_(coordinates[0] / 16.0D, coordinates[1] / 16.0D, coordinates[2] / 16.0D,
                coordinates[3] / 16.0D, coordinates[4] / 16.0D, coordinates[5] / 16.0D);
    }

    /**
     * Verifies that all six pot block classes exist and implement {@code m_5940_} as the
     * exact parameter-independent 3-box composite pot shape.
     */
    public static boolean isCompatible(BytecodeProbe probe) {
        if (probe == null) {
            return false;
        }
        for (String blockClass : ALL_POT_BLOCKS) {
            if (!hasStandardPotShape(probe.findClass(blockClass))) {
                return false;
            }
        }
        return probe.hasMethod(BLOCK_OWNER, "m_49796_", BOX_DESC)
                && probe.hasMethod(SHAPES_OWNER, "m_83048_", BOX_DESC)
                && probe.hasMethod(SHAPES_OWNER, "m_83124_", UNION_DESC);
    }

    public static boolean hasStandardPotShape(ClassNode classNode) {
        return findStandardShape(classNode) != null;
    }

    private static MethodNode findStandardShape(ClassNode owner) {
        if (owner == null || !BLOCK_OWNER.equals(owner.superName)) {
            return null;
        }
        MethodNode shape = null;
        boolean inheritsBox = true;
        for (MethodNode method : owner.methods) {
            if (GET_SHAPE_METHOD.equals(method.name) && GET_SHAPE_DESC.equals(method.desc)) {
                shape = method;
            } else if ("m_49796_".equals(method.name) && BOX_DESC.equals(method.desc)) {
                inheritsBox = false;
            }
        }
        if (shape == null || (shape.access & (Opcodes.ACC_STATIC | Opcodes.ACC_SYNCHRONIZED)) != 0
                || !shape.tryCatchBlocks.isEmpty()) {
            return null;
        }

        var vanillaBox = BytecodeInstructions.member(Opcodes.INVOKESTATIC, BLOCK_OWNER, "m_49796_", BOX_DESC);
        var ownBox = BytecodeInstructions.member(Opcodes.INVOKESTATIC, owner.name, "m_49796_", BOX_DESC);
        Predicate<AbstractInsnNode> boxCall = inheritsBox ? vanillaBox.or(ownBox) : vanillaBox;
        List<Predicate<AbstractInsnNode>> sequence = new ArrayList<>();
        appendBox(sequence, BOXES[0], boxCall);
        sequence.add(node -> BytecodeInstructions.isInt(node, 2));
        sequence.add(node -> node instanceof TypeInsnNode type && node.getOpcode() == Opcodes.ANEWARRAY
                && SHAPE_OWNER.equals(type.desc));
        for (int slot = 0; slot < 2; slot++) {
            int index = slot;
            sequence.add(BytecodeInstructions.opcode(Opcodes.DUP));
            sequence.add(node -> BytecodeInstructions.isInt(node, index));
            appendBox(sequence, BOXES[slot + 1], boxCall);
            sequence.add(BytecodeInstructions.opcode(Opcodes.AASTORE));
        }
        sequence.add(BytecodeInstructions.member(Opcodes.INVOKESTATIC, SHAPES_OWNER, "m_83124_", UNION_DESC));
        sequence.add(BytecodeInstructions.opcode(Opcodes.ARETURN));
        BytecodeInstructions instructions = BytecodeInstructions.of(shape);
        return instructions.code().length == sequence.size() && instructions.matches(0, sequence) ? shape : null;
    }

    private static void appendBox(List<Predicate<AbstractInsnNode>> sequence, double[] coordinates,
                                  Predicate<AbstractInsnNode> boxCall) {
        for (double coordinate : coordinates) {
            sequence.add(node -> matchesCoordinate(node, coordinate));
        }
        sequence.add(boxCall);
    }

    private static boolean matchesCoordinate(AbstractInsnNode node, double coordinate) {
        return switch (node.getOpcode()) {
            case Opcodes.DCONST_0 -> coordinate == 0.0D;
            case Opcodes.DCONST_1 -> coordinate == 1.0D;
            default -> node instanceof LdcInsnNode ldc && ldc.cst instanceof Double value
                    && Double.doubleToRawLongBits(value) == Double.doubleToRawLongBits(coordinate);
        };
    }

    public static boolean patchPostApply(ClassNode targetClass) {
        MethodNode method = ENABLED ? findStandardShape(targetClass) : null;
        if (method == null) {
            return false;
        }
        method.instructions.clear();
        if (method.localVariables != null) {
            method.localVariables.clear();
        }
        method.visibleLocalVariableAnnotations = null;
        method.invisibleLocalVariableAnnotations = null;
        method.instructions.add(new MethodInsnNode(
                Opcodes.INVOKESTATIC,
                "io/github/stannummc/stannum/compat/PotsAndMimicsShapeCache",
                "getPotShape", "()" + SHAPE_DESC, false));
        method.instructions.add(new InsnNode(Opcodes.ARETURN));
        method.maxStack = 1;
        return true;
    }
}
