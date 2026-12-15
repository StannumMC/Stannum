package io.github.stannummc.stannum.engine;

import io.github.stannummc.stannum.worldgen.RandomBlockTick;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.List;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.variable;
import static org.objectweb.asm.Opcodes.*;

final class RandomBlockTickPatcher {
    static final String PROPERTY = "stannum.lazyRandomTickPosition";
    private static final String LEVEL = "net/minecraft/world/level/Level";
    private static final String SERVER = "net/minecraft/server/level/ServerLevel";
    private static final String SECTION = "net/minecraft/world/level/chunk/LevelChunkSection";
    private static final String STATE = "net/minecraft/world/level/block/state/BlockState";
    private static final String FLUID = "net/minecraft/world/level/material/FluidState";
    private static final String PROFILER = "net/minecraft/util/profiling/ProfilerFiller";
    private static final String POS = "net/minecraft/core/BlockPos";
    private static final String POS_DESC = "L" + POS + ";";
    private static final String CHUNK_DESC = "Lnet/minecraft/world/level/chunk/LevelChunk;";
    private static final String RANDOM = "Lnet/minecraft/util/RandomSource;";
    private static final String POSITION_METHOD = "m_46496_";
    private static final String POSITION_DESC = "(IIII)" + POS_DESC;
    private static final String TICK_DESC = "(Lnet/minecraft/world/level/chunk/LevelChunk;I)V";
    private static final String CROP_HANDLER = "com/teamtea/eclipticseasons/common/core/crop/CropGrowthHandler";
    private static final String CROP_MIXIN = "com.teamtea.eclipticseasons.mixin.common.MixinServerLevel";
    private static final String CROP_TICK = "(L" + LEVEL + ";" + CHUNK_DESC + POS_DESC + "L" + STATE + ";)V";
    private static final String CROP_CALLBACK = "Lio/github/stannummc/stannum/worldgen/RandomBlockTick$CropTick;";
    private static final String CALLBACK_INFO = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    private static final String CROP_INJECT = "(" + CHUNK_DESC + "IL" + CALLBACK_INFO + ";L" + STATE + ";" + POS_DESC + ")V";

    private static final List<Predicate<AbstractInsnNode>> POSITION = List.of(
            variable(ALOAD, 0), variable(ALOAD, 0), member(GETFIELD, LEVEL, "f_46435_", "I"),
            number(3), opcode(IMUL), number(RandomBlockTick.RANDOM_INCREMENT), opcode(IADD),
            member(PUTFIELD, LEVEL, "f_46435_", "I"), variable(ALOAD, 0),
            member(GETFIELD, LEVEL, "f_46435_", "I"), number(2), opcode(ISHR), variable(ISTORE, 5),
            node -> node instanceof TypeInsnNode allocation && node.getOpcode() == NEW && POS.equals(allocation.desc),
            opcode(DUP), variable(ILOAD, 1), variable(ILOAD, 5), number(15), opcode(IAND), opcode(IADD),
            variable(ILOAD, 2), variable(ILOAD, 5), number(16), opcode(ISHR), variable(ILOAD, 4), opcode(IAND), opcode(IADD),
            variable(ILOAD, 3), variable(ILOAD, 5), number(8), opcode(ISHR), number(15), opcode(IAND), opcode(IADD),
            member(INVOKESPECIAL, POS, "<init>", "(III)V"), opcode(ARETURN));

    private static final List<Predicate<AbstractInsnNode>> READ = List.of(
            variable(ALOAD, 0), variable(ILOAD, 5), variable(ILOAD, 12), variable(ILOAD, 6), number(15),
            member(INVOKEVIRTUAL, SERVER, POSITION_METHOD, POSITION_DESC), variable(ASTORE, 14),
            variable(ALOAD, 7), node -> node instanceof LdcInsnNode ldc && "randomTick".equals(ldc.cst),
            member(INVOKEINTERFACE, PROFILER, "m_6180_", "(Ljava/lang/String;)V"),
            variable(ALOAD, 10),
            variable(ALOAD, 14), member(INVOKEVIRTUAL, POS, "m_123341_", "()I"), variable(ILOAD, 5), opcode(ISUB),
            variable(ALOAD, 14), member(INVOKEVIRTUAL, POS, "m_123342_", "()I"), variable(ILOAD, 12), opcode(ISUB),
            variable(ALOAD, 14), member(INVOKEVIRTUAL, POS, "m_123343_", "()I"), variable(ILOAD, 6), opcode(ISUB),
            member(INVOKEVIRTUAL, SECTION, "m_62982_", "(III)L" + STATE + ";"), variable(ASTORE, 15),
            variable(ALOAD, 15), member(INVOKEVIRTUAL, STATE, "m_60823_", "()Z"), opcode(IFEQ));
    private static final List<Predicate<AbstractInsnNode>> BLOCK_TICK = List.of(
            variable(ALOAD, 15), variable(ALOAD, 0), variable(ALOAD, 14), variable(ALOAD, 0),
            member(GETFIELD, SERVER, "f_46441_", RANDOM),
            member(INVOKEVIRTUAL, STATE, "m_222972_", "(L" + SERVER + ";" + POS_DESC + RANDOM + ")V"));
    private static final List<Predicate<AbstractInsnNode>> FLUID_LOAD = List.of(
            variable(ALOAD, 15), member(INVOKEVIRTUAL, STATE, "m_60819_", "()L" + FLUID + ";"),
            variable(ASTORE, 16), variable(ALOAD, 16));
    private static final List<Predicate<AbstractInsnNode>> FLUID_TEST = List.of(
            member(INVOKEVIRTUAL, FLUID, "m_76187_", "()Z"), opcode(IFEQ));
    private static final List<Predicate<AbstractInsnNode>> FLUID_TICK = List.of(
            variable(ALOAD, 16), variable(ALOAD, 0), variable(ALOAD, 14), variable(ALOAD, 0),
            member(GETFIELD, SERVER, "f_46441_", RANDOM),
            member(INVOKEVIRTUAL, FLUID, "m_230562_", "(L" + LEVEL + ";" + POS_DESC + RANDOM + ")V"));
    private static final List<Predicate<AbstractInsnNode>> POP = List.of(
            variable(ALOAD, 7), member(INVOKEINTERFACE, PROFILER, "m_7238_", "()V"));
    private static final List<Predicate<AbstractInsnNode>> CROP_CALL = List.of(
            variable(ALOAD, 0), variable(ALOAD, 1), variable(ILOAD, 2),
            allocation(CALLBACK_INFO), opcode(DUP),
            n -> n instanceof LdcInsnNode ldc && "m_8714_".equals(ldc.cst),
            number(0), member(INVOKESPECIAL, CALLBACK_INFO, "<init>", "(Ljava/lang/String;Z)V"),
            variable(ALOAD, 15), variable(ALOAD, 14),
            n -> n instanceof MethodInsnNode call && call.getOpcode() == INVOKESPECIAL
                    && SERVER.equals(call.owner) && CROP_INJECT.equals(call.desc));
    private static final List<Predicate<AbstractInsnNode>> CROP_BRIDGE = List.of(
            variable(ALOAD, 0), variable(ALOAD, 1), variable(ALOAD, 5), variable(ALOAD, 4),
            member(INVOKESTATIC, CROP_HANDLER, "handleRandomTick", CROP_TICK), opcode(RETURN));

    private record Loop(int first, int end, boolean crop) {}

    private RandomBlockTickPatcher() {}

    static boolean matches(BytecodeProbe probe) {
        return probe.resolveMethod(LEVEL.replace('/', '.'), POSITION_METHOD, POSITION_DESC, method -> {
            var body = BytecodeInstructions.of(method);
            return POSITION_METHOD.equals(method.name) && body.code().length == POSITION.size() && body.matches(0, POSITION);
        }) != null && probe.resolveMethod(SERVER.replace('/', '.'), "m_8714_", TICK_DESC, method ->
                "m_8714_".equals(method.name) && match(BytecodeInstructions.of(method), null) != null) != null;
    }

    static boolean hasCropGuard(BytecodeProbe probe) {
        return probe.resolveMethod(CROP_HANDLER.replace('/', '.'), "handleRandomTick", CROP_TICK,
                RandomBlockTickPatcher::hasCropGuard) != null;
    }

    static boolean installCropGuard(ClassNode target) {
        if (!CROP_HANDLER.equals(target.name) || target.methods.stream().noneMatch(RandomBlockTickPatcher::hasCropGuard)) {
            return false;
        }
        RandomBlockTick.verifyCropGuard();
        return true;
    }

    private static boolean hasCropGuard(MethodNode method) {
        if (!"handleRandomTick".equals(method.name) || !CROP_TICK.equals(method.desc)) return false;
        var body = BytecodeInstructions.of(method);
        int end = body.code().length - 1;
        return end > 3 && body.matches(0, List.of(
                variable(ALOAD, 3), member(GETSTATIC, "net/minecraft/world/level/block/Blocks", "f_50628_",
                        "Lnet/minecraft/world/level/block/Block;"),
                member(INVOKEVIRTUAL, STATE, "m_60713_", "(Lnet/minecraft/world/level/block/Block;)Z"),
                opcode(IFEQ))) && body.jumpsTo(3, end) && body.code()[end].getOpcode() == RETURN;
    }

    static boolean patch(ClassNode target) {
        // Other patches may replace the inherited position generator with a ServerLevel override.
        if (!SERVER.equals(target.name) || target.methods.stream().anyMatch(method ->
                POSITION_METHOD.equals(method.name) && POSITION_DESC.equals(method.desc))) return false;
        for (MethodNode method : target.methods) {
            if (!"m_8714_".equals(method.name) || !TICK_DESC.equals(method.desc)) continue;
            var body = BytecodeInstructions.of(method);
            Loop loop = match(body, target);
            if (loop == null) return false;
            var code = body.code();
            method.instructions.insertBefore(code[loop.first()], invocation(loop.crop()));
            for (AbstractInsnNode node = code[loop.first()]; node != code[loop.end()]; ) {
                AbstractInsnNode next = node.getNext();
                if (node.getOpcode() >= 0 || node instanceof FrameNode) method.instructions.remove(node);
                node = next;
            }
            return true;
        }
        return false;
    }

    private static Loop match(BytecodeInstructions body, ClassNode target) {
        Loop found = null;
        for (int first = 0; first < body.code().length; first++) {
            if (!body.matches(first, READ)) continue;
            int block = first + READ.size();
            int fluidLoad = block + BLOCK_TICK.size();
            int fluidTest = fluidLoad + FLUID_LOAD.size();
            if (!body.matches(block, BLOCK_TICK) || !body.matches(fluidLoad, FLUID_LOAD)) continue;
            boolean crop = target != null && cropCall(body, fluidTest, target);
            if (crop) fluidTest += CROP_CALL.size();
            int fluidTick = fluidTest + FLUID_TEST.size();
            int pop = fluidTick + FLUID_TICK.size();
            int end = pop + POP.size();
            if (end >= body.code().length || !body.matches(fluidTest, FLUID_TEST)
                    || !body.matches(fluidTick, FLUID_TICK) || !body.matches(pop, POP)
                    || !body.jumpsTo(block - 1, fluidLoad) || !body.jumpsTo(fluidTick - 1, pop)) continue;
            // No other branch may enter the part we replace.
            for (int i = 0; i < body.code().length; i++) {
                if (i >= first && i < end) continue;
                if (body.code()[i] instanceof JumpInsnNode jump) {
                    Integer destination = body.labels().get(jump.label);
                    if (destination != null && destination > first && destination < end) return null;
                }
            }
            if (found != null) return null;
            found = new Loop(first, end, crop);
        }
        return found;
    }

    private static boolean cropCall(BytecodeInstructions body, int start, ClassNode target) {
        if (!body.matches(start, CROP_CALL)) return false;
        var call = (MethodInsnNode) body.code()[start + CROP_CALL.size() - 1];
        for (MethodNode method : target.methods) {
            if (!call.name.equals(method.name) || !call.desc.equals(method.desc)
                    || !CROP_MIXIN.equals(BytecodeInstructions.mergedOwner(method))) continue;
            var code = BytecodeInstructions.of(method);
            return code.code().length == CROP_BRIDGE.size() && code.matches(0, CROP_BRIDGE);
        }
        return false;
    }

    private static InsnList invocation(boolean crop) {
        var instructions = new InsnList();
        instructions.add(new VarInsnNode(ALOAD, 0));
        instructions.add(new InsnNode(DUP));
        instructions.add(new FieldInsnNode(GETFIELD, LEVEL, "f_46435_", "I"));
        instructions.add(new InsnNode(ICONST_3));
        instructions.add(new InsnNode(IMUL));
        instructions.add(new LdcInsnNode(RandomBlockTick.RANDOM_INCREMENT));
        instructions.add(new InsnNode(IADD));
        instructions.add(new FieldInsnNode(PUTFIELD, LEVEL, "f_46435_", "I"));
        instructions.add(new VarInsnNode(ALOAD, 0));
        instructions.add(new VarInsnNode(ALOAD, 10));
        instructions.add(new VarInsnNode(ILOAD, 5));
        instructions.add(new VarInsnNode(ILOAD, 12));
        instructions.add(new VarInsnNode(ILOAD, 6));
        instructions.add(new VarInsnNode(ALOAD, 7));
        instructions.add(new VarInsnNode(ALOAD, 0));
        instructions.add(new FieldInsnNode(GETFIELD, LEVEL, "f_46435_", "I"));
        instructions.add(new InsnNode(ICONST_2));
        instructions.add(new InsnNode(ISHR));
        instructions.add(new VarInsnNode(ALOAD, 1));
        if (crop) {
            Type callback = Type.getMethodType(CROP_TICK);
            instructions.add(new InvokeDynamicInsnNode("run", "()" + CROP_CALLBACK,
                    BytecodeInstructions.LAMBDA_METAFACTORY, callback,
                    new Handle(H_INVOKESTATIC, CROP_HANDLER, "handleRandomTick", CROP_TICK, false), callback));
        } else {
            instructions.add(new InsnNode(ACONST_NULL));
        }
        instructions.add(new MethodInsnNode(INVOKESTATIC, "io/github/stannummc/stannum/worldgen/RandomBlockTick", "run",
                "(L" + SERVER + ";L" + SECTION + ";IIIL" + PROFILER + ";I" + CHUNK_DESC + CROP_CALLBACK + ")V", false));
        return instructions;
    }

    private static Predicate<AbstractInsnNode> number(int expected) {
        return node -> BytecodeInstructions.isInt(node, expected);
    }

    private static Predicate<AbstractInsnNode> allocation(String owner) {
        return node -> node instanceof TypeInsnNode type && node.getOpcode() == NEW && owner.equals(type.desc);
    }
}
