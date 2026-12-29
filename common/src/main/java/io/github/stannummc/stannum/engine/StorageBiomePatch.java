package io.github.stannummc.stannum.engine;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import static io.github.stannummc.stannum.engine.BytecodeMatch.*;
import static org.objectweb.asm.Opcodes.*;

final class StorageBiomePatch {
    private StorageBiomePatch() {}

    private static final String MANAGER = "xaero.map.file.worldsave.biome.WorldDataBiomeManager";
    private static final String BIOME = "Lnet/minecraft/world/level/biome/Biome;";
    private static final String HOLDER = "net.minecraft.core.Holder";

    static MixinModule module() {
        return MixinModule.forMod("xaero_biome_default", "xaero", "Xaero World Data", "xaeroworldmap")
                .anchors(MANAGER)
                .optInPatch("BiomeDefaultMixin", "stannum.xaeroBiomeDefault", StorageBiomePatch::supported,
                        n -> DEFAULT.edit(n, true)).build();
    }

    private static boolean supported(BytecodeProbe p) {
        if (!DEFAULT.matches(p, MANAGER)) return false;
        boolean neo = p.findClass(MANAGER).version >= V21;
        var direct = p.findClass(HOLDER + "$Direct");
        return original(method(p.findClass(HOLDER), neo ? "direct" : "m_205709_",
                        "(Ljava/lang/Object;)Lnet/minecraft/core/Holder;"),
                        neo ? "f2352f97bc3b0e3cd38c0134" : "a7a96bd6ba6185bdd3b33a79")
                && original(method(direct, "<init>", "(Ljava/lang/Object;)V"),
                        neo ? "15e828e401abf015ccf09e11" : "5c8d7270cce4cbefa5eaafdd")
                && original(method(direct, neo ? "value" : "m_203334_", "()Ljava/lang/Object;"),
                        neo ? "08c02fad05405409bd989935" : "6e09f4704f619bd513368e48");
    }

    static final Edit DEFAULT = (target, apply) -> {
        boolean neo = target.version >= V21;
        String name = "stannum$defaultBiome";
        String desc = "(III)" + BIOME;
        var sample = method(target, "getBiome", "(Lnet/minecraft/world/level/biome/BiomeManager;III)" + BIOME);
        var source = method(target, neo ? "getNoiseBiome" : "m_203495_", "(III)Lnet/minecraft/core/Holder;");
        if (method(target, name, desc) != null
                || !original(sample, neo ? "8d925d07443e4c65902d289f" : "a49d8ffc3109abc424e11b59")
                || !original(source, neo ? "d88371f84910978f13541531" : "51c3ac7dd9e2bf3244de9eae")) return false;
        if (apply) {
            var raw = new MethodNode(ACC_PRIVATE | ACC_SYNTHETIC, name, desc, null, null);
            source.accept(raw);
            var body = BytecodeInstructions.of(raw).code();
            for (int i : new int[]{39, 55, 58}) raw.instructions.remove(body[i]);
            target.methods.add(raw);
            // Only the first immediate unwrap. Preserve all palette/cache reads and the second
            // (zoomed) sample, which can use different coordinates and a different default.
            var code = BytecodeInstructions.of(sample).code();
            var check = new InsnList();
            var fallback = new LabelNode();
            var done = new LabelNode();
            check.add(new VarInsnNode(ALOAD, 0));
            check.add(new MethodInsnNode(INVOKEVIRTUAL, "java/lang/Object", "getClass", "()Ljava/lang/Class;", false));
            check.add(new LdcInsnNode(Type.getObjectType(target.name)));
            check.add(new JumpInsnNode(IF_ACMPNE, fallback));
            check.add(new MethodInsnNode(INVOKESPECIAL, target.name, name, desc, false));
            check.add(new JumpInsnNode(GOTO, done));
            check.add(fallback);
            sample.instructions.insertBefore(code[14], check);
            sample.instructions.insert(code[16], done);
            sample.maxStack += 2;
        }
        return true;
    };
}
