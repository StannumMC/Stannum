package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeInstructions.of;
import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class CavesFogPatcher {
    static final String EVENTS = "com.github.alexmodguy.alexscaves.client.event.ClientEvents";
    private static final String BIOME = "com/github/alexmodguy/alexscaves/server/level/biome/";
    private static final String VEC = "Lnet/minecraft/world/phys/Vec3;";
    private static final String HOLDER = "(Lnet/minecraft/core/Holder;)" + VEC;
    private static final String POSITION = "(Lnet/minecraft/world/entity/Entity;)" + VEC;
    private static final String INPUT = "(Lnet/minecraft/world/level/LevelReader;" + VEC;
    private static final String SAMPLE = INPUT + "L" + BIOME + "BiomeSampler$Vec3Fetcher;)" + VEC;
    private static final String HELPER = "io/github/stannummc/stannum/compat/CavesFogSampler";

    private CavesFogPatcher() {}

    static boolean compatible(BytecodeProbe p, boolean light) {
        if (!Boolean.parseBoolean(System.getProperty("stannum.module.vanilla_worldgen", "true"))
                || !Boolean.parseBoolean(System.getProperty("stannum.fastCubicSampler", "true"))
                || !edit(p.findClass(EVENTS), light, false)) return false;
        var sampler = p.findClass(BIOME + "BiomeSampler");
        var vector = p.findClass("net.minecraft.world.phys.Vec3");
        if (!original(method(sampler, "<clinit>", "()V"), "f1c1b435bc6cc232790c5a28")
                || !original(method(sampler, "sampleBiomesVec3", SAMPLE), "1099bbeca07144f19d7e4a8d")
                || !original(method(sampler, "sampleBiomesVec3Quart", SAMPLE), "40f952fb83592075b1b52c87")
                || !original(method(vector, "m_82492_", "(DDD)" + VEC), "a035b331520cf8ec610a0e93")
                || !original(method(vector, "m_82490_", "(D)" + VEC), "9accbaae4fcd63871eb3ef5c")) return false;
        if (!light) return original(method(vector, "m_82501_", "(I)" + VEC), "5a0a78eec192522fd625887b");
        var registry = p.findClass(BIOME + "ACBiomeRegistry");
        return original(method(registry, "<clinit>", "()V"), "1812be61f965b1aefb4db9a4")
                && original(method(registry, "getBiomeLightColorOverride", HOLDER), "48927224949a170aeae0307d")
                && registry.fields.stream().filter(f -> VEC.equals(f.desc))
                .allMatch(f -> (f.access & (ACC_PRIVATE | ACC_STATIC | ACC_FINAL)) == (ACC_PRIVATE | ACC_STATIC | ACC_FINAL));
    }

    static boolean edit(ClassNode node, boolean light, boolean apply) {
        if (light) {
            var lighting = method(node, "calculateBiomeLightColor", POSITION);
            if (!original(lighting, "5314dcdbfbb1bc7505e3b30c")) return false;
            if (apply) replaceSampler(lighting, 20);
            return true;
        }
        var normal = method(node, "calculateBiomeFogColor", POSITION);
        var water = method(node, "calculateBiomeWaterFogColor", POSITION);
        var fogRgb = method(node, "lambda$calculateBiomeFogColor$5", HOLDER);
        var waterRgb = method(node, "lambda$calculateBiomeWaterFogColor$6", HOLDER);
        if (!original(normal, "3a405e9a274001b5d2ba59a8") || !original(water, "52a0f4bea57e3d2117db1f6a")
                || !original(fogRgb, "d640dc0e486daf3b9cf6a073") || !original(waterRgb, "45b48785222b84e6a70c5ecd")) return false;
        if (!apply) return true;
        replaceSampler(normal, 35);
        replaceSampler(water, 35);
        if (Boolean.parseBoolean(System.getProperty("stannum.skyColorVectors", "true"))) {
            for (MethodNode rgb : new MethodNode[]{fogRgb, waterRgb}) {
                var conversion = (MethodInsnNode) of(rgb).code()[4];
                conversion.owner = "io/github/stannummc/stannum/worldgen/SkyColorVectors";
                conversion.name = "fromRgb";
            }
        }
        return true;
    }

    private static void replaceSampler(MethodNode m, int index) {
        var code = of(m).code();
        var callback = (InvokeDynamicInsnNode) code[index].clone(null);
        // Same upstream method handle and instantiated signature, with Function as the erased SAM.
        callback.name = "apply";
        callback.desc = "()Ljava/util/function/Function;";
        callback.bsmArgs = callback.bsmArgs.clone();
        callback.bsmArgs[0] = Type.getMethodType("(Ljava/lang/Object;)Ljava/lang/Object;");
        var original = new LabelNode();
        var done = new LabelNode();
        var fast = new InsnList();
        fast.add(new InsnNode(DUP));
        fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "supports", "(" + VEC + ")Z", false));
        fast.add(new JumpInsnNode(IFEQ, original));
        fast.add(callback);
        fast.add(new MethodInsnNode(INVOKESTATIC, HELPER, "sample", INPUT + "Ljava/util/function/Function;)" + VEC, false));
        fast.add(new JumpInsnNode(GOTO, done));
        fast.add(original);
        m.instructions.insertBefore(code[index], fast);
        m.instructions.insert(code[index + 1], done);
    }
}
