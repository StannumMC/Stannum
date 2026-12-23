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
    static final String EMBEDDIUM_STORAGE = "org.embeddedt.embeddium.impl.mixin.core.world.chunk.PackedIntegerArrayMixin";
    static final String NOISE_ARGS = "(DDDDDZ)D";
    static final String UNPACK_ARGS = "([Ljava/lang/Object;Lnet/minecraft/world/level/chunk/Palette;)V";
    private static final String NOISE_SAMPLE = "getValue";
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
    private static final String PERLIN_BODY = "64f88284d38d9558892fabfb491f0e0f7ed2514c7c9e913ad6655ab591735e91";
    private static final String WRAP_BODY = "e9a5d2d146116f11989acd710ad0c9aaff61f2b25d48cf8b15350eddc42aca4c";
    private static final String IMPROVED_BODY = "23c0a0520c5e69fd99a3df94a245b86f8d374b8c2a8ea32b6102395ba792c587";
    private static final String IMPROVED_REDIRECT = "ec11e8ca184fa79318ff6b193e95eeaa5bbcd935c1be74bc4dc48303f7fc3366";
    private static final String ADJACENT_FACES_BODY = "4818289f62c4929e12bca0670b55b15d468022ed6f45808ea231db77f14f32aa";
    private static final String LATTICE_BODY = "840ae51f9633a59cd64a5cc3eb78d37419deb8f95244af2ab237fb52fdc9a335";
    private static final String UNPACK_BODY = "11a46d5a9f6e58c6a27c4cc589c80d2e881b973c036d8fa0232648813608ff49";
    private static final String LINEAR_PALETTE_LOOKUP = "f10bb94290be35e5f2530036f2447df9b00e39d698bf424e37c262b98eff653c";
    private static final String HASH_PALETTE_LOOKUP = "e449f588a6f8b2b39a0a05f329c5b264ca59d0fab5e07023e2121a02447a788d";
    // Production returns null directly. The development compiler emits a shared ARETURN.
    private static final String PRODUCTION_BY_ID = "74d363a6a9ce1762b237b37b7c8a6b3ed354214c762bd64f730b7744dad2afc4";
    private static final String HASH_PALETTE_VALUES = "7b3354b51457be8ee7706ca011523c657c5247feff412ca8b928d0761e658fbe";
    private static final String NOISE_BOOST_SAMPLE = "57a824fbf851ece7360115e8dd0c64e080116cf1d379f156f60b8c7f006acb8c";
    private static final String NOISE_BOOST_PLAN = "499351942b0b8c292b5c41ab921386dc433f1c8ffd42d9bc70425c5279559162";

    private NativeKernelPatcher() {}

    static boolean matchesPerlin(BytecodeProbe probe) {
        return probe.hasField(PERLIN, "noiseLevels", OCTAVES)
                && probe.hasField(PERLIN, "amplitudes", "Lit/unimi/dsi/fastutil/doubles/DoubleList;")
                && probe.hasField(PERLIN, "lowestFreqValueFactor", "D") && probe.hasField(PERLIN, "lowestFreqInputFactor", "D")
                && probe.hasField(IMPROVED, "p", "[B")
                && probe.hasMethod(PERLIN, "<init>", CONSTRUCTOR)
                && matches(probe.findClass(PERLIN), NOISE_SAMPLE, NOISE_ARGS, PERLIN_BODY)
                && matches(probe.findClass(PERLIN), "wrap", "(D)D", WRAP_BODY)
                && matches(probe.findClass(IMPROVED), "noise", "(DDDDD)D", IMPROVED_BODY)
                && matches(probe.findClass(IMPROVED), "sampleAndLerp", "(IIIDDDD)D", LATTICE_BODY);
    }

    static boolean matchesMesh(BytecodeProbe probe) {
        String lookup = "(I)Ljava/lang/Object;";
        ClassNode values = probe.findClass("net.minecraft.util.CrudeIncrementalIntIdentityHashBiMap");
        return matches(probe.findClass(EMBEDDIUM_STORAGE), UNPACK, UNPACK_ARGS, UNPACK_BODY)
                && matches(probe.findClass("net.minecraft.world.level.chunk.LinearPalette"), "valueFor", lookup, LINEAR_PALETTE_LOOKUP)
                && matches(probe.findClass("net.minecraft.world.level.chunk.HashMapPalette"), "valueFor", lookup, HASH_PALETTE_LOOKUP)
                && (matches(values, "byId", lookup, HASH_PALETTE_VALUES)
                || matches(values, "byId", lookup, PRODUCTION_BY_ID));
    }

    static boolean exposeImprovedPairs(ClassNode target) {
        MethodNode getter = merged(target, PAIRS, "()[C", IMPROVED_MIXIN);
        MethodNode sample = find(target, "noise", "(DDDDD)D");
        if (getter == null || sample == null || !matches(target, "sampleAndLerp", "(IIIDDDD)D", LATTICE_BODY)) {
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
        if (method == null || constructor == null || !matches(target, "wrap", "(D)D", WRAP_BODY)) {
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
