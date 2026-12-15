package io.github.stannummc.stannum.engine.terrain;

import io.github.stannummc.stannum.engine.BytecodeInstructions;
import io.github.stannummc.stannum.engine.BytecodeProbe;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.member;
import static io.github.stannummc.stannum.engine.BytecodeInstructions.opcode;
import static org.objectweb.asm.Opcodes.*;

public final class LightSnapshotPatcher {
    public static final String PROPERTY = "stannum.lightSnapshotShards";
    private static final String LIGHT = "net/minecraft/world/level/lighting/";
    private static final String LAYER = "net/minecraft/world/level/LightLayer";
    private static final String CHUNKS = "net/minecraft/world/level/chunk/LightChunkGetter";
    private static final String SKY = LIGHT + "SkyLightSectionStorage";
    private static final String BLOCK = LIGHT + "BlockLightSectionStorage";
    private static final String BASE_MAP = LIGHT + "DataLayerStorageMap";
    private static final String LAYERS = "it/unimi/dsi/fastutil/longs/Long2ObjectOpenHashMap";
    private static final String HEIGHTS = "it/unimi/dsi/fastutil/longs/Long2IntOpenHashMap";
    private static final String IMPL = "io/github/stannummc/stannum/worldgen/SectionLightMaps$";
    private static final String CTOR = "(L" + CHUNKS + ";)V";
    private static final Set<String> PRIMITIVE_MAP_METHODS =
            Set.of("<init>", "clone", "get", "put", "remove", "containsKey", "defaultReturnValue");

    private LightSnapshotPatcher() {}

    public static boolean matches(BytecodeProbe probe) {
        if (probe.findMod("starlight") != null || probe.findMod("phosphor") != null) return false;
        String blockData = BLOCK + "$BlockDataLayerStorageMap";
        String skyData = SKY + "$SkyDataLayerStorageMap";
        return supportedMapOperations(probe.findClass(BASE_MAP)) && supportedMapOperations(probe.findClass(SKY))
                && supportedMapOperations(probe.findClass(skyData)) && supportedMapOperations(probe.findClass(blockData))
                && probe.resolveMethod(BLOCK.replace('/', '.'), "<init>", CTOR, method -> matchesCtor(method, false)) != null
                && probe.resolveMethod(SKY.replace('/', '.'), "<init>", CTOR, method -> matchesCtor(method, true)) != null
                && probe.methodCallsOnce(blockData, "m_5972_", "()L" + blockData + ";",
                        LAYERS, "clone", "()L" + LAYERS + ";")
                && probe.methodCallsOnce(skyData, "m_5972_", "()L" + skyData + ";",
                        LAYERS, "clone", "()L" + LAYERS + ";")
                && probe.methodCallsOnce(skyData, "m_5972_", "()L" + skyData + ";",
                        HEIGHTS, "clone", "()L" + HEIGHTS + ";")
                && probe.methodCallsOnce(BASE_MAP, "m_75524_", "(J)Lnet/minecraft/world/level/chunk/DataLayer;",
                        "net.minecraft.world.level.chunk.DataLayer", "m_62569_", "()Lnet/minecraft/world/level/chunk/DataLayer;");
    }

    private static boolean supportedMapOperations(ClassNode node) {
        if (node == null) return false;
        for (var method : node.methods) {
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && (LAYERS.equals(call.owner) || HEIGHTS.equals(call.owner))
                        && !PRIMITIVE_MAP_METHODS.contains(call.name)) return false;
            }
        }
        return true;
    }

    public static boolean patch(ClassNode target) {
        boolean sky = SKY.equals(target.name);
        if (!sky && !BLOCK.equals(target.name)) return false;
        for (var method : target.methods) {
            if (!matchesCtor(method, sky)) continue;
            var code = BytecodeInstructions.of(method).code();
            replaceMap(code, 5, IMPL + "Layers");
            if (sky) replaceMap(code, 8, IMPL + "Heights");
            return true;
        }
        return false;
    }

    private static void replaceMap(AbstractInsnNode[] code, int start, String replacement) {
        ((TypeInsnNode) code[start]).desc = replacement;
        ((MethodInsnNode) code[start + 2]).owner = replacement;
    }

    private static boolean matchesCtor(MethodNode method, boolean sky) {
        if (!"<init>".equals(method.name) || !CTOR.equals(method.desc)) return false;
        String map = sky ? SKY + "$SkyDataLayerStorageMap" : BLOCK + "$BlockDataLayerStorageMap";
        var expected = new ArrayList<Predicate<AbstractInsnNode>>(List.of(
                load(0), member(GETSTATIC, LAYER, sky ? "SKY" : "BLOCK", "L" + LAYER + ";"),
                load(1), allocation(map), opcode(DUP), allocation(LAYERS), opcode(DUP),
                member(INVOKESPECIAL, LAYERS, "<init>", "()V")));
        if (sky) expected.addAll(List.of(allocation(HEIGHTS), opcode(DUP),
                member(INVOKESPECIAL, HEIGHTS, "<init>", "()V"), n -> BytecodeInstructions.isInt(n, Integer.MAX_VALUE)));
        expected.add(member(INVOKESPECIAL, map, "<init>", "(L" + LAYERS + ";" + (sky ? "L" + HEIGHTS + ";I" : "") + ")V"));
        expected.add(member(INVOKESPECIAL, LIGHT + "LayerLightSectionStorage", "<init>",
                "(L" + LAYER + ";L" + CHUNKS + ";L" + BASE_MAP + ";)V"));
        expected.add(opcode(RETURN));
        var body = BytecodeInstructions.of(method);
        return body.code().length == expected.size() && body.matches(0, expected);
    }

    private static Predicate<AbstractInsnNode> load(int slot) {
        return node -> node instanceof VarInsnNode load && load.getOpcode() == ALOAD && load.var == slot;
    }

    private static Predicate<AbstractInsnNode> allocation(String owner) {
        return node -> node instanceof TypeInsnNode type && node.getOpcode() == NEW && owner.equals(type.desc);
    }
}
