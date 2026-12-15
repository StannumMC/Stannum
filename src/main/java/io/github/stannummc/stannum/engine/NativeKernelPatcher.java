package io.github.stannummc.stannum.engine;

import org.objectweb.asm.tree.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static org.objectweb.asm.Opcodes.*;

public final class NativeKernelPatcher {
    static final String PERLIN_MIXIN = "io.github.stannummc.stannum.mixin.vanilla.NativePerlinNoiseMixin";
    static final String MESH_MIXIN = "io.github.stannummc.stannum.mixin.embeddium.NativeMeshUnpackMixin";
    static final String IMPROVED_MIXIN = "io.github.stannummc.stannum.mixin.vanilla.ImprovedNoisePermutationMixin";
    static final String PERLIN = "net.minecraft.world.level.levelgen.synth.PerlinNoise";
    static final String IMPROVED = "net.minecraft.world.level.levelgen.synth.ImprovedNoise";
    static final String STORAGE = "net.minecraft.util.SimpleBitStorage";
    static final String EMBEDDIUM_STORAGE = "me.jellysquid.mods.sodium.mixin.core.world.chunk.PackedIntegerArrayMixin";
    static final String NOISE_ARGS = "(DDDDDZ)D";
    static final String UNPACK_ARGS = "([Ljava/lang/Object;Lnet/minecraft/world/level/chunk/Palette;)V";
    private static final String NOISE_SAMPLE = "m_75417_";
    private static final String UNPACK = "sodium$unpack";
    private static final String NATIVE_SAMPLE = "stannum$sampleNativeOctaves";
    private static final String NATIVE_PREPARE = "stannum$prepareNativeOctaves";
    private static final String NATIVE_PLAN = "stannum$preparePlannedOctaves";
    private static final String OCTAVES = "[Lnet/minecraft/world/level/levelgen/synth/ImprovedNoise;";
    private static final String CONSTRUCTOR = "(Lnet/minecraft/util/RandomSource;Lcom/mojang/datafixers/util/Pair;Z)V";
    private static final String PLAN_HELPER = "(" + OCTAVES + "[D[D[D)V";
    private static final String NOISE_BOOST = "cn.star.noise_boost.mixin.perf.noise.PerlinNoiseMixin";
    private static final String NATIVE_TERRAIN = "io/github/stannummc/stannum/natives/NativeTerrain";
    private static final String PAIRS = "stannum$permutationPairs";
    private static final String ADJACENT_FACES = "stannum$sampleAdjacentFaces";

    // The numeric kernels duplicate these exact bodies. Ignore line numbers, frames, and relocated self references.
    private static final String PERLIN_BODY = "484b9975da60339451b519e30462391c4f85015091890fe58df062e8c28a5ad5";
    private static final String WRAP_BODY = "4e286c33589d4cd1fd33fc9d48dfeb0c53c4dd5f2f1a74bfe2b03144039ae0de";
    private static final String IMPROVED_BODY = "6dba5abec279eddfa7d0c9c2975e8126af41bc107e3bbd87d742090c6e12a53e";
    private static final String IMPROVED_REDIRECT = "59709546a8c49aa9c1cf866e15e7da7b616ddab67c7d88c6a89fea803d7ab3e5";
    private static final String ADJACENT_FACES_BODY = "1b520f01b7ee1ff94cc29f959eec0c07f2eb03a46d89937d8f0a663175aaf00b";
    private static final String LATTICE_BODY = "9e60ab0a8829fb978a8d2f6c85e4cb740d6b06758665217e0a674ff7753bcd93";
    private static final String UNPACK_BODY = "4a2498747fe12fe21d5d655018f7b4ef4e6b5af7161a199fa9bf5ca9ef2f5cb7";
    private static final String LINEAR_PALETTE_LOOKUP = "f8263d3f1b11f0d632a89363ee3662ac3a62428a004398e8865fc680574a03cd";
    private static final String HASH_PALETTE_LOOKUP = "b7b30a54ba4bea9339a5b984982b494b6c2a1c315e5c59a660a203e22f4b9040";
    private static final String HASH_PALETTE_VALUES = "475205d0c833e974e5f2aea02c8cfeb83b17fcfeb6052e8b3d049b61c740830f";
    private static final String NOISE_BOOST_SAMPLE = "46b1e392c450c744e4053c3d187a4968edcad9049cbb6f5fb9af06cae4c67417";
    private static final String NOISE_BOOST_PLAN = "175b3ccc31b9492e38271d6b15ae6ba84c40d31c9d6ab0e7f94786e95faeb914";

    private NativeKernelPatcher() {}

    static boolean matchesPerlin(BytecodeProbe probe) {
        return probe.hasField(PERLIN, "f_75390_", OCTAVES)
                && probe.hasField(PERLIN, "f_75391_", "Lit/unimi/dsi/fastutil/doubles/DoubleList;")
                && probe.hasField(PERLIN, "f_75392_", "D") && probe.hasField(PERLIN, "f_75393_", "D")
                && probe.hasField(IMPROVED, "f_75324_", "[B")
                && probe.hasMethod(PERLIN, "<init>", CONSTRUCTOR)
                && matches(probe.findClass(PERLIN), NOISE_SAMPLE, NOISE_ARGS, PERLIN_BODY)
                && matches(probe.findClass(PERLIN), "m_75406_", "(D)D", WRAP_BODY)
                && matches(probe.findClass(IMPROVED), "m_75327_", "(DDDDD)D", IMPROVED_BODY)
                && matches(probe.findClass(IMPROVED), "m_164317_", "(IIIDDDD)D", LATTICE_BODY);
    }

    static boolean matchesMesh(BytecodeProbe probe) {
        String lookup = "(I)Ljava/lang/Object;";
        return matches(probe.findClass(EMBEDDIUM_STORAGE), UNPACK, UNPACK_ARGS, UNPACK_BODY)
                && matches(probe.findClass("net.minecraft.world.level.chunk.LinearPalette"), "m_5795_", lookup, LINEAR_PALETTE_LOOKUP)
                && matches(probe.findClass("net.minecraft.world.level.chunk.HashMapPalette"), "m_5795_", lookup, HASH_PALETTE_LOOKUP)
                && matches(probe.findClass("net.minecraft.util.CrudeIncrementalIntIdentityHashBiMap"), "m_7942_", lookup, HASH_PALETTE_VALUES);
    }

    static boolean exposeImprovedPairs(ClassNode target) {
        MethodNode getter = merged(target, PAIRS, "()[C", IMPROVED_MIXIN);
        MethodNode sample = find(target, "m_75327_", "(DDDDD)D");
        if (getter == null || sample == null || !matches(target, "m_164317_", "(IIIDDDD)D", LATTICE_BODY)) {
            return false;
        }
        String body = shape(target, sample);
        if (!IMPROVED_BODY.equals(body)) {
            MethodNode redirect = merged(target, ADJACENT_FACES, "(L" + target.name + ";IIIDDDD)D", IMPROVED_MIXIN);
            if (!IMPROVED_REDIRECT.equals(body) || redirect == null || !ADJACENT_FACES_BODY.equals(shape(target, redirect))) {
                return false;
            }
        }
        if (target.fields.stream().noneMatch(field -> field.name.equals(PAIRS) && field.desc.equals("[C"))) {
            return false;
        }
        getter.instructions.clear();
        getter.localVariables = null;
        getter.instructions.add(new VarInsnNode(ALOAD, 0));
        getter.instructions.add(new FieldInsnNode(GETFIELD, target.name, PAIRS, "[C"));
        getter.instructions.add(new InsnNode(ARETURN));
        getter.maxStack = 1;
        return true;
    }

    static boolean patchPerlin(ClassNode target) {
        MethodNode method = find(target, NOISE_SAMPLE, NOISE_ARGS);
        MethodNode constructor = find(target, "<init>", CONSTRUCTOR);
        if (method == null || constructor == null || !matches(target, "m_75406_", "(D)D", WRAP_BODY)) {
            return false;
        }
        String sampleBody = shape(target, method);
        boolean planned = NOISE_BOOST_SAMPLE.equals(sampleBody)
                && NOISE_BOOST.equals(BytecodeInstructions.mergedOwner(method));
        if (planned) {
            MethodNode plan = merged(target, "noiseBoost$buildActiveOctavePlan",
                    "(Lnet/minecraft/util/RandomSource;Lcom/mojang/datafixers/util/Pair;Z"
                            + "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V", NOISE_BOOST);
            if (plan == null || !NOISE_BOOST_PLAN.equals(shape(target, plan))) return false;
        } else if (!PERLIN_BODY.equals(sampleBody) || BytecodeInstructions.mergedOwner(method) != null) {
            return false;
        }
        MethodNode helper = merged(target, NATIVE_SAMPLE, NOISE_ARGS, PERLIN_MIXIN);
        MethodNode prepare = planned ? merged(target, NATIVE_PLAN, PLAN_HELPER, PERLIN_MIXIN)
                : merged(target, NATIVE_PREPARE, "()V", PERLIN_MIXIN);
        AbstractInsnNode end = singleReturn(constructor);
        if (helper == null || prepare == null || end == null) return false;

        var init = new InsnList();
        init.add(new VarInsnNode(ALOAD, 0));
        if (planned) {
            readField(init, target, "noiseBoost$activeNoiseLevels", OCTAVES);
            readField(init, target, "noiseBoost$activeAmplitudes", "[D");
            readField(init, target, "noiseBoost$activeInputFactors", "[D");
            readField(init, target, "noiseBoost$activeValueFactors", "[D");
        }
        init.add(new MethodInsnNode(INVOKESPECIAL, target.name, prepare.name, prepare.desc, false));
        constructor.instructions.insertBefore(end, init);
        constructor.maxStack = Math.max(constructor.maxStack, 5);

        var fallback = new LabelNode();
        var prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        for (int slot = 1; slot <= 9; slot += 2) {
            prefix.add(new VarInsnNode(DLOAD, slot));
        }
        prefix.add(new VarInsnNode(ILOAD, 11));
        prefix.add(new MethodInsnNode(INVOKESPECIAL, target.name, helper.name, NOISE_ARGS, false));
        prefix.add(new InsnNode(DUP2));
        prefix.add(new MethodInsnNode(INVOKESTATIC, "java/lang/Double", "isNaN", "(D)Z", false));
        prefix.add(new JumpInsnNode(IFNE, fallback));
        prefix.add(new InsnNode(DRETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME1, 0, null, 1, new Object[]{DOUBLE}));
        prefix.add(new InsnNode(POP2));
        method.instructions.insert(prefix);
        method.maxStack = Math.max(method.maxStack, 12);
        return true;
    }

    private static AbstractInsnNode singleReturn(MethodNode method) {
        AbstractInsnNode result = null;
        for (var instruction : method.instructions) {
            if (instruction.getOpcode() == RETURN) {
                if (result != null) return null;
                result = instruction;
            }
        }
        return result;
    }

    private static MethodNode merged(ClassNode owner, String suffix, String descriptor, String mixin) {
        MethodNode result = null;
        for (var method : owner.methods) {
            if (method.name.endsWith(suffix) && method.desc.equals(descriptor)
                    && mixin.equals(BytecodeInstructions.mergedOwner(method))) {
                if (result != null) return null;
                result = method;
            }
        }
        return result;
    }

    private static void readField(InsnList code, ClassNode owner, String name, String descriptor) {
        code.add(new VarInsnNode(ALOAD, 0));
        code.add(new FieldInsnNode(GETFIELD, owner.name, name, descriptor));
    }

    static boolean patchMesh(ClassNode target) {
        MethodNode method = find(target, UNPACK, UNPACK_ARGS);
        if (method == null || !EMBEDDIUM_STORAGE.equals(BytecodeInstructions.mergedOwner(method))
                || !UNPACK_BODY.equals(shape(target, method))) {
            return false;
        }
        var fallback = new LabelNode();
        var prefix = new InsnList();
        prefix.add(new VarInsnNode(ALOAD, 0));
        prefix.add(new VarInsnNode(ALOAD, 1));
        prefix.add(new VarInsnNode(ALOAD, 2));
        prefix.add(new MethodInsnNode(INVOKESTATIC, NATIVE_TERRAIN, "tryUnpackMesh",
                "(Lnet/minecraft/util/SimpleBitStorage;" + UNPACK_ARGS.substring(1, UNPACK_ARGS.length() - 1) + "Z", false));
        prefix.add(new JumpInsnNode(IFEQ, fallback));
        prefix.add(new InsnNode(RETURN));
        prefix.add(fallback);
        prefix.add(new FrameNode(F_SAME, 0, null, 0, null));
        method.instructions.insert(prefix);
        method.maxStack = Math.max(method.maxStack, 3);
        return true;
    }

    private static boolean matches(ClassNode node, String name, String descriptor, String signature) {
        MethodNode method = find(node, name, descriptor);
        return method != null && signature.equals(shape(node, method));
    }

    private static MethodNode find(ClassNode node, String name, String descriptor) {
        if (node == null) return null;
        for (MethodNode method : node.methods) {
            if (method.name.equals(name) && method.desc.equals(descriptor) && method.tryCatchBlocks.isEmpty()) {
                return method;
            }
        }
        return null;
    }

    public static String shape(ClassNode owner, MethodNode method) {
        var body = BytecodeInstructions.of(method);
        var contents = new StringBuilder();
        for (AbstractInsnNode instruction : body.code()) {
            contents.append(instruction.getOpcode()).append(':');
            if (instruction instanceof VarInsnNode variable) {
                contents.append(variable.var);
            } else if (instruction instanceof IincInsnNode increment) {
                contents.append(increment.var).append(',').append(increment.incr);
            } else if (instruction instanceof IntInsnNode integer) {
                contents.append(integer.operand);
            } else if (instruction instanceof LdcInsnNode constant) {
                contents.append(constant.cst.getClass().getName()).append('/').append(constant.cst);
            } else if (instruction instanceof FieldInsnNode field) {
                contents.append(memberKey(owner, field.owner, field.name, field.desc));
            } else if (instruction instanceof MethodInsnNode call) {
                String name = call.name;
                if (owner.name.equals(call.owner) && name.startsWith("redirect$") && name.endsWith("$" + ADJACENT_FACES)) {
                    name = ADJACENT_FACES;
                }
                contents.append(memberKey(owner, call.owner, name, call.desc)).append(',').append(call.itf);
            } else if (instruction instanceof JumpInsnNode jump) {
                contents.append(body.labels().get(jump.label));
            } else if (instruction instanceof TypeInsnNode type) {
                contents.append(type.desc);
            } else if (!(instruction instanceof InsnNode)) {
                return "";
            }
            contents.append('\n');
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(contents.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String memberKey(ClassNode target, String owner, String name, String descriptor) {
        return (target.name.equals(owner) ? "<self>" : owner) + '.' + name + descriptor;
    }
}
